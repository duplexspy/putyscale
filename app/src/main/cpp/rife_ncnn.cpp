#include "rife_ncnn.h"
#include "engine_common.h"

#include <algorithm>
#include <cmath>
#include <cstdio>
#include <vector>

#if PUTYSCALE_HAS_NCNN
#include <gpu.h>
#include <layer.h>
#include <mat.h>
#endif

namespace putyscale {
namespace {

#if PUTYSCALE_HAS_NCNN
inline bool fileExistsReadable(const std::string& path) {
    if (path.empty()) return false;
    FILE* f = std::fopen(path.c_str(), "rb");
    if (!f) return false;
    std::fclose(f);
    return true;
}

// Custom ncnn layer matching nihui/rife-ncnn-vulkan "rife.Warp".
// bottom_blobs[0]: feature/image tensor (C x H x W)
// bottom_blobs[1]: optical flow tensor (2 x H x W: flow_x, flow_y in pixels)
class RifeWarpLayer : public ncnn::Layer {
public:
    RifeWarpLayer() {
        one_blob_only = false;
        support_inplace = false;
    }

    int forward(
        const std::vector<ncnn::Mat>& bottom_blobs,
        std::vector<ncnn::Mat>& top_blobs,
        const ncnn::Option& opt
    ) const override {
        if (bottom_blobs.size() < 2 || top_blobs.empty()) {
            return -1;
        }
        const ncnn::Mat& image = bottom_blobs[0];
        const ncnn::Mat& flow = bottom_blobs[1];
        const int w = image.w;
        const int h = image.h;
        const int channels = image.c;
        if (w <= 0 || h <= 0 || flow.c < 2) {
            return -1;
        }

        ncnn::Mat& top = top_blobs[0];
        top.create(w, h, channels, image.elemsize, opt.blob_allocator);
        if (top.empty()) {
            return -100;
        }

        const float* fxPtr = flow.channel(0);
        const float* fyPtr = flow.channel(1);
        const float maxX = static_cast<float>(w - 1);
        const float maxY = static_cast<float>(h - 1);
        const float flowScaleX = (flow.w == w) ? 1.0f : (static_cast<float>(w) / static_cast<float>(flow.w));
        const float flowScaleY = (flow.h == h) ? 1.0f : (static_cast<float>(h) / static_cast<float>(flow.h));

        parallelForRows(h, [&](int yStart, int yEnd) {
            for (int c = 0; c < channels; ++c) {
                const float* src = image.channel(c);
                float* dst = top.channel(c);
                for (int y = yStart; y < yEnd; ++y) {
                    const int flowY = clampInt(static_cast<int>(y / flowScaleY), 0, flow.h - 1);
                    for (int x = 0; x < w; ++x) {
                        const int flowX = clampInt(static_cast<int>(x / flowScaleX), 0, flow.w - 1);
                        const int fIdx = flowY * flow.w + flowX;
                        const float rawFx = fxPtr[fIdx];
                        const float rawFy = fyPtr[fIdx];
                        const float safeFx = std::isfinite(rawFx) ? rawFx : 0.0f;
                        const float safeFy = std::isfinite(rawFy) ? rawFy : 0.0f;
                        const float sx = clampFloat(static_cast<float>(x) + safeFx * flowScaleX, 0.0f, maxX);
                        const float sy = clampFloat(static_cast<float>(y) + safeFy * flowScaleY, 0.0f, maxY);

                        const int x0 = static_cast<int>(std::floor(sx));
                        const int y0 = static_cast<int>(std::floor(sy));
                        const int x1 = std::min(w - 1, x0 + 1);
                        const int y1 = std::min(h - 1, y0 + 1);
                        const float ax = sx - static_cast<float>(x0);
                        const float ay = sy - static_cast<float>(y0);

                        const float v00 = src[y0 * w + x0];
                        const float v10 = src[y0 * w + x1];
                        const float v01 = src[y1 * w + x0];
                        const float v11 = src[y1 * w + x1];

                        const float topVal = v00 + (v10 - v00) * ax;
                        const float botVal = v01 + (v11 - v01) * ax;
                        dst[y * w + x] = topVal + (botVal - topVal) * ay;
                    }
                }
            }
        });
        return 0;
    }
};

ncnn::Layer* createRifeWarpLayer(void* /*userdata*/) {
    return new RifeWarpLayer();
}
#endif

inline void sampleRgbaBilinear(
    const uint8_t* src,
    int width,
    int height,
    float x,
    float y,
    float& outR,
    float& outG,
    float& outB,
    float& outA
) {
    x = clampFloat(x, 0.0f, static_cast<float>(width - 1));
    y = clampFloat(y, 0.0f, static_cast<float>(height - 1));

    const int x0 = static_cast<int>(std::floor(x));
    const int y0 = static_cast<int>(std::floor(y));
    const int x1 = std::min(width - 1, x0 + 1);
    const int y1 = std::min(height - 1, y0 + 1);
    const float fx = x - static_cast<float>(x0);
    const float fy = y - static_cast<float>(y0);

    const size_t stride = static_cast<size_t>(width) * 4;
    const uint8_t* p00 = src + static_cast<size_t>(y0) * stride + static_cast<size_t>(x0) * 4;
    const uint8_t* p10 = src + static_cast<size_t>(y0) * stride + static_cast<size_t>(x1) * 4;
    const uint8_t* p01 = src + static_cast<size_t>(y1) * stride + static_cast<size_t>(x0) * 4;
    const uint8_t* p11 = src + static_cast<size_t>(y1) * stride + static_cast<size_t>(x1) * 4;

    const float w00 = (1.0f - fx) * (1.0f - fy);
    const float w10 = fx * (1.0f - fy);
    const float w01 = (1.0f - fx) * fy;
    const float w11 = fx * fy;

    outR = p00[0] * w00 + p10[0] * w10 + p01[0] * w01 + p11[0] * w11;
    outG = p00[1] * w00 + p10[1] * w10 + p01[1] * w01 + p11[1] * w11;
    outB = p00[2] * w00 + p10[2] * w10 + p01[2] * w01 + p11[2] * w11;
    outA = p00[3] * w00 + p10[3] * w10 + p01[3] * w01 + p11[3] * w11;
}

struct MotionVector {
    float dx = 0.0f;
    float dy = 0.0f;
    float confidence = 0.0f;  // [0, 1] where 1 = crisp block match
};

// Fast diamond-search block matching on a luminance grid.
MotionVector estimateBlockMv(
    const std::vector<float>& luma0,
    const std::vector<float>& luma1,
    int lw,
    int lh,
    int bx,
    int by,
    int blockSize,
    int maxRadius
) {
    auto blockSad = [&](int dx, int dy) -> float {
        float sum = 0.0f;
        int count = 0;
        for (int y = 0; y < blockSize; y += 2) {
            const int y0 = by + y;
            const int y1 = y0 + dy;
            if (y0 < 0 || y0 >= lh || y1 < 0 || y1 >= lh) continue;
            for (int x = 0; x < blockSize; x += 2) {
                const int x0 = bx + x;
                const int x1 = x0 + dx;
                if (x0 < 0 || x0 >= lw || x1 < 0 || x1 >= lw) continue;
                const float diff =
                    luma0[static_cast<size_t>(y0) * static_cast<size_t>(lw) + static_cast<size_t>(x0)] -
                    luma1[static_cast<size_t>(y1) * static_cast<size_t>(lw) + static_cast<size_t>(x1)];
                sum += std::fabs(diff);
                ++count;
            }
        }
        return (count > 0) ? (sum / static_cast<float>(count)) : 255.0f;
    };

    int bestDx = 0;
    int bestDy = 0;
    float bestSad = blockSad(0, 0);

    // Coarse-to-fine diamond search
    for (int step = std::max(1, maxRadius / 2); step >= 1; step /= 2) {
        static constexpr int kDirs[4][2] = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
        bool improved = true;
        int iter = 0;
        while (improved && iter < 4) {
            improved = false;
            ++iter;
            const int baseDx = bestDx;
            const int baseDy = bestDy;
            for (const auto& d : kDirs) {
                const int candDx = clampInt(baseDx + d[0] * step, -maxRadius, maxRadius);
                const int candDy = clampInt(baseDy + d[1] * step, -maxRadius, maxRadius);
                if (candDx == bestDx && candDy == bestDy) continue;
                // Slight zero-motion bias avoids jitter on flat anime cel regions.
                const float bias = 0.08f * static_cast<float>(std::abs(candDx) + std::abs(candDy));
                const float sad = blockSad(candDx, candDy) + bias;
                if (sad < bestSad) {
                    bestSad = sad;
                    bestDx = candDx;
                    bestDy = candDy;
                    improved = true;
                }
            }
        }
    }

    MotionVector mv;
    mv.dx = static_cast<float>(bestDx);
    mv.dy = static_cast<float>(bestDy);
    // Low SAD yields high motion confidence; high SAD falls back toward smooth linear blend.
    mv.confidence = clampFloat(1.0f - (bestSad / 48.0f), 0.0f, 1.0f);
    return mv;
}

}  // namespace

RifeEngine::~RifeEngine() {
    release();
}

void RifeEngine::configure(bool useVulkan, bool useFp16) {
    useVulkan_ = useVulkan;
    useFp16_ = useFp16;
}

bool RifeEngine::shouldUseUhdScale(int width, int height) const {
    if (uhdMode_ == 1) return true;
    if (uhdMode_ == 2) return false;
    return std::max(width, height) >= 1440;
}

bool RifeEngine::loadModel(
    const std::string& modelId,
    const std::string& paramPath,
    const std::string& binPath,
    int uhdMode,
    bool useFp16
) {
    release();

    modelId_ = modelId;
    uhdMode_ = clampInt(uhdMode, 0, 2);
    useFp16_ = useFp16;

    if (paramPath.empty() || binPath.empty()) {
        LOGI("RIFE initialized in motion-compensated fallback mode (id='%s', uhdMode=%d)",
             modelId_.c_str(), uhdMode_);
        return true;
    }

#if PUTYSCALE_HAS_NCNN
    if (!fileExistsReadable(paramPath) || !fileExistsReadable(binPath)) {
        LOGE("RIFE model files missing: param='%s' bin='%s'",
             paramPath.c_str(), binPath.c_str());
        return false;
    }

    const bool hasVkGpu = useVulkan_ && (ncnn::get_gpu_count() > 0);
    const int cpuCores = static_cast<int>(std::thread::hardware_concurrency());
    net_.opt.num_threads = clampInt(cpuCores > 0 ? cpuCores : 4, 1, 16);
    net_.opt.use_vulkan_compute = hasVkGpu;
    const bool enableFp16 = useFp16_ && hasVkGpu;
    net_.opt.use_fp16_packed = enableFp16;
    net_.opt.use_fp16_storage = enableFp16;
    net_.opt.use_fp16_arithmetic = enableFp16;
    net_.opt.use_packing_layout = true;
    net_.opt.use_winograd_convolution = true;
    net_.opt.use_sgemm_convolution = true;
    net_.opt.lightmode = true;

    net_.register_custom_layer("rife.Warp", createRifeWarpLayer);

    if (net_.load_param(paramPath.c_str()) != 0) {
        LOGE("RIFE ncnn load_param failed for '%s'", paramPath.c_str());
        net_.clear();
        return false;
    }
    if (net_.load_model(binPath.c_str()) != 0) {
        LOGE("RIFE ncnn load_model failed for '%s'", binPath.c_str());
        net_.clear();
        return false;
    }

    const auto inNames = net_.input_names();
    const auto outNames = net_.output_names();
    input0Name_ = (inNames.size() > 0 && inNames[0]) ? std::string(inNames[0]) : "in0";
    input1Name_ = (inNames.size() > 1 && inNames[1]) ? std::string(inNames[1]) : "in1";
    timestepName_ = (inNames.size() > 2 && inNames[2]) ? std::string(inNames[2]) : "timestep";
    outputName_ = (!outNames.empty() && outNames[0]) ? std::string(outNames[0]) : "out";

    ncnnModelLoaded_ = true;
    LOGI("RIFE ncnn model loaded: id='%s' uhdMode=%d vk=%d fp16=%d inputs=['%s','%s','%s'] out='%s'",
         modelId_.c_str(), uhdMode_, hasVkGpu ? 1 : 0, useFp16_ ? 1 : 0,
         input0Name_.c_str(), input1Name_.c_str(), timestepName_.c_str(), outputName_.c_str());
    return true;
#else
    LOGW("ncnn is not linked (PUTYSCALE_HAS_NCNN=0); RIFE '%s' will use motion-compensated fallback",
         modelId_.c_str());
    return true;
#endif
}

void RifeEngine::release() {
#if PUTYSCALE_HAS_NCNN
    net_.clear();
    input0Name_.clear();
    input1Name_.clear();
    timestepName_.clear();
    outputName_.clear();
#endif
    ncnnModelLoaded_ = false;
    modelId_.clear();
}

int RifeEngine::interpolate(
    const uint8_t* frame0Rgba,
    const uint8_t* frame1Rgba,
    uint8_t* outRgba,
    int width,
    int height,
    float timestep,
    bool motionBlur
) {
    if (!frame0Rgba || !frame1Rgba || !outRgba || width <= 0 || height <= 0) {
        return ENGINE_ERR_INVALID_ARG;
    }

    const float t = clampFloat(timestep, 0.001f, 0.999f);

#if PUTYSCALE_HAS_NCNN
    if (ncnnModelLoaded_) {
        const int rc = interpolateNcnn(frame0Rgba, frame1Rgba, outRgba, width, height, t, motionBlur);
        if (rc == ENGINE_OK) {
            return ENGINE_OK;
        }
        LOGW("RIFE ncnn inference failed (rc=%d), falling back to motion-compensated interpolation", rc);
    }
#endif

    return interpolateMotionCompensated(frame0Rgba, frame1Rgba, outRgba, width, height, t, motionBlur);
}

int RifeEngine::interpolateMotionCompensated(
    const uint8_t* frame0Rgba,
    const uint8_t* frame1Rgba,
    uint8_t* outRgba,
    int width,
    int height,
    float timestep,
    bool motionBlur
) {
    const size_t stride = static_cast<size_t>(width) * 4;

    // Tiny frames: simple smooth linear blend.
    if (width < 16 || height < 16) {
        const float w0 = 1.0f - timestep;
        const float w1 = timestep;
        const size_t totalBytes = static_cast<size_t>(width) * static_cast<size_t>(height) * 4;
        for (size_t i = 0; i < totalBytes; ++i) {
            outRgba[i] = clampToByte(frame0Rgba[i] * w0 + frame1Rgba[i] * w1);
        }
        return ENGINE_OK;
    }

    const bool useHalfGrid = shouldUseUhdScale(width, height);
    const int ds = useHalfGrid ? 2 : 1;
    const int lw = std::max(1, (width + ds - 1) / ds);
    const int lh = std::max(1, (height + ds - 1) / ds);

    std::vector<float> luma0(static_cast<size_t>(lw) * static_cast<size_t>(lh));
    std::vector<float> luma1(static_cast<size_t>(lw) * static_cast<size_t>(lh));

    for (int ly = 0; ly < lh; ++ly) {
        const int sy = std::min(height - 1, ly * ds);
        const uint8_t* r0 = frame0Rgba + static_cast<size_t>(sy) * stride;
        const uint8_t* r1 = frame1Rgba + static_cast<size_t>(sy) * stride;
        const size_t base = static_cast<size_t>(ly) * static_cast<size_t>(lw);
        for (int lx = 0; lx < lw; ++lx) {
            const int sx = std::min(width - 1, lx * ds);
            const size_t px = static_cast<size_t>(sx) * 4;
            luma0[base + static_cast<size_t>(lx)] =
                computeLuma(r0[px], r0[px + 1], r0[px + 2]);
            luma1[base + static_cast<size_t>(lx)] =
                computeLuma(r1[px], r1[px + 1], r1[px + 2]);
        }
    }

    const int blockSize = 8;
    const int maxRadius = useHalfGrid ? 8 : 12;
    const int gridW = std::max(1, (lw + blockSize - 1) / blockSize);
    const int gridH = std::max(1, (lh + blockSize - 1) / blockSize);

    std::vector<MotionVector> mvField(static_cast<size_t>(gridW) * static_cast<size_t>(gridH));
    for (int gy = 0; gy < gridH; ++gy) {
        const int by = gy * blockSize;
        for (int gx = 0; gx < gridW; ++gx) {
            const int bx = gx * blockSize;
            MotionVector mv = estimateBlockMv(luma0, luma1, lw, lh, bx, by, blockSize, maxRadius);
            mv.dx *= static_cast<float>(ds);
            mv.dy *= static_cast<float>(ds);
            mvField[static_cast<size_t>(gy) * static_cast<size_t>(gridW) + static_cast<size_t>(gx)] = mv;
        }
    }

    const float tSamples[3] = {
        clampFloat(timestep - 0.08f, 0.0f, 1.0f),
        timestep,
        clampFloat(timestep + 0.08f, 0.0f, 1.0f)
    };
    const float tWeights[3] = {0.20f, 0.60f, 0.20f};
    const int sampleCount = motionBlur ? 3 : 1;

    const float fullBlockPx = static_cast<float>(blockSize * ds);

    for (int y = 0; y < height; ++y) {
        const float gyf = clampFloat((static_cast<float>(y) + 0.5f) / fullBlockPx - 0.5f,
                                     0.0f, static_cast<float>(gridH - 1));
        const int gy0 = static_cast<int>(std::floor(gyf));
        const int gy1 = std::min(gridH - 1, gy0 + 1);
        const float fy = gyf - static_cast<float>(gy0);

        uint8_t* outRow = outRgba + static_cast<size_t>(y) * stride;

        for (int x = 0; x < width; ++x) {
            const float gxf = clampFloat((static_cast<float>(x) + 0.5f) / fullBlockPx - 0.5f,
                                         0.0f, static_cast<float>(gridW - 1));
            const int gx0 = static_cast<int>(std::floor(gxf));
            const int gx1 = std::min(gridW - 1, gx0 + 1);
            const float fx = gxf - static_cast<float>(gx0);

            const MotionVector& m00 = mvField[static_cast<size_t>(gy0) * static_cast<size_t>(gridW) + static_cast<size_t>(gx0)];
            const MotionVector& m10 = mvField[static_cast<size_t>(gy0) * static_cast<size_t>(gridW) + static_cast<size_t>(gx1)];
            const MotionVector& m01 = mvField[static_cast<size_t>(gy1) * static_cast<size_t>(gridW) + static_cast<size_t>(gx0)];
            const MotionVector& m11 = mvField[static_cast<size_t>(gy1) * static_cast<size_t>(gridW) + static_cast<size_t>(gx1)];

            const float w00 = (1.0f - fx) * (1.0f - fy);
            const float w10 = fx * (1.0f - fy);
            const float w01 = (1.0f - fx) * fy;
            const float w11 = fx * fy;

            const float conf = m00.confidence * w00 + m10.confidence * w10 +
                               m01.confidence * w01 + m11.confidence * w11;
            const float mvX = (m00.dx * w00 + m10.dx * w10 + m01.dx * w01 + m11.dx * w11) * conf;
            const float mvY = (m00.dy * w00 + m10.dy * w10 + m01.dy * w01 + m11.dy * w11) * conf;

            float accR = 0.0f, accG = 0.0f, accB = 0.0f, accA = 0.0f;

            for (int s = 0; s < sampleCount; ++s) {
                const float ts = motionBlur ? tSamples[s] : timestep;
                const float tw = motionBlur ? tWeights[s] : 1.0f;

                float r0, g0, b0, a0;
                float r1, g1, b1, a1;
                sampleRgbaBilinear(
                    frame0Rgba, width, height,
                    static_cast<float>(x) - ts * mvX,
                    static_cast<float>(y) - ts * mvY,
                    r0, g0, b0, a0
                );
                sampleRgbaBilinear(
                    frame1Rgba, width, height,
                    static_cast<float>(x) + (1.0f - ts) * mvX,
                    static_cast<float>(y) + (1.0f - ts) * mvY,
                    r1, g1, b1, a1
                );

                const float blendR = r0 * (1.0f - ts) + r1 * ts;
                const float blendG = g0 * (1.0f - ts) + g1 * ts;
                const float blendB = b0 * (1.0f - ts) + b1 * ts;
                const float blendA = a0 * (1.0f - ts) + a1 * ts;

                accR += blendR * tw;
                accG += blendG * tw;
                accB += blendB * tw;
                accA += blendA * tw;
            }

            uint8_t* dst = outRow + static_cast<size_t>(x) * 4;
            dst[0] = clampToByte(accR);
            dst[1] = clampToByte(accG);
            dst[2] = clampToByte(accB);
            dst[3] = clampToByte(accA);
        }
    }

    return ENGINE_OK;
}

#if PUTYSCALE_HAS_NCNN
int RifeEngine::runRifeOnce(
    const uint8_t* frame0Rgba,
    const uint8_t* frame1Rgba,
    float* outRgb,
    int width,
    int height,
    float timestep,
    bool useUhd
) {
    const int align = useUhd ? 64 : 32;
    const int padW = ((width + align - 1) / align) * align;
    const int padH = ((height + align - 1) / align) * align;

    // In UHD mode, run optical flow inference on 0.5x scale input tensors.
    const int netW = useUhd ? (padW / 2) : padW;
    const int netH = useUhd ? (padH / 2) : padH;

    ncnn::Mat in0(padW, padH, 3);
    ncnn::Mat in1(padW, padH, 3);
    if (in0.empty() || in1.empty()) {
        return ENGINE_ERR_OUT_OF_MEMORY;
    }

    const size_t stride = static_cast<size_t>(width) * 4;
    float* r0 = in0.channel(0);
    float* g0 = in0.channel(1);
    float* b0 = in0.channel(2);
    float* r1 = in1.channel(0);
    float* g1 = in1.channel(1);
    float* b1 = in1.channel(2);

    for (int y = 0; y < padH; ++y) {
        const int sy = std::min(height - 1, y);
        const uint8_t* row0 = frame0Rgba + static_cast<size_t>(sy) * stride;
        const uint8_t* row1 = frame1Rgba + static_cast<size_t>(sy) * stride;
        const int off = y * padW;
        for (int x = 0; x < padW; ++x) {
            const int sx = std::min(width - 1, x);
            const size_t px = static_cast<size_t>(sx) * 4;
            r0[off + x] = static_cast<float>(row0[px]) * (1.0f / 255.0f);
            g0[off + x] = static_cast<float>(row0[px + 1]) * (1.0f / 255.0f);
            b0[off + x] = static_cast<float>(row0[px + 2]) * (1.0f / 255.0f);

            r1[off + x] = static_cast<float>(row1[px]) * (1.0f / 255.0f);
            g1[off + x] = static_cast<float>(row1[px + 1]) * (1.0f / 255.0f);
            b1[off + x] = static_cast<float>(row1[px + 2]) * (1.0f / 255.0f);
        }
    }

    ncnn::Mat feed0 = in0;
    ncnn::Mat feed1 = in1;
    if (useUhd) {
        ncnn::resize_bilinear(in0, feed0, netW, netH);
        ncnn::resize_bilinear(in1, feed1, netW, netH);
    }

    ncnn::Mat tGrid(netW, netH, 1);
    tGrid.fill(timestep);

    ncnn::Extractor ex = net_.create_extractor();
    if (ex.input(input0Name_.c_str(), feed0) != 0) {
        return ENGINE_ERR_INFERENCE_FAILED;
    }
    if (ex.input(input1Name_.c_str(), feed1) != 0) {
        return ENGINE_ERR_INFERENCE_FAILED;
    }
    // RIFE v4.15 / v4.25 / v4.26-heavy expect spatial 1xHxW timestep tensor on in2.
    if (!timestepName_.empty() && ex.input(timestepName_.c_str(), tGrid) != 0) {
        ncnn::Mat tScalar(1, 1, 1);
        tScalar[0] = timestep;
        ex.input(timestepName_.c_str(), tScalar);
    }

    ncnn::Mat outMat;
    if (ex.extract(outputName_.c_str(), outMat) != 0 || outMat.c < 3) {
        return ENGINE_ERR_INFERENCE_FAILED;
    }

    ncnn::Mat finalOut = outMat;
    if (outMat.w != padW || outMat.h != padH) {
        ncnn::resize_bilinear(outMat, finalOut, padW, padH);
    }

    const float* oR = finalOut.channel(0);
    const float* oG = finalOut.channel(1);
    const float* oB = finalOut.channel(2);

    for (int y = 0; y < height; ++y) {
        const int srcRow = y * finalOut.w;
        const size_t dstRow = static_cast<size_t>(y) * static_cast<size_t>(width) * 3;
        for (int x = 0; x < width; ++x) {
            outRgb[dstRow + static_cast<size_t>(x) * 3] = clampFloat(oR[srcRow + x], 0.0f, 1.0f);
            outRgb[dstRow + static_cast<size_t>(x) * 3 + 1] = clampFloat(oG[srcRow + x], 0.0f, 1.0f);
            outRgb[dstRow + static_cast<size_t>(x) * 3 + 2] = clampFloat(oB[srcRow + x], 0.0f, 1.0f);
        }
    }

    return ENGINE_OK;
}

int RifeEngine::interpolateNcnn(
    const uint8_t* frame0Rgba,
    const uint8_t* frame1Rgba,
    uint8_t* outRgba,
    int width,
    int height,
    float timestep,
    bool motionBlur
) {
    const bool useUhd = shouldUseUhdScale(width, height);
    const size_t pixels = static_cast<size_t>(width) * static_cast<size_t>(height);

    std::vector<float> centerRgb(pixels * 3);
    int rc = runRifeOnce(frame0Rgba, frame1Rgba, centerRgb.data(), width, height, timestep, useUhd);
    if (rc != ENGINE_OK) {
        return rc;
    }

    if (motionBlur) {
        const float tPrev = clampFloat(timestep - 0.10f, 0.01f, 0.99f);
        const float tNext = clampFloat(timestep + 0.10f, 0.01f, 0.99f);
        std::vector<float> prevRgb(pixels * 3);
        std::vector<float> nextRgb(pixels * 3);
        if (runRifeOnce(frame0Rgba, frame1Rgba, prevRgb.data(), width, height, tPrev, useUhd) == ENGINE_OK &&
            runRifeOnce(frame0Rgba, frame1Rgba, nextRgb.data(), width, height, tNext, useUhd) == ENGINE_OK) {
            for (size_t i = 0; i < pixels * 3; ++i) {
                centerRgb[i] = 0.20f * prevRgb[i] + 0.60f * centerRgb[i] + 0.20f * nextRgb[i];
            }
        }
    }

    const float w0 = 1.0f - timestep;
    const float w1 = timestep;
    for (size_t i = 0; i < pixels; ++i) {
        outRgba[i * 4] = clampToByte(centerRgb[i * 3] * 255.0f);
        outRgba[i * 4 + 1] = clampToByte(centerRgb[i * 3 + 1] * 255.0f);
        outRgba[i * 4 + 2] = clampToByte(centerRgb[i * 3 + 2] * 255.0f);
        outRgba[i * 4 + 3] = clampToByte(frame0Rgba[i * 4 + 3] * w0 + frame1Rgba[i * 4 + 3] * w1);
    }

    return ENGINE_OK;
}
#endif

}  // namespace putyscale
