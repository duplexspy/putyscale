#pragma once

#include <cstdint>

namespace putyscale {

/**
 * High-speed multi-threaded C++ YUV <-> RGBA color conversion routines.
 * Eliminates millions of per-pixel bounds-checked JVM ByteBuffer calls per frame.
 */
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
);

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
);

/**
 * Converts tightly packed RGBA_8888 to strided YUV420 buffer matching MediaCodec's
 * negotiated KEY_STRIDE and KEY_SLICE_HEIGHT (pads unused stride bytes cleanly).
 *
 * formatMode: 0 = NV12 (UV interleaved), 1 = NV21 (VU interleaved), 2 = I420 (planar U then V).
 */
bool rgbaToYuvStrided(
    const uint8_t* rgba,
    int width,
    int height,
    uint8_t* destYuv,
    int stride,
    int sliceHeight,
    int formatMode
);

bool rgbaToYuvBuffer(
    const uint8_t* rgba,
    int width,
    int height,
    uint8_t* destYuv,
    int formatMode
);

}  // namespace putyscale
