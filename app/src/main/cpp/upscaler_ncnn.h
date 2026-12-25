#pragma once

#include <cstdint>
#include <string>

#if PUTYSCALE_HAS_NCNN
#include <net.h>
#endif

namespace putyscale {

class UpscalerEngine {
public:
    UpscalerEngine() = default;
    ~UpscalerEngine();

    UpscalerEngine(const UpscalerEngine&) = delete;
    UpscalerEngine& operator=(const UpscalerEngine&) = delete;

    void configure(bool useVulkan, bool useFp16, int vramBudgetMb);

    bool loadModel(
        const std::string& modelId,
        const std::string& paramPath,
        const std::string& binPath,
        int scale,
        int denoiseLevel,
        int tileSize,
        bool useFp16
    );

    void release();

    int upscale(
        const uint8_t* inRgba,
        uint8_t* outRgba,
        int width,
        int height,
        int scale,
        int denoiseLevel,
        bool useFastShader
    );

    bool isNcnnLoaded() const { return ncnnModelLoaded_; }

    static int chooseAutoTileSize(int vramBudgetMb);

private:
    int upscaleFastAnime4kFsr(
        const uint8_t* inRgba,
        uint8_t* outRgba,
        int width,
        int height,
        int scale,
        int denoiseLevel
    );

#if PUTYSCALE_HAS_NCNN
    int upscaleNcnnTiled(
        const uint8_t* inRgba,
        uint8_t* outRgba,
        int width,
        int height,
        int scale,
        int denoiseLevel
    );

    ncnn::Net net_;
    std::string inputName_;
    std::string outputName_;
#endif

    bool useVulkan_ = true;
    bool useFp16_ = true;
    int vramBudgetMb_ = 0;

    bool ncnnModelLoaded_ = false;
    std::string modelId_;
    int modelScale_ = 2;
    int denoiseLevel_ = 0;
    int tileSize_ = 192;
};

}  // namespace putyscale
