#pragma once

#include <cstdint>

namespace putyscale {

struct FrameAnalysisResult {
    float ssim = 0.5f;
    float histogramDiff = 0.05f;
};

/**
 * Downsamples two RGBA_8888 frames onto a luminance/RGB grid (max 160x90) and computes:
 *  - ssim: structural similarity in [0, 1] for anime duplicate-frame (2s/3s) detection
 *  - histogramDiff: normalized 3-channel 64-bin L1 histogram difference in [0, 1]
 */
bool analyzeFramePair(
    const uint8_t* prevRgba,
    const uint8_t* currRgba,
    int width,
    int height,
    FrameAnalysisResult& out
);

}  // namespace putyscale
