#include "frame_analyzer.h"
#include "engine_common.h"

#include <algorithm>
#include <array>
#include <cmath>
#include <vector>

namespace putyscale {

bool analyzeFramePair(
    const uint8_t* prevRgba,
    const uint8_t* currRgba,
    int width,
    int height,
    FrameAnalysisResult& out
) {
    if (!prevRgba || !currRgba || width <= 0 || height <= 0) {
        return false;
    }

    constexpr int kMaxGridW = 160;
    constexpr int kMaxGridH = 90;
    constexpr int kBins = 64;

    const int stepX = std::max(1, (width + kMaxGridW - 1) / kMaxGridW);
    const int stepY = std::max(1, (height + kMaxGridH - 1) / kMaxGridH);

    const int gridW = (width + stepX - 1) / stepX;
    const int gridH = (height + stepY - 1) / stepY;
    const int totalSamples = gridW * gridH;

    if (totalSamples <= 0) {
        return false;
    }

    std::vector<float> luma0(static_cast<size_t>(totalSamples));
    std::vector<float> luma1(static_cast<size_t>(totalSamples));

    std::array<std::array<int, kBins>, 3> hist0{};
    std::array<std::array<int, kBins>, 3> hist1{};

    const size_t stride = static_cast<size_t>(width) * 4;

    for (int gy = 0; gy < gridH; ++gy) {
        const int y = std::min(height - 1, gy * stepY);
        const uint8_t* row0 = prevRgba + static_cast<size_t>(y) * stride;
        const uint8_t* row1 = currRgba + static_cast<size_t>(y) * stride;
        const size_t rowBase = static_cast<size_t>(gy) * static_cast<size_t>(gridW);

        for (int gx = 0; gx < gridW; ++gx) {
            const int x = std::min(width - 1, gx * stepX);
            const size_t px = static_cast<size_t>(x) * 4;

            const uint8_t r0 = row0[px];
            const uint8_t g0 = row0[px + 1];
            const uint8_t b0 = row0[px + 2];

            const uint8_t r1 = row1[px];
            const uint8_t g1 = row1[px + 1];
            const uint8_t b1 = row1[px + 2];

            luma0[rowBase + static_cast<size_t>(gx)] =
                computeLuma(static_cast<float>(r0), static_cast<float>(g0), static_cast<float>(b0));
            luma1[rowBase + static_cast<size_t>(gx)] =
                computeLuma(static_cast<float>(r1), static_cast<float>(g1), static_cast<float>(b1));

            ++hist0[0][r0 >> 2];
            ++hist0[1][g0 >> 2];
            ++hist0[2][b0 >> 2];

            ++hist1[0][r1 >> 2];
            ++hist1[1][g1 >> 2];
            ++hist1[2][b1 >> 2];
        }
    }

    // Normalized 3-channel 64-bin L1 histogram difference in [0, 1].
    double l1Sum = 0.0;
    for (int c = 0; c < 3; ++c) {
        for (int b = 0; b < kBins; ++b) {
            l1Sum += std::abs(hist0[c][b] - hist1[c][b]);
        }
    }
    const double histNorm = l1Sum / (2.0 * 3.0 * static_cast<double>(totalSamples));

    // Structural Similarity (SSIM) on luminance blocks (8x8 for normal frames, global if smaller).
    constexpr double kC1 = (0.01 * 255.0) * (0.01 * 255.0);  // 6.5025
    constexpr double kC2 = (0.03 * 255.0) * (0.03 * 255.0);  // 58.5225

    const int blockSize = (gridW >= 8 && gridH >= 8) ? 8 : std::max(1, std::min(gridW, gridH));
    double ssimAccum = 0.0;
    int blockCount = 0;

    for (int by = 0; by + blockSize <= gridH; by += blockSize) {
        for (int bx = 0; bx + blockSize <= gridW; bx += blockSize) {
            double sumX = 0.0;
            double sumY = 0.0;
            double sumXX = 0.0;
            double sumYY = 0.0;
            double sumXY = 0.0;

            for (int dy = 0; dy < blockSize; ++dy) {
                const size_t base = static_cast<size_t>(by + dy) * static_cast<size_t>(gridW) +
                                    static_cast<size_t>(bx);
                for (int dx = 0; dx < blockSize; ++dx) {
                    const double x = static_cast<double>(luma0[base + static_cast<size_t>(dx)]);
                    const double y = static_cast<double>(luma1[base + static_cast<size_t>(dx)]);
                    sumX += x;
                    sumY += y;
                    sumXX += x * x;
                    sumYY += y * y;
                    sumXY += x * y;
                }
            }

            const double n = static_cast<double>(blockSize * blockSize);
            const double muX = sumX / n;
            const double muY = sumY / n;
            const double varX = std::max(0.0, (sumXX / n) - (muX * muX));
            const double varY = std::max(0.0, (sumYY / n) - (muY * muY));
            const double covXY = (sumXY / n) - (muX * muY);

            const double num = (2.0 * muX * muY + kC1) * (2.0 * covXY + kC2);
            const double den = (muX * muX + muY * muY + kC1) * (varX + varY + kC2);
            ssimAccum += (den > 0.0) ? (num / den) : 1.0;
            ++blockCount;
        }
    }

    const double meanSsim = (blockCount > 0) ? (ssimAccum / static_cast<double>(blockCount)) : 1.0;

    out.ssim = clampFloat(static_cast<float>(meanSsim), 0.0f, 1.0f);
    out.histogramDiff = clampFloat(static_cast<float>(histNorm), 0.0f, 1.0f);
    return true;
}

}  // namespace putyscale
