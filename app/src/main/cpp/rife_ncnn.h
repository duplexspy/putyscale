#pragma once

#include <cstdint>
#include <string>

#if PUTYSCALE_HAS_NCNN
#include <net.h>
#endif

namespace putyscale {

class RifeEngine {
public:
    RifeEngine() = default;
    ~RifeEngine();

    RifeEngine(const RifeEngine&) = delete;
    RifeEngine& operator=(const RifeEngine&) = delete;

    void configure(bool useVulkan, bool useFp16);

    bool loadModel(
        const std::string& modelId,
        const std::string& paramPath,
        const std::string& binPath,
        int uhdMode,
        bool useFp16
    );

    void release();

    int interpolate(
        const uint8_t* frame0Rgba,
        const uint8_t* frame1Rgba,
        uint8_t* outRgba,
        int width,
        int height,
        float timestep,
        bool motionBlur
    );

    bool isNcnnLoaded() const { return ncnnModelLoaded_; }

    // 0=Auto (>=1440p uses 0.5x flow scale), 1=Force On, 2=Force Off
    bool shouldUseUhdScale(int width, int height) const;

private:
    int interpolateMotionCompensated(
        const uint8_t* frame0Rgba,
        const uint8_t* frame1Rgba,
        uint8_t* outRgba,
        int width,
        int height,
        float timestep,
        bool motionBlur
    );

#if PUTYSCALE_HAS_NCNN
    int interpolateNcnn(
        const uint8_t* frame0Rgba,
        const uint8_t* frame1Rgba,
        uint8_t* outRgba,
        int width,
        int height,
        float timestep,
        bool motionBlur
    );

    int runRifeOnce(
        const uint8_t* frame0Rgba,
        const uint8_t* frame1Rgba,
        float* outRgb,
        int width,
        int height,
        float timestep,
        bool useUhd
    );

    ncnn::Net net_;
    std::string input0Name_;
    std::string input1Name_;
    std::string timestepName_;
    std::string outputName_;
#endif

    bool useVulkan_ = true;
    bool useFp16_ = true;
    int uhdMode_ = 0;

    bool ncnnModelLoaded_ = false;
    std::string modelId_;
};

}  // namespace putyscale
