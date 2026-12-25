#include "upscaler_ncnn.h"
#include "engine_common.h"

#include <algorithm>
#include <cmath>
#include <cstdio>
#include <new>
#include <vector>

#if PUTYSCALE_HAS_NCNN
#include <gpu.h>
#include <mat.h>
#endif

namespace putyscale {
namespace {

#if PUTYSCALE_HAS_NCNN
constexpr float kPi = 3.14159265358979323846f;
constexpr int kTileOverlapPx = 16;
constexpr int kTileContextPadPx = 8;

inline bool fileExistsReadable(const std::string& path) {
    if (path.empty()) return false;
    FILE* f = std::fopen(path.c_str(), "rb");
    if (!f) return false;
    std::fclose(f);
    return true;
}
#endif

inline int resolveTileSize(int requestedTileSize, int vramBudgetMb) {
    if (requestedTileSize <= 0) {
        return UpscalerEngine::chooseAutoTileSize(vramBudgetMb);
    }
    int snapped = ((requestedTileSize + 15) / 16) * 16;
    return clampInt(snapped, 64, 512);
}

// Fast edge-preserving 3x3 bilateral denoise tuned for anime cel shading & compression blocks.
void bilateralDenoiseRgba(
    const uint8_t* src,
    uint8_t* dst,
    int width,
    int height,
    int denoiseLevel
) {
    if (denoiseLevel <= 0 || width < 3 || height < 3) {
        if (src != dst) {
            std::memcpy(dst, src, static_cast<size_t>(width) * static_cast<size_t>(height) * 4);
        }
        return;
    }

    const float sigmaColor = (denoiseLevel == 1) ? 16.0f : (denoiseLevel == 2 ? 28.0f : 42.0f);
    const float invTwoSigmaColorSq = 1.0f / (2.0f * sigmaColor * sigmaColor);
    const float blend = (denoiseLevel == 1) ? 0.55f : (denoiseLevel == 2 ? 0.78f : 0.92f);
    static constexpr float kSpatial[3][3] = {
        {0.50f, 0.78f, 0.50f},
        {0.78f, 1.00f, 0.78f},
        {0.50f, 0.78f, 0.50f}
    };

    const size_t stride = static_cast<size_t>(width) * 4;
    parallelForRows(height, [&](int yStart, int yEnd) {
    for (int y = yStart; y < yEnd; ++y) {
        for (int x = 0; x < width; ++x) {
            const size_t cIdx = static_cast<size_t>(y) * stride + static_cast<size_t>(x) * 4;
            const float cr = static_cast<float>(src[cIdx]);
            const float cg = static_cast<float>(src[cIdx + 1]);
            const float cb = static_cast<float>(src[cIdx + 2]);
            const uint8_t ca = src[cIdx + 3];

            float sumR = 0.0f;
            float sumG = 0.0f;
            float sumB = 0.0f;
            float wSum = 0.0f;

            for (int dy = -1; dy <= 1; ++dy) {
                const int sy = clampInt(y + dy, 0, height - 1);
                const uint8_t* row = src + static_cast<size_t>(sy) * stride;
                for (int dx = -1; dx <= 1; ++dx) {
                    const int sx = clampInt(x + dx, 0, width - 1);
                    const size_t pIdx = static_cast<size_t>(sx) * 4;
                    const float pr = static_cast<float>(row[pIdx]);
                    const float pg = static_cast<float>(row[pIdx + 1]);
                    const float pb = static_cast<float>(row[pIdx + 2]);

                    const float dr = pr - cr;
                    const float dg = pg - cg;
                    const float db = pb - cb;
                    const float distSq = dr * dr + dg * dg + db * db;
                    const float w = kSpatial[dy + 1][dx + 1] * std::exp(-distSq * invTwoSigmaColorSq);

                    sumR += pr * w;
                    sumG += pg * w;
                    sumB += pb * w;
                    wSum += w;
                }
            }

            const float invW = (wSum > 0.0f) ? (1.0f / wSum) : 1.0f;
            const float outR = cr * (1.0f - blend) + (sumR * invW) * blend;
            const float outG = cg * (1.0f - blend) + (sumG * invW) * blend;
            const float outB = cb * (1.0f - blend) + (sumB * invW) * blend;

            dst[cIdx] = clampToByte(outR);
            dst[cIdx + 1] = clampToByte(outG);
            dst[cIdx + 2] = clampToByte(outB);
            dst[cIdx + 3] = ca;
        }
    }
    });
}

// AMD FSR 1.0 EASU-inspired directional 2x (or arbitrary scale) anisotropic edge-aware upscale.
void easuUpscaleRgba(
    const uint8_t* src,
    int srcW,
    int srcH,
    uint8_t* dst,
    int dstW,
    int dstH
) {
    const size_t srcStride = static_cast<size_t>(srcW) * 4;
    const size_t dstStride = static_cast<size_t>(dstW) * 4;

    auto fetch = [&](int x, int y, float& r, float& g, float& b, float& a) {
        const int cx = clampInt(x, 0, srcW - 1);
        const int cy = clampInt(y, 0, srcH - 1);
        const uint8_t* p = src + static_cast<size_t>(cy) * srcStride + static_cast<size_t>(cx) * 4;
        r = static_cast<float>(p[0]);
        g = static_cast<float>(p[1]);
        b = static_cast<float>(p[2]);
        a = static_cast<float>(p[3]);
    };

    const float scaleX = static_cast<float>(srcW) / static_cast<float>(dstW);
    const float scaleY = static_cast<float>(srcH) / static_cast<float>(dstH);

    parallelForRows(dstH, [&](int yStart, int yEnd) {
    for (int dy = yStart; dy < yEnd; ++dy) {
        const float srcYf = (static_cast<float>(dy) + 0.5f) * scaleY - 0.5f;
        const int iy = static_cast<int>(std::floor(srcYf));
        const float fy = srcYf - static_cast<float>(iy);
        uint8_t* outRow = dst + static_cast<size_t>(dy) * dstStride;

        for (int dx = 0; dx < dstW; ++dx) {
            const float srcXf = (static_cast<float>(dx) + 0.5f) * scaleX - 0.5f;
            const int ix = static_cast<int>(std::floor(srcXf));
            const float fx = srcXf - static_cast<float>(ix);

            // Sample central 2x2 neighborhood for gradient direction & anti-ringing bounds.
            float r00, g00, b00, a00;
            float r10, g10, b10, a10;
            float r01, g01, b01, a01;
            float r11, g11, b11, a11;
            fetch(ix, iy, r00, g00, b00, a00);
            fetch(ix + 1, iy, r10, g10, b10, a10);
            fetch(ix, iy + 1, r01, g01, b01, a01);
            fetch(ix + 1, iy + 1, r11, g11, b11, a11);

            const float l00 = computeLuma(r00, g00, b00);
            const float l10 = computeLuma(r10, g10, b10);
            const float l01 = computeLuma(r01, g01, b01);
            const float l11 = computeLuma(r11, g11, b11);

            // Sobel-like edge direction across the 2x2 cell
            const float gx = (l10 - l00) + (l11 - l01);
            const float gy = (l01 - l00) + (l11 - l10);
            const float gradMagSq = gx * gx + gy * gy;

            float dirX = 1.0f;
            float dirY = 0.0f;
            float aniso = 0.0f;
            if (gradMagSq > 1.0e-3f) {
                const float invMag = 1.0f / std::sqrt(gradMagSq);
                // Tangent vector perpendicular to gradient runs along the edge contour.
                dirX = -gy * invMag;
                dirY = gx * invMag;
                aniso = clampFloat(std::sqrt(gradMagSq) / 140.0f, 0.0f, 1.0f);
            }

            // Stretch kernel along edge tangent and tighten perpendicular to edge.
            const float stretchAlong = 1.0f + aniso * 0.85f;
            const float squeezeAcross = 1.0f - aniso * 0.35f;
            const float invAlongSq = 1.0f / (stretchAlong * stretchAlong);
            const float invAcrossSq = 1.0f / (squeezeAcross * squeezeAcross);
            const float lob = 0.5f - 0.25f * aniso;

            float accR = 0.0f;
            float accG = 0.0f;
            float accB = 0.0f;
            float accW = 0.0f;

            // 12-tap EASU cross footprint inside the 4x4 neighborhood
            for (int oy = -1; oy <= 2; ++oy) {
                for (int ox = -1; ox <= 2; ++ox) {
                    if ((ox == -1 || ox == 2) && (oy == -1 || oy == 2)) {
                        continue;
                    }
                    const float px = static_cast<float>(ox) - fx;
                    const float py = static_cast<float>(oy) - fy;

                    const float pAlong = px * dirX + py * dirY;
                    const float pAcross = -px * dirY + py * dirX;

                    float d2 = (pAlong * pAlong) * invAlongSq + (pAcross * pAcross) * invAcrossSq;
                    d2 = std::min(d2, 2.0f / std::max(0.15f, lob));

                    // Windowed Lanczos2-like rational lobe from FidelityFX EASU
                    float wA = (2.0f / 5.0f) * d2 - 1.0f;
                    float wB = lob * d2 - 1.0f;
                    wA *= wA;
                    wB *= wB;
                    wA = (25.0f / 16.0f) * wA - (9.0f / 16.0f);
                    const float w = wA * wB;

                    float pr, pg, pb, pa;
                    fetch(ix + ox, iy + oy, pr, pg, pb, pa);
                    accR += pr * w;
                    accG += pg * w;
                    accB += pb * w;
                    accW += w;
                }
            }

            float outR, outG, outB;
            if (std::fabs(accW) > 1.0e-5f) {
                const float invW = 1.0f / accW;
                outR = accR * invW;
                outG = accG * invW;
                outB = accB * invW;
            } else {
                const float b0 = (1.0f - fx) * (1.0f - fy);
                const float b1 = fx * (1.0f - fy);
                const float b2 = (1.0f - fx) * fy;
                const float b3 = fx * fy;
                outR = r00 * b0 + r10 * b1 + r01 * b2 + r11 * b3;
                outG = g00 * b0 + g10 * b1 + g01 * b2 + g11 * b3;
                outB = b00 * b0 + b10 * b1 + b01 * b2 + b11 * b3;
            }

            // Anti-ringing clamp against central 2x2 neighborhood.
            const float minR = std::min({r00, r10, r01, r11});
            const float maxR = std::max({r00, r10, r01, r11});
            const float minG = std::min({g00, g10, g01, g11});
            const float maxG = std::max({g00, g10, g01, g11});
            const float minB = std::min({b00, b10, b01, b11});
            const float maxB = std::max({b00, b10, b01, b11});

            outR = clampFloat(outR, minR, maxR);
            outG = clampFloat(outG, minG, maxG);
            outB = clampFloat(outB, minB, maxB);

            const float outA =
                (a00 * (1.0f - fx) + a10 * fx) * (1.0f - fy) +
                (a01 * (1.0f - fx) + a11 * fx) * fy;

            uint8_t* dstPx = outRow + static_cast<size_t>(dx) * 4;
            dstPx[0] = clampToByte(outR);
            dstPx[1] = clampToByte(outG);
            dstPx[2] = clampToByte(outB);
            dstPx[3] = clampToByte(outA);
        }
    }
    });
}

// AMD FSR 1.0 RCAS (Contrast-Adaptive Sharpening) + subtle Anime4K dark-line push.
void rcasAndLinePushRgba(
    const uint8_t* src,
    uint8_t* dst,
    int width,
    int height,
    float sharpness,
    float linePushStrength
) {
    if (width < 3 || height < 3) {
        if (src != dst) {
            std::memcpy(dst, src, static_cast<size_t>(width) * static_cast<size_t>(height) * 4);
        }
        return;
    }

    const size_t stride = static_cast<size_t>(width) * 4;
    const float peak = -1.0f / std::max(4.0f, 8.0f - 3.0f * clampFloat(sharpness, 0.0f, 1.0f));

    parallelForRows(height, [&](int yStart, int yEnd) {
    for (int y = yStart; y < yEnd; ++y) {
        const int yUp = std::max(0, y - 1);
        const int yDn = std::min(height - 1, y + 1);
        const uint8_t* rowC = src + static_cast<size_t>(y) * stride;
        const uint8_t* rowU = src + static_cast<size_t>(yUp) * stride;
        const uint8_t* rowD = src + static_cast<size_t>(yDn) * stride;
        uint8_t* outRow = dst + static_cast<size_t>(y) * stride;

        for (int x = 0; x < width; ++x) {
            const int xLt = std::max(0, x - 1);
            const int xRt = std::min(width - 1, x + 1);

            const uint8_t* pE = rowC + static_cast<size_t>(x) * 4;
            const uint8_t* pN = rowU + static_cast<size_t>(x) * 4;
            const uint8_t* pS = rowD + static_cast<size_t>(x) * 4;
            const uint8_t* pW = rowC + static_cast<size_t>(xLt) * 4;
            const uint8_t* pR = rowC + static_cast<size_t>(xRt) * 4;

            const float eR = pE[0] * (1.0f / 255.0f);
            const float eG = pE[1] * (1.0f / 255.0f);
            const float eB = pE[2] * (1.0f / 255.0f);

            const float nR = pN[0] * (1.0f / 255.0f), nG = pN[1] * (1.0f / 255.0f), nB = pN[2] * (1.0f / 255.0f);
            const float sR = pS[0] * (1.0f / 255.0f), sG = pS[1] * (1.0f / 255.0f), sB = pS[2] * (1.0f / 255.0f);
            const float wR = pW[0] * (1.0f / 255.0f), wG = pW[1] * (1.0f / 255.0f), wB = pW[2] * (1.0f / 255.0f);
            const float rR = pR[0] * (1.0f / 255.0f), rG = pR[1] * (1.0f / 255.0f), rB = pR[2] * (1.0f / 255.0f);

            const float mnR = std::min({nR, sR, wR, rR, eR});
            const float mnG = std::min({nG, sG, wG, rG, eG});
            const float mnB = std::min({nB, sB, wB, rB, eB});

            const float mxR = std::max({nR, sR, wR, rR, eR});
            const float mxG = std::max({nG, sG, wG, rG, eG});
            const float mxB = std::max({nB, sB, wB, rB, eB});

            const float eps = 1.0e-5f;
            const float hitMinR = std::min(mnR, eR) / std::max(4.0f * mxR, eps);
            const float hitMinG = std::min(mnG, eG) / std::max(4.0f * mxG, eps);
            const float hitMinB = std::min(mnB, eB) / std::max(4.0f * mxB, eps);

            const float hitMaxR = (1.0f - std::max(mxR, eR)) / std::max(4.0f * mnR - 4.0f, -eps);
            const float hitMaxG = (1.0f - std::max(mxG, eG)) / std::max(4.0f * mnG - 4.0f, -eps);
            const float hitMaxB = (1.0f - std::max(mxB, eB)) / std::max(4.0f * mnB - 4.0f, -eps);

            const float lobeR = std::max(-hitMinR, hitMaxR);
            const float lobeG = std::max(-hitMinG, hitMaxG);
            const float lobeB = std::max(-hitMinB, hitMaxB);

            const float w = clampFloat(std::max({lobeR, lobeG, lobeB}), peak, 0.0f);
            const float rcpW = 1.0f / (1.0f + 4.0f * w);

            float outR = clampFloat((eR + w * (nR + sR + wR + rR)) * rcpW, 0.0f, 1.0f);
            float outG = clampFloat((eG + w * (nG + sG + wG + rG)) * rcpW, 0.0f, 1.0f);
            float outB = clampFloat((eB + w * (nB + sB + wB + rB)) * rcpW, 0.0f, 1.0f);

            // Subtle Anime4K luminance push to tighten anti-aliased ink outlines.
            if (linePushStrength > 0.0f) {
                const float lC = computeLuma(outR, outG, outB);
                const float lN = computeLuma(nR, nG, nB);
                const float lS = computeLuma(sR, sG, sB);
                const float lW = computeLuma(wR, wG, wB);
                const float lR = computeLuma(rR, rG, rB);
                const float lMin = std::min({lN, lS, lW, lR, lC});
                const float lMax = std::max({lN, lS, lW, lR, lC});
                const float contrast = lMax - lMin;
                if (contrast > 0.08f && lC < 0.5f * (lMin + lMax)) {
                    const float push = linePushStrength * contrast * (lC - lMin);
                    outR = clampFloat(outR - push, 0.0f, 1.0f);
                    outG = clampFloat(outG - push, 0.0f, 1.0f);
                    outB = clampFloat(outB - push, 0.0f, 1.0f);
                }
            }

            uint8_t* dstPx = outRow + static_cast<size_t>(x) * 4;
            dstPx[0] = clampToByte(outR * 255.0f);
            dstPx[1] = clampToByte(outG * 255.0f);
            dstPx[2] = clampToByte(outB * 255.0f);
            dstPx[3] = pE[3];
        }
    }
    });
}

#if PUTYSCALE_HAS_NCNN
void upscaleAlphaBilinear(
    const uint8_t* srcRgba,
    int srcW,
    int srcH,
    uint8_t* dstRgba,
    int dstW,
    int dstH
) {
    const float scaleX = static_cast<float>(srcW) / static_cast<float>(dstW);
    const float scaleY = static_cast<float>(srcH) / static_cast<float>(dstH);
    const size_t srcStride = static_cast<size_t>(srcW) * 4;
    const size_t dstStride = static_cast<size_t>(dstW) * 4;

    for (int dy = 0; dy < dstH; ++dy) {
        const float sy = (static_cast<float>(dy) + 0.5f) * scaleY - 0.5f;
        const int y0 = clampInt(static_cast<int>(std::floor(sy)), 0, srcH - 1);
        const int y1 = clampInt(y0 + 1, 0, srcH - 1);
        const float fy = clampFloat(sy - static_cast<float>(y0), 0.0f, 1.0f);

        const uint8_t* row0 = srcRgba + static_cast<size_t>(y0) * srcStride;
        const uint8_t* row1 = srcRgba + static_cast<size_t>(y1) * srcStride;
        uint8_t* outRow = dstRgba + static_cast<size_t>(dy) * dstStride;

        for (int dx = 0; dx < dstW; ++dx) {
            const float sx = (static_cast<float>(dx) + 0.5f) * scaleX - 0.5f;
            const int x0 = clampInt(static_cast<int>(std::floor(sx)), 0, srcW - 1);
            const int x1 = clampInt(x0 + 1, 0, srcW - 1);
            const float fx = clampFloat(sx - static_cast<float>(x0), 0.0f, 1.0f);

            const float a00 = static_cast<float>(row0[static_cast<size_t>(x0) * 4 + 3]);
            const float a10 = static_cast<float>(row0[static_cast<size_t>(x1) * 4 + 3]);
            const float a01 = static_cast<float>(row1[static_cast<size_t>(x0) * 4 + 3]);
            const float a11 = static_cast<float>(row1[static_cast<size_t>(x1) * 4 + 3]);

            const float a = (a00 * (1.0f - fx) + a10 * fx) * (1.0f - fy) +
                            (a01 * (1.0f - fx) + a11 * fx) * fy;
            outRow[static_cast<size_t>(dx) * 4 + 3] = clampToByte(a);
        }
    }
}

std::vector<int> buildTileStarts(int fullSize, int tileSize, int overlap) {
    std::vector<int> starts;
    if (fullSize <= tileSize) {
        starts.push_back(0);
        return starts;
    }
    const int step = std::max(16, tileSize - overlap);
    int pos = 0;
    while (pos + tileSize < fullSize) {
        starts.push_back(pos);
        pos += step;
    }
    const int last = fullSize - tileSize;
    if (starts.empty() || starts.back() != last) {
        starts.push_back(last);
    }
    return starts;
}

inline float cosineRamp(int i, int span) {
    if (span <= 0) return 1.0f;
    const float t = (static_cast<float>(i) + 0.5f) / static_cast<float>(span);
    return 0.5f * (1.0f - std::cos(kPi * t));
}
#endif

}  // namespace

UpscalerEngine::~UpscalerEngine() {
    release();
}

int UpscalerEngine::chooseAutoTileSize(int vramBudgetMb) {
    if (vramBudgetMb >= 6144) return 256;
    if (vramBudgetMb >= 3072) return 192;
    return 128;
}

void UpscalerEngine::configure(bool useVulkan, bool useFp16, int vramBudgetMb) {
    useVulkan_ = useVulkan;
    useFp16_ = useFp16;
    vramBudgetMb_ = vramBudgetMb;
    tileSize_ = chooseAutoTileSize(vramBudgetMb);
}

bool UpscalerEngine::loadModel(
    const std::string& modelId,
    const std::string& paramPath,
    const std::string& binPath,
    int scale,
    int denoiseLevel,
    int tileSize,
    bool useFp16
) {
    release();

    modelId_ = modelId;
    modelScale_ = (scale == 4) ? 4 : 2;
    denoiseLevel_ = clampInt(denoiseLevel, 0, 3);
    useFp16_ = useFp16;
    tileSize_ = resolveTileSize(tileSize, vramBudgetMb_);

    if (modelId == "anime4k_fsr_fast" || paramPath.empty() || binPath.empty()) {
        LOGI("Upscaler ready in built-in Anime4K+FSR fast mode (scale=%dx, denoise=%d, tile=%d)",
             modelScale_, denoiseLevel_, tileSize_);
        return true;
    }

#if PUTYSCALE_HAS_NCNN
    if (!fileExistsReadable(paramPath) || !fileExistsReadable(binPath)) {
        LOGE("Upscaler model files missing: param='%s' bin='%s'",
             paramPath.c_str(), binPath.c_str());
        return false;
    }

    const bool hasVkGpu = useVulkan_ && (ncnn::get_gpu_count() > 0);
    const int cpuCores = static_cast<int>(std::thread::hardware_concurrency());
    net_.opt.num_threads = clampInt(cpuCores > 0 ? cpuCores : 4, 1, 16);
    net_.opt.use_vulkan_compute = hasVkGpu;
    // Avoid slow software FP16 emulation on ARM64 CPUs without ARMv8.2 FP16; use native FP32 NEON.
    const bool enableFp16 = useFp16_ && hasVkGpu;
    net_.opt.use_fp16_packed = enableFp16;
    net_.opt.use_fp16_storage = enableFp16;
    net_.opt.use_fp16_arithmetic = enableFp16;
    net_.opt.use_packing_layout = true;
    net_.opt.use_winograd_convolution = true;
    net_.opt.use_sgemm_convolution = true;
    net_.opt.use_int8_inference = false;
    net_.opt.lightmode = true;

    if (net_.load_param(paramPath.c_str()) != 0) {
        LOGE("ncnn load_param failed for '%s'", paramPath.c_str());
        net_.clear();
        return false;
    }
    if (net_.load_model(binPath.c_str()) != 0) {
        LOGE("ncnn load_model failed for '%s'", binPath.c_str());
        net_.clear();
        return false;
    }

    const auto inNames = net_.input_names();
    const auto outNames = net_.output_names();
    inputName_ = (!inNames.empty() && inNames[0]) ? std::string(inNames[0]) : "data";
    outputName_ = (!outNames.empty() && outNames[0]) ? std::string(outNames[0]) : "output";

    ncnnModelLoaded_ = true;
    LOGI("ncnn upscaler loaded: id='%s' scale=%dx tile=%d vk=%d fp16=%d in='%s' out='%s'",
         modelId_.c_str(), modelScale_, tileSize_, hasVkGpu ? 1 : 0, useFp16_ ? 1 : 0,
         inputName_.c_str(), outputName_.c_str());
    return true;
#else
    LOGW("ncnn is not linked (PUTYSCALE_HAS_NCNN=0); model '%s' will use fast Anime4K+FSR fallback",
         modelId_.c_str());
    return true;
#endif
}

void UpscalerEngine::release() {
#if PUTYSCALE_HAS_NCNN
    net_.clear();
    inputName_.clear();
    outputName_.clear();
#endif
    ncnnModelLoaded_ = false;
    modelId_.clear();
}

int UpscalerEngine::upscale(
    const uint8_t* inRgba,
    uint8_t* outRgba,
    int width,
    int height,
    int scale,
    int denoiseLevel,
    bool useFastShader
) {
    if (!inRgba || !outRgba || width <= 0 || height <= 0) {
        return ENGINE_ERR_INVALID_ARG;
    }
    if (scale != 2 && scale != 4) {
        return ENGINE_ERR_INVALID_ARG;
    }

    const int effDenoise = clampInt(denoiseLevel, 0, 3);

#if PUTYSCALE_HAS_NCNN
    if (!useFastShader && ncnnModelLoaded_) {
        if (scale == modelScale_) {
            const int rc = upscaleNcnnTiled(inRgba, outRgba, width, height, scale, effDenoise);
            if (rc == ENGINE_OK) {
                return ENGINE_OK;
            }
            LOGW("ncnn tiled upscale failed (rc=%d), falling back to Anime4K+FSR", rc);
        } else {
            // Run native model scale (e.g. 4x) and bilinear-downsample to target scale (e.g. 2x).
            const int modelW = width * modelScale_;
            const int modelH = height * modelScale_;
            const int targetW = width * scale;
            const int targetH = height * scale;
            std::vector<uint8_t> modelBuf(
                static_cast<size_t>(modelW) * static_cast<size_t>(modelH) * 4
            );
            const int rc = upscaleNcnnTiled(inRgba, modelBuf.data(), width, height, modelScale_, effDenoise);
            if (rc == ENGINE_OK) {
                const float scaleX = static_cast<float>(modelW) / static_cast<float>(targetW);
                const float scaleY = static_cast<float>(modelH) / static_cast<float>(targetH);
                for (int y = 0; y < targetH; ++y) {
                    const float sy = clampFloat((y + 0.5f) * scaleY - 0.5f, 0.0f, static_cast<float>(modelH - 1));
                    const int y0 = static_cast<int>(std::floor(sy));
                    const int y1 = std::min(modelH - 1, y0 + 1);
                    const float fy = sy - y0;
                    for (int x = 0; x < targetW; ++x) {
                        const float sx = clampFloat((x + 0.5f) * scaleX - 0.5f, 0.0f, static_cast<float>(modelW - 1));
                        const int x0 = static_cast<int>(std::floor(sx));
                        const int x1 = std::min(modelW - 1, x0 + 1);
                        const float fx = sx - x0;
                        const uint8_t* p00 = modelBuf.data() + (static_cast<size_t>(y0) * modelW + x0) * 4;
                        const uint8_t* p10 = modelBuf.data() + (static_cast<size_t>(y0) * modelW + x1) * 4;
                        const uint8_t* p01 = modelBuf.data() + (static_cast<size_t>(y1) * modelW + x0) * 4;
                        const uint8_t* p11 = modelBuf.data() + (static_cast<size_t>(y1) * modelW + x1) * 4;
                        uint8_t* dst = outRgba + (static_cast<size_t>(y) * targetW + x) * 4;
                        for (int ch = 0; ch < 4; ++ch) {
                            const float top = p00[ch] + (p10[ch] - p00[ch]) * fx;
                            const float bot = p01[ch] + (p11[ch] - p01[ch]) * fx;
                            dst[ch] = clampToByte(top + (bot - top) * fy);
                        }
                    }
                }
                return ENGINE_OK;
            }
            LOGW("ncnn cross-scale upscale failed (rc=%d), falling back to Anime4K+FSR", rc);
        }
    }
#endif

    return upscaleFastAnime4kFsr(inRgba, outRgba, width, height, scale, effDenoise);
}

int UpscalerEngine::upscaleFastAnime4kFsr(
    const uint8_t* inRgba,
    uint8_t* outRgba,
    int width,
    int height,
    int scale,
    int denoiseLevel
) {
    if (width > std::numeric_limits<int>::max() / scale ||
        height > std::numeric_limits<int>::max() / scale) {
        return ENGINE_ERR_INVALID_ARG;
    }
    size_t inBytes = 0;
    size_t outBytes = 0;
    const int outW = width * scale;
    const int outH = height * scale;
    if (!computeRgbaBufferBytes(width, height, inBytes) ||
        !computeRgbaBufferBytes(outW, outH, outBytes)) {
        return ENGINE_ERR_INVALID_ARG;
    }

    const uint8_t* stageSrc = inRgba;
    std::vector<uint8_t> denoisedBuf;

    if (denoiseLevel > 0 && width >= 3 && height >= 3) {
        denoisedBuf.resize(inBytes);
        bilateralDenoiseRgba(inRgba, denoisedBuf.data(), width, height, denoiseLevel);
        stageSrc = denoisedBuf.data();
    }

    std::vector<uint8_t> stageTemp(outBytes);

    if (scale == 4) {
        // Two-pass 2x -> 2x Anime4K/EASU cascade keeps diagonal anime lines razor crisp.
        const int midW = width * 2;
        const int midH = height * 2;
        std::vector<uint8_t> midA(static_cast<size_t>(midW) * static_cast<size_t>(midH) * 4);
        std::vector<uint8_t> midB(midA.size());

        easuUpscaleRgba(stageSrc, width, height, midA.data(), midW, midH);
        rcasAndLinePushRgba(midA.data(), midB.data(), midW, midH, 0.45f, 0.20f);
        easuUpscaleRgba(midB.data(), midW, midH, stageTemp.data(), outW, outH);
        rcasAndLinePushRgba(stageTemp.data(), outRgba, outW, outH, 0.72f, 0.30f);
    } else {
        easuUpscaleRgba(stageSrc, width, height, stageTemp.data(), outW, outH);
        rcasAndLinePushRgba(stageTemp.data(), outRgba, outW, outH, 0.68f, 0.28f);
    }

    return ENGINE_OK;
}

#if PUTYSCALE_HAS_NCNN
int UpscalerEngine::upscaleNcnnTiled(
    const uint8_t* inRgba,
    uint8_t* outRgba,
    int width,
    int height,
    int scale,
    int denoiseLevel
) {
    const int outW = width * scale;
    const int outH = height * scale;
    const int tileSz = resolveTileSize(tileSize_, vramBudgetMb_);
    const int padIn = kTileContextPadPx;
    const int padOut = padIn * scale;
    const int overlapIn = kTileOverlapPx;
    const int overlapOut = overlapIn * scale;

    const std::vector<int> xStarts = buildTileStarts(width, tileSz, overlapIn);
    const std::vector<int> yStarts = buildTileStarts(height, tileSz, overlapIn);
    const size_t srcStride = static_cast<size_t>(width) * 4;
    const size_t dstStride = static_cast<size_t>(outW) * 4;

    std::vector<float> carryRgb;
    std::vector<float> carryW;
    int prevRowOutEnd = 0;

    for (size_t ry = 0; ry < yStarts.size(); ++ry) {
        const int y0 = yStarts[ry];
        const int th = std::min(tileSz, height - y0);
        const int oy0 = y0 * scale;
        const int oth = th * scale;
        const int oyEnd = oy0 + oth;

        const bool hasTop = (ry > 0);
        const bool hasBottom = (ry + 1 < yStarts.size());
        const int topOverlapOut = hasTop ? std::max(0, prevRowOutEnd - oy0) : 0;
        const int nextRowOutStart = hasBottom ? (yStarts[ry + 1] * scale) : oyEnd;
        const int bottomOverlapOut = hasBottom ? std::max(0, oyEnd - nextRowOutStart) : 0;

        // Band float accumulation keeps peak memory tiny even at 4K/8K output.
        const size_t bandPixels = static_cast<size_t>(outW) * static_cast<size_t>(oth);
        std::vector<float> bandRgb(bandPixels * 3, 0.0f);
        std::vector<float> bandW(bandPixels, 0.0f);

        int prevColOutEnd = 0;
        for (size_t rx = 0; rx < xStarts.size(); ++rx) {
            const int x0 = xStarts[rx];
            const int tw = std::min(tileSz, width - x0);
            const int ox0 = x0 * scale;
            const int otw = tw * scale;
            const int oxEnd = ox0 + otw;

            const bool hasLeft = (rx > 0);
            const bool hasRight = (rx + 1 < xStarts.size());
            const int leftOverlapOut = hasLeft ? std::max(0, prevColOutEnd - ox0) : 0;
            const int nextColOutStart = hasRight ? (xStarts[rx + 1] * scale) : oxEnd;
            const int rightOverlapOut = hasRight ? std::max(0, oxEnd - nextColOutStart) : 0;

            // Prepare replicate-padded RGB planar input tile for ncnn.
            const int inTileW = tw + 2 * padIn;
            const int inTileH = th + 2 * padIn;
            ncnn::Mat inMat(inTileW, inTileH, 3);
            if (inMat.empty()) {
                return ENGINE_ERR_OUT_OF_MEMORY;
            }
            float* dstR = inMat.channel(0);
            float* dstG = inMat.channel(1);
            float* dstB = inMat.channel(2);

            for (int ty = 0; ty < inTileH; ++ty) {
                const int sy = clampInt(y0 + ty - padIn, 0, height - 1);
                const uint8_t* srcRow = inRgba + static_cast<size_t>(sy) * srcStride;
                const int rowOff = ty * inTileW;
                for (int tx = 0; tx < inTileW; ++tx) {
                    const int sx = clampInt(x0 + tx - padIn, 0, width - 1);
                    const uint8_t* px = srcRow + static_cast<size_t>(sx) * 4;
                    dstR[rowOff + tx] = static_cast<float>(px[0]) * (1.0f / 255.0f);
                    dstG[rowOff + tx] = static_cast<float>(px[1]) * (1.0f / 255.0f);
                    dstB[rowOff + tx] = static_cast<float>(px[2]) * (1.0f / 255.0f);
                }
            }

            ncnn::Extractor ex = net_.create_extractor();
            if (ex.input(inputName_.c_str(), inMat) != 0) {
                return ENGINE_ERR_INFERENCE_FAILED;
            }
            ncnn::Mat outMat;
            if (ex.extract(outputName_.c_str(), outMat) != 0) {
                return ENGINE_ERR_INFERENCE_FAILED;
            }

            const int expectedW = inTileW * scale;
            const int expectedH = inTileH * scale;
            if (outMat.c < 3 || outMat.w < expectedW || outMat.h < expectedH) {
                // Support models without context expansion if output matches padded input crop.
                if (outMat.c < 3 || outMat.w < otw || outMat.h < oth) {
                    LOGE("Unexpected ncnn output tensor shape: %dx%dx%d",
                         outMat.w, outMat.h, outMat.c);
                    return ENGINE_ERR_INFERENCE_FAILED;
                }
            }

            const int cropX = (outMat.w >= expectedW) ? padOut : 0;
            const int cropY = (outMat.h >= expectedH) ? padOut : 0;
            const float* outR = outMat.channel(0);
            const float* outG = outMat.channel(1);
            const float* outB = outMat.channel(2);

            // Feathered cosine ramp weights across the tile overlaps (partition of unity).
            const int leftFade = std::min(leftOverlapOut, overlapOut);
            const int rightFade = std::min(rightOverlapOut, overlapOut);
            const int topFade = std::min(topOverlapOut, overlapOut);
            const int bottomFade = std::min(bottomOverlapOut, overlapOut);

            const int leftZeroEnd = hasLeft ? std::max(0, leftOverlapOut - leftFade) : 0;
            const int topZeroEnd = hasTop ? std::max(0, topOverlapOut - topFade) : 0;

            std::vector<float> wx(static_cast<size_t>(otw), 1.0f);
            for (int x = 0; x < otw; ++x) {
                float w = 1.0f;
                if (hasLeft) {
                    if (x < leftZeroEnd) {
                        w = 0.0f;
                    } else if (x < leftOverlapOut) {
                        w = std::min(w, cosineRamp(x - leftZeroEnd, leftFade));
                    }
                }
                if (hasRight && x >= otw - rightFade) {
                    const int d = otw - 1 - x;
                    w = std::min(w, cosineRamp(d, rightFade));
                }
                wx[static_cast<size_t>(x)] = w;
            }

            for (int y = 0; y < oth; ++y) {
                float wy = 1.0f;
                if (hasTop) {
                    if (y < topZeroEnd) {
                        wy = 0.0f;
                    } else if (y < topOverlapOut) {
                        wy = std::min(wy, cosineRamp(y - topZeroEnd, topFade));
                    }
                }
                if (hasBottom && y >= oth - bottomFade) {
                    const int d = oth - 1 - y;
                    wy = std::min(wy, cosineRamp(d, bottomFade));
                }
                if (wy <= 0.0f) {
                    continue;
                }

                const int matRow = (y + cropY) * outMat.w + cropX;
                const size_t bandRow = static_cast<size_t>(y) * static_cast<size_t>(outW) +
                                       static_cast<size_t>(ox0);

                for (int x = 0; x < otw; ++x) {
                    const float w = wy * wx[static_cast<size_t>(x)];
                    if (w <= 0.0f) {
                        continue;
                    }
                    const size_t bIdx = bandRow + static_cast<size_t>(x);
                    bandRgb[bIdx * 3] += clampFloat(outR[matRow + x], 0.0f, 1.0f) * w;
                    bandRgb[bIdx * 3 + 1] += clampFloat(outG[matRow + x], 0.0f, 1.0f) * w;
                    bandRgb[bIdx * 3 + 2] += clampFloat(outB[matRow + x], 0.0f, 1.0f) * w;
                    bandW[bIdx] += w;
                }
            }

            prevColOutEnd = oxEnd;
        }

        // Merge carried-over bottom overlap from previous tile row.
        if (hasTop && topOverlapOut > 0 && !carryW.empty()) {
            const size_t mergePixels = static_cast<size_t>(outW) * static_cast<size_t>(topOverlapOut);
            for (size_t i = 0; i < mergePixels; ++i) {
                bandRgb[i * 3] += carryRgb[i * 3];
                bandRgb[i * 3 + 1] += carryRgb[i * 3 + 1];
                bandRgb[i * 3 + 2] += carryRgb[i * 3 + 2];
                bandW[i] += carryW[i];
            }
        }

        // Flush finalized rows to output RGBA_8888 buffer.
        const int flushRows = oth - bottomOverlapOut;
        for (int y = 0; y < flushRows; ++y) {
            const size_t bandRow = static_cast<size_t>(y) * static_cast<size_t>(outW);
            uint8_t* dstRow = outRgba + static_cast<size_t>(oy0 + y) * dstStride;
            for (int x = 0; x < outW; ++x) {
                const size_t bIdx = bandRow + static_cast<size_t>(x);
                const float w = bandW[bIdx];
                const float invW = (w > 1.0e-5f) ? (1.0f / w) : 1.0f;
                dstRow[static_cast<size_t>(x) * 4] = clampToByte(bandRgb[bIdx * 3] * invW * 255.0f);
                dstRow[static_cast<size_t>(x) * 4 + 1] = clampToByte(bandRgb[bIdx * 3 + 1] * invW * 255.0f);
                dstRow[static_cast<size_t>(x) * 4 + 2] = clampToByte(bandRgb[bIdx * 3 + 2] * invW * 255.0f);
                dstRow[static_cast<size_t>(x) * 4 + 3] = 255;
            }
        }

        // Save bottom overlap strip for the next tile row.
        if (hasBottom && bottomOverlapOut > 0) {
            const size_t carryPixels = static_cast<size_t>(outW) * static_cast<size_t>(bottomOverlapOut);
            carryRgb.resize(carryPixels * 3);
            carryW.resize(carryPixels);
            const size_t startPixel = static_cast<size_t>(flushRows) * static_cast<size_t>(outW);
            std::memcpy(carryRgb.data(), bandRgb.data() + startPixel * 3,
                        carryPixels * 3 * sizeof(float));
            std::memcpy(carryW.data(), bandW.data() + startPixel,
                        carryPixels * sizeof(float));
        } else {
            carryRgb.clear();
            carryW.clear();
        }

        prevRowOutEnd = oyEnd;
    }

    upscaleAlphaBilinear(inRgba, width, height, outRgba, outW, outH);

    // Optional light post-denoise if requested on neural models without built-in denoise suffix.
    if (denoiseLevel > 0 && modelId_.find("denoise") == std::string::npos) {
        std::vector<uint8_t> tmp(static_cast<size_t>(outW) * static_cast<size_t>(outH) * 4);
        bilateralDenoiseRgba(outRgba, tmp.data(), outW, outH, 1);
        std::memcpy(outRgba, tmp.data(), tmp.size());
    }

    return ENGINE_OK;
}
#endif

}  // namespace putyscale
