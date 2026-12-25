#include "color_convert.h"
#include "engine_common.h"

#include <algorithm>
#include <cstring>

namespace putyscale {

bool yuvPlanesToRgba(
    const uint8_t* yPlane,
    int yRowStride,
    int yPixelStride,
    const uint8_t* uPlane,
    int uRowStride,
    int uPixelStride,
    const uint8_t* vPlane,
    int vRowStride,
    int vPixelStride,
    int cropLeft,
    int cropTop,
    int cropW,
    int cropH,
    uint8_t* destRgba,
    int targetW,
    int targetH
) {
    if (!yPlane || !uPlane || !vPlane || !destRgba ||
        targetW <= 0 || targetH <= 0 || cropW <= 0 || cropH <= 0 ||
        yRowStride <= 0 || uRowStride <= 0 || vRowStride <= 0 ||
        yPixelStride <= 0 || uPixelStride <= 0 || vPixelStride <= 0) {
        return false;
    }

    const int limitW = std::min(targetW, cropW);
    const int limitH = std::min(targetH, cropH);
    const int maxUvCol = std::max(0, (cropW - 1) >> 1);
    const bool fastTight = (cropLeft == 0 && cropTop == 0 && yPixelStride == 1 &&
                            uPixelStride == 2 && vPixelStride == 2 &&
                            limitW == targetW && (targetW & 1) == 0);

    parallelForRows(targetH, [&](int yStart, int yEnd) {
        for (int row = yStart; row < yEnd; ++row) {
            const int srcY = cropTop + std::min(row, limitH - 1);
            const uint8_t* yRow = yPlane + static_cast<size_t>(srcY) * static_cast<size_t>(yRowStride);
            const int uvRow = srcY >> 1;
            const uint8_t* uRow = uPlane + static_cast<size_t>(uvRow) * static_cast<size_t>(uRowStride);
            const uint8_t* vRow = vPlane + static_cast<size_t>(uvRow) * static_cast<size_t>(vRowStride);
            uint8_t* outRow = destRgba + static_cast<size_t>(row) * static_cast<size_t>(targetW) * 4;

            if (fastTight) {
                for (int col = 0; col < targetW; ++col) {
                    const int yVal = std::max(0, static_cast<int>(yRow[col]) - 16);
                    const int uvOff = (col >> 1) * 2;
                    const int uVal = static_cast<int>(uRow[uvOff]) - 128;
                    const int vVal = static_cast<int>(vRow[uvOff]) - 128;
                    const int c = 298 * yVal;
                    const int r = (c + 409 * vVal + 128) >> 8;
                    const int g = (c - 100 * uVal - 208 * vVal + 128) >> 8;
                    const int b = (c + 516 * uVal + 128) >> 8;
                    uint8_t* px = outRow + col * 4;
                    px[0] = static_cast<uint8_t>(clampInt(r, 0, 255));
                    px[1] = static_cast<uint8_t>(clampInt(g, 0, 255));
                    px[2] = static_cast<uint8_t>(clampInt(b, 0, 255));
                    px[3] = 255;
                }
            } else {
                for (int col = 0; col < targetW; ++col) {
                    const int srcX = cropLeft + std::min(col, limitW - 1);
                    const int uvCol = std::min(maxUvCol, srcX >> 1);
                    const int yVal = std::max(0, static_cast<int>(yRow[srcX * yPixelStride]) - 16);
                    const int uVal = static_cast<int>(uRow[uvCol * uPixelStride]) - 128;
                    const int vVal = static_cast<int>(vRow[uvCol * vPixelStride]) - 128;
                    const int c = 298 * yVal;
                    const int r = (c + 409 * vVal + 128) >> 8;
                    const int g = (c - 100 * uVal - 208 * vVal + 128) >> 8;
                    const int b = (c + 516 * uVal + 128) >> 8;
                    uint8_t* px = outRow + col * 4;
                    px[0] = static_cast<uint8_t>(clampInt(r, 0, 255));
                    px[1] = static_cast<uint8_t>(clampInt(g, 0, 255));
                    px[2] = static_cast<uint8_t>(clampInt(b, 0, 255));
                    px[3] = 255;
                }
            }
        }
    });
    return true;
}

bool rgbaToYuvPlanes(
    const uint8_t* rgba,
    int width,
    int height,
    uint8_t* yPlane,
    int yRowStride,
    int yPixelStride,
    uint8_t* uPlane,
    int uRowStride,
    int uPixelStride,
    uint8_t* vPlane,
    int vRowStride,
    int vPixelStride
) {
    if (!rgba || !yPlane || !uPlane || !vPlane || width <= 0 || height <= 0 ||
        yRowStride <= 0 || uRowStride <= 0 || vRowStride <= 0 ||
        yPixelStride <= 0 || uPixelStride <= 0 || vPixelStride <= 0) {
        return false;
    }

    const size_t rgbaStride = static_cast<size_t>(width) * 4;
    const int chromaRows = (height + 1) >> 1;

    parallelForRows(chromaRows, [&](int crStart, int crEnd) {
        for (int cr = crStart; cr < crEnd; ++cr) {
            const int row0Idx = cr << 1;
            const int row1Idx = std::min(height - 1, row0Idx + 1);
            const uint8_t* r0 = rgba + static_cast<size_t>(row0Idx) * rgbaStride;
            const uint8_t* r1 = rgba + static_cast<size_t>(row1Idx) * rgbaStride;
            uint8_t* y0 = yPlane + static_cast<size_t>(row0Idx) * static_cast<size_t>(yRowStride);
            uint8_t* y1 = yPlane + static_cast<size_t>(row1Idx) * static_cast<size_t>(yRowStride);
            uint8_t* uRow = uPlane + static_cast<size_t>(cr) * static_cast<size_t>(uRowStride);
            uint8_t* vRow = vPlane + static_cast<size_t>(cr) * static_cast<size_t>(vRowStride);

            for (int col = 0; col < width; col += 2) {
                const int col1 = std::min(width - 1, col + 1);
                const uint8_t* p00 = r0 + col * 4;
                const uint8_t* p01 = r0 + col1 * 4;
                const uint8_t* p10 = r1 + col * 4;
                const uint8_t* p11 = r1 + col1 * 4;

                // Y for 2x2 block (BT.601 limited range)
                y0[col * yPixelStride] = static_cast<uint8_t>(clampInt(((66 * p00[0] + 129 * p00[1] + 25 * p00[2] + 128) >> 8) + 16, 16, 235));
                if (col + 1 < width) {
                    y0[col1 * yPixelStride] = static_cast<uint8_t>(clampInt(((66 * p01[0] + 129 * p01[1] + 25 * p01[2] + 128) >> 8) + 16, 16, 235));
                }
                if (row0Idx + 1 < height) {
                    y1[col * yPixelStride] = static_cast<uint8_t>(clampInt(((66 * p10[0] + 129 * p10[1] + 25 * p10[2] + 128) >> 8) + 16, 16, 235));
                    if (col + 1 < width) {
                        y1[col1 * yPixelStride] = static_cast<uint8_t>(clampInt(((66 * p11[0] + 129 * p11[1] + 25 * p11[2] + 128) >> 8) + 16, 16, 235));
                    }
                }

                // 2x2 box-filter average for crisp chroma
                const int rAvg = (p00[0] + p01[0] + p10[0] + p11[0] + 2) >> 2;
                const int gAvg = (p00[1] + p01[1] + p10[1] + p11[1] + 2) >> 2;
                const int bAvg = (p00[2] + p01[2] + p10[2] + p11[2] + 2) >> 2;
                const int uvCol = col >> 1;
                uRow[uvCol * uPixelStride] = static_cast<uint8_t>(clampInt(((-38 * rAvg - 74 * gAvg + 112 * bAvg + 128) >> 8) + 128, 16, 240));
                vRow[uvCol * vPixelStride] = static_cast<uint8_t>(clampInt(((112 * rAvg - 94 * gAvg - 18 * bAvg + 128) >> 8) + 128, 16, 240));
            }
        }
    });
    return true;
}

bool rgbaToYuvStrided(
    const uint8_t* rgba,
    int width,
    int height,
    uint8_t* destYuv,
    int stride,
    int sliceHeight,
    int formatMode
) {
    if (!rgba || !destYuv || width <= 0 || height <= 0) {
        return false;
    }
    const int effStride = std::max(stride, width);
    const int effSliceH = std::max(sliceHeight, height);
    const size_t yPlaneBytes = static_cast<size_t>(effStride) * static_cast<size_t>(effSliceH);

    // Pad unused Y stride/slice rows with black (16) and chroma padding with neutral (128)
    // so hardware encoders never sample stale garbage memory beyond width/height.
    if (effStride > width || effSliceH > height) {
        std::memset(destYuv, 16, yPlaneBytes);
        const size_t uvTotalBytes = static_cast<size_t>((effStride + 1) >> 1) *
                                    static_cast<size_t>((effSliceH + 1) >> 1) * 2;
        std::memset(destYuv + yPlaneBytes, 128, uvTotalBytes);
    }

    uint8_t* yPlane = destYuv;
    if (formatMode == 0) {
        // NV12: interleaved U, V
        return rgbaToYuvPlanes(
            rgba, width, height,
            yPlane, effStride, 1,
            destYuv + yPlaneBytes, effStride, 2,
            destYuv + yPlaneBytes + 1, effStride, 2
        );
    } else if (formatMode == 1) {
        // NV21: interleaved V, U
        return rgbaToYuvPlanes(
            rgba, width, height,
            yPlane, effStride, 1,
            destYuv + yPlaneBytes + 1, effStride, 2,
            destYuv + yPlaneBytes, effStride, 2
        );
    } else {
        // I420: planar U then V
        const int uvStride = (effStride + 1) >> 1;
        const int uvSliceH = (effSliceH + 1) >> 1;
        const size_t uPlaneBytes = static_cast<size_t>(uvStride) * static_cast<size_t>(uvSliceH);
        return rgbaToYuvPlanes(
            rgba, width, height,
            yPlane, effStride, 1,
            destYuv + yPlaneBytes, uvStride, 1,
            destYuv + yPlaneBytes + uPlaneBytes, uvStride, 1
        );
    }
}

bool rgbaToYuvBuffer(
    const uint8_t* rgba,
    int width,
    int height,
    uint8_t* destYuv,
    int formatMode
) {
    return rgbaToYuvStrided(rgba, width, height, destYuv, width, height, formatMode);
}

}  // namespace putyscale
