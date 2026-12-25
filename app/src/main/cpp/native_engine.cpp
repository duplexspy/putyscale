#include <jni.h>

#include <cstddef>
#include <cstdint>
#include <limits>
#include <mutex>
#include <shared_mutex>
#include <string>

#include "color_convert.h"
#include "engine_common.h"
#include "frame_analyzer.h"
#include "rife_ncnn.h"
#include "upscaler_ncnn.h"

namespace {

using namespace putyscale;

std::shared_mutex g_engineMutex;
bool g_gpuProbed = false;
bool g_initialized = false;
bool g_useVulkan = true;
bool g_useFp16 = true;
VulkanDeviceSummary g_gpuInfo;
UpscalerEngine g_upscaler;
RifeEngine g_rife;

std::string jstringToUtf8(JNIEnv* env, jstring jstr) {
    if (!env || !jstr) {
        return {};
    }
    const char* chars = env->GetStringUTFChars(jstr, nullptr);
    if (!chars) {
        return {};
    }
    std::string out(chars);
    env->ReleaseStringUTFChars(jstr, chars);
    return out;
}

uint8_t* getValidatedDirectBuffer(
    JNIEnv* env,
    jobject buffer,
    size_t requiredBytes
) {
    if (!env || !buffer || requiredBytes == 0) {
        return nullptr;
    }
    const jlong capacity = env->GetDirectBufferCapacity(buffer);
    if (capacity < 0 || static_cast<size_t>(capacity) < requiredBytes) {
        LOGE("Direct buffer capacity too small: capacity=%lld required=%zu",
             static_cast<long long>(capacity), requiredBytes);
        return nullptr;
    }
    void* ptr = env->GetDirectBufferAddress(buffer);
    if (!ptr) {
        LOGE("Buffer is not a valid direct ByteBuffer");
        return nullptr;
    }
    return static_cast<uint8_t*>(ptr);
}

void ensureGpuProbedLocked() {
    if (!g_gpuProbed) {
        g_gpuInfo = probeVulkanDevice();
        g_gpuProbed = true;
    }
}

bool computeScaledDimensions(int width, int height, int scale, int& outW, int& outH) {
    if (width <= 0 || height <= 0 || (scale != 2 && scale != 4)) {
        return false;
    }
    if (width > std::numeric_limits<int>::max() / scale ||
        height > std::numeric_limits<int>::max() / scale) {
        return false;
    }
    outW = width * scale;
    outH = height * scale;
    return true;
}

jfloatArray makeAnalysisArray(JNIEnv* env, float ssim, float histDiff) {
    jfloatArray arr = env->NewFloatArray(2);
    if (!arr) {
        return nullptr;
    }
    jfloat values[2] = {ssim, histDiff};
    env->SetFloatArrayRegion(arr, 0, 2, values);
    return arr;
}

}  // namespace

extern "C" {

JNIEXPORT jstring JNICALL
Java_com_putyscale_app_native_NativeEngine_nativeGetGpuInfoString(
    JNIEnv* env,
    jobject /* thiz */
) {
    std::unique_lock<std::shared_mutex> lock(g_engineMutex);
    ensureGpuProbedLocked();

    const std::string formatted =
        std::string(g_gpuInfo.vulkanSupported ? "1" : "0") + "|" +
        sanitizeProtocolField(g_gpuInfo.deviceName) + "|" +
        sanitizeProtocolField(g_gpuInfo.driverVersion) + "|" +
        (g_gpuInfo.fp16Supported ? "1" : "0") + "|" +
        std::to_string(g_gpuInfo.vramBudgetMb) + "|" +
        (g_gpuInfo.ncnnLinked ? "1" : "0");

    return env->NewStringUTF(formatted.c_str());
}

JNIEXPORT jint JNICALL
Java_com_putyscale_app_native_NativeEngine_nativeInitEngine(
    JNIEnv* /* env */,
    jobject /* thiz */,
    jboolean useVulkan,
    jboolean useFp16
) {
    std::unique_lock<std::shared_mutex> lock(g_engineMutex);
    ensureGpuProbedLocked();

    g_useVulkan = (useVulkan == JNI_TRUE) && g_gpuInfo.vulkanSupported;
    g_useFp16 = (useFp16 == JNI_TRUE) && g_gpuInfo.fp16Supported;

    g_upscaler.configure(g_useVulkan, g_useFp16, g_gpuInfo.vramBudgetMb);
    g_rife.configure(g_useVulkan, g_useFp16);
    g_initialized = true;

    LOGI("PutyScale native engine initialized (vk=%d, fp16=%d, vram=%dMB, ncnn=%d)",
         g_useVulkan ? 1 : 0,
         g_useFp16 ? 1 : 0,
         g_gpuInfo.vramBudgetMb,
         g_gpuInfo.ncnnLinked ? 1 : 0);
    return ENGINE_OK;
}

JNIEXPORT void JNICALL
Java_com_putyscale_app_native_NativeEngine_nativeReleaseEngine(
    JNIEnv* /* env */,
    jobject /* thiz */
) {
    std::unique_lock<std::shared_mutex> lock(g_engineMutex);
    g_upscaler.release();
    g_rife.release();
    g_initialized = false;
    LOGI("PutyScale native engine released");
}

JNIEXPORT jboolean JNICALL
Java_com_putyscale_app_native_NativeEngine_nativeLoadUpscaler(
    JNIEnv* env,
    jobject /* thiz */,
    jstring modelId,
    jstring paramPath,
    jstring binPath,
    jint scale,
    jint denoiseLevel,
    jint tileSize,
    jboolean useFp16
) {
    std::unique_lock<std::shared_mutex> lock(g_engineMutex);
    ensureGpuProbedLocked();
    if (!g_initialized) {
        g_upscaler.configure(g_gpuInfo.vulkanSupported, g_gpuInfo.fp16Supported,
                             g_gpuInfo.vramBudgetMb);
        g_initialized = true;
    }

    const std::string id = jstringToUtf8(env, modelId);
    const std::string param = jstringToUtf8(env, paramPath);
    const std::string bin = jstringToUtf8(env, binPath);
    const bool effFp16 = (useFp16 == JNI_TRUE) && g_gpuInfo.fp16Supported;

    const bool ok = g_upscaler.loadModel(
        id,
        param,
        bin,
        static_cast<int>(scale),
        static_cast<int>(denoiseLevel),
        static_cast<int>(tileSize),
        effFp16
    );
    return ok ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_putyscale_app_native_NativeEngine_nativeLoadRife(
    JNIEnv* env,
    jobject /* thiz */,
    jstring modelId,
    jstring paramPath,
    jstring binPath,
    jint uhdMode,
    jboolean useFp16
) {
    std::unique_lock<std::shared_mutex> lock(g_engineMutex);
    ensureGpuProbedLocked();
    if (!g_initialized) {
        g_rife.configure(g_gpuInfo.vulkanSupported, g_gpuInfo.fp16Supported);
        g_initialized = true;
    }

    const std::string id = jstringToUtf8(env, modelId);
    const std::string param = jstringToUtf8(env, paramPath);
    const std::string bin = jstringToUtf8(env, binPath);
    const bool effFp16 = (useFp16 == JNI_TRUE) && g_gpuInfo.fp16Supported;

    const bool ok = g_rife.loadModel(
        id,
        param,
        bin,
        static_cast<int>(uhdMode),
        effFp16
    );
    return ok ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jfloatArray JNICALL
Java_com_putyscale_app_native_NativeEngine_nativeAnalyzeFramePair(
    JNIEnv* env,
    jobject /* thiz */,
    jobject prevRgba,
    jobject currRgba,
    jint width,
    jint height
) {
    size_t requiredBytes = 0;
    if (!computeRgbaBufferBytes(static_cast<int>(width), static_cast<int>(height), requiredBytes)) {
        return makeAnalysisArray(env, 0.5f, 0.05f);
    }

    const uint8_t* prevPtr = getValidatedDirectBuffer(env, prevRgba, requiredBytes);
    const uint8_t* currPtr = getValidatedDirectBuffer(env, currRgba, requiredBytes);
    if (!prevPtr || !currPtr) {
        return makeAnalysisArray(env, 0.5f, 0.05f);
    }

    FrameAnalysisResult res{};
    if (!analyzeFramePair(prevPtr, currPtr, static_cast<int>(width), static_cast<int>(height), res)) {
        return makeAnalysisArray(env, 0.5f, 0.05f);
    }
    return makeAnalysisArray(env, res.ssim, res.histogramDiff);
}

JNIEXPORT jint JNICALL
Java_com_putyscale_app_native_NativeEngine_nativeUpscaleFrame(
    JNIEnv* env,
    jobject /* thiz */,
    jobject inRgba,
    jobject outRgba,
    jint width,
    jint height,
    jint scale,
    jint denoiseLevel,
    jboolean useFastShader
) {
    const int w = static_cast<int>(width);
    const int h = static_cast<int>(height);
    const int s = static_cast<int>(scale);
    int outW = 0;
    int outH = 0;
    if (!computeScaledDimensions(w, h, s, outW, outH)) {
        return ENGINE_ERR_INVALID_ARG;
    }

    size_t inBytes = 0;
    size_t outBytes = 0;
    if (!computeRgbaBufferBytes(w, h, inBytes) || !computeRgbaBufferBytes(outW, outH, outBytes)) {
        return ENGINE_ERR_INVALID_ARG;
    }

    const uint8_t* inPtr = getValidatedDirectBuffer(env, inRgba, inBytes);
    uint8_t* outPtr = getValidatedDirectBuffer(env, outRgba, outBytes);
    if (!inPtr || !outPtr) {
        return ENGINE_ERR_BUFFER_TOO_SMALL;
    }

    std::shared_lock<std::shared_mutex> lock(g_engineMutex);
    return g_upscaler.upscale(
        inPtr,
        outPtr,
        w,
        h,
        s,
        static_cast<int>(denoiseLevel),
        useFastShader == JNI_TRUE
    );
}

JNIEXPORT jint JNICALL
Java_com_putyscale_app_native_NativeEngine_nativeInterpolateFrame(
    JNIEnv* env,
    jobject /* thiz */,
    jobject frame0Rgba,
    jobject frame1Rgba,
    jobject outRgba,
    jint width,
    jint height,
    jfloat timestep,
    jboolean motionBlur
) {
    const int w = static_cast<int>(width);
    const int h = static_cast<int>(height);
    size_t requiredBytes = 0;
    if (!computeRgbaBufferBytes(w, h, requiredBytes)) {
        return ENGINE_ERR_INVALID_ARG;
    }

    const uint8_t* f0Ptr = getValidatedDirectBuffer(env, frame0Rgba, requiredBytes);
    const uint8_t* f1Ptr = getValidatedDirectBuffer(env, frame1Rgba, requiredBytes);
    uint8_t* outPtr = getValidatedDirectBuffer(env, outRgba, requiredBytes);
    if (!f0Ptr || !f1Ptr || !outPtr) {
        return ENGINE_ERR_BUFFER_TOO_SMALL;
    }

    std::shared_lock<std::shared_mutex> lock(g_engineMutex);
    return g_rife.interpolate(
        f0Ptr,
        f1Ptr,
        outPtr,
        w,
        h,
        static_cast<float>(timestep),
        motionBlur == JNI_TRUE
    );
}

JNIEXPORT jboolean JNICALL
Java_com_putyscale_app_native_NativeEngine_nativeYuvPlanesToRgba(
    JNIEnv* env,
    jobject /* thiz */,
    jobject yBuf, jint yRowStride, jint yPixelStride,
    jobject uBuf, jint uRowStride, jint uPixelStride,
    jobject vBuf, jint vRowStride, jint vPixelStride,
    jint cropLeft, jint cropTop, jint cropW, jint cropH,
    jobject destRgba, jint targetW, jint targetH
) {
    size_t outBytes = 0;
    if (!computeRgbaBufferBytes(static_cast<int>(targetW), static_cast<int>(targetH), outBytes)) {
        return JNI_FALSE;
    }
    const auto* yPtr = static_cast<const uint8_t*>(yBuf ? env->GetDirectBufferAddress(yBuf) : nullptr);
    const auto* uPtr = static_cast<const uint8_t*>(uBuf ? env->GetDirectBufferAddress(uBuf) : nullptr);
    const auto* vPtr = static_cast<const uint8_t*>(vBuf ? env->GetDirectBufferAddress(vBuf) : nullptr);
    auto* outPtr = getValidatedDirectBuffer(env, destRgba, outBytes);
    if (!yPtr || !uPtr || !vPtr || !outPtr) {
        return JNI_FALSE;
    }
    return putyscale::yuvPlanesToRgba(
        yPtr, static_cast<int>(yRowStride), static_cast<int>(yPixelStride),
        uPtr, static_cast<int>(uRowStride), static_cast<int>(uPixelStride),
        vPtr, static_cast<int>(vRowStride), static_cast<int>(vPixelStride),
        static_cast<int>(cropLeft), static_cast<int>(cropTop),
        static_cast<int>(cropW), static_cast<int>(cropH),
        outPtr, static_cast<int>(targetW), static_cast<int>(targetH)
    ) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_putyscale_app_native_NativeEngine_nativeRgbaToYuvPlanes(
    JNIEnv* env,
    jobject /* thiz */,
    jobject rgbaBuf, jint width, jint height,
    jobject yBuf, jint yRowStride, jint yPixelStride,
    jobject uBuf, jint uRowStride, jint uPixelStride,
    jobject vBuf, jint vRowStride, jint vPixelStride
) {
    size_t inBytes = 0;
    if (!computeRgbaBufferBytes(static_cast<int>(width), static_cast<int>(height), inBytes)) {
        return JNI_FALSE;
    }
    const auto* rgbaPtr = getValidatedDirectBuffer(env, rgbaBuf, inBytes);
    auto* yPtr = static_cast<uint8_t*>(yBuf ? env->GetDirectBufferAddress(yBuf) : nullptr);
    auto* uPtr = static_cast<uint8_t*>(uBuf ? env->GetDirectBufferAddress(uBuf) : nullptr);
    auto* vPtr = static_cast<uint8_t*>(vBuf ? env->GetDirectBufferAddress(vBuf) : nullptr);
    if (!rgbaPtr || !yPtr || !uPtr || !vPtr) {
        return JNI_FALSE;
    }
    return putyscale::rgbaToYuvPlanes(
        rgbaPtr, static_cast<int>(width), static_cast<int>(height),
        yPtr, static_cast<int>(yRowStride), static_cast<int>(yPixelStride),
        uPtr, static_cast<int>(uRowStride), static_cast<int>(uPixelStride),
        vPtr, static_cast<int>(vRowStride), static_cast<int>(vPixelStride)
    ) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_putyscale_app_native_NativeEngine_nativeRgbaToYuvBuffer(
    JNIEnv* env,
    jobject /* thiz */,
    jobject rgbaBuf, jint width, jint height,
    jobject destYuv, jint formatMode
) {
    const int w = static_cast<int>(width);
    const int h = static_cast<int>(height);
    size_t inBytes = 0;
    if (!computeRgbaBufferBytes(w, h, inBytes)) {
        return JNI_FALSE;
    }
    const size_t yuvBytes = static_cast<size_t>(w) * static_cast<size_t>(h) * 3 / 2;
    const auto* rgbaPtr = getValidatedDirectBuffer(env, rgbaBuf, inBytes);
    auto* yuvPtr = getValidatedDirectBuffer(env, destYuv, yuvBytes);
    if (!rgbaPtr || !yuvPtr) {
        return JNI_FALSE;
    }
    return putyscale::rgbaToYuvBuffer(
        rgbaPtr, w, h, yuvPtr, static_cast<int>(formatMode)
    ) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_putyscale_app_native_NativeEngine_nativeRgbaToYuvStrided(
    JNIEnv* env,
    jobject /* thiz */,
    jobject rgbaBuf, jint width, jint height,
    jobject destYuv, jint stride, jint sliceHeight, jint formatMode
) {
    const int w = static_cast<int>(width);
    const int h = static_cast<int>(height);
    const int s = std::max(w, static_cast<int>(stride));
    const int sh = std::max(h, static_cast<int>(sliceHeight));
    size_t inBytes = 0;
    if (!computeRgbaBufferBytes(w, h, inBytes)) {
        return JNI_FALSE;
    }
    const size_t yBytes = static_cast<size_t>(s) * static_cast<size_t>(sh);
    const size_t uvBytes = static_cast<size_t>((s + 1) >> 1) * static_cast<size_t>((sh + 1) >> 1) * 2;
    const size_t yuvBytes = yBytes + uvBytes;
    const auto* rgbaPtr = getValidatedDirectBuffer(env, rgbaBuf, inBytes);
    auto* yuvPtr = getValidatedDirectBuffer(env, destYuv, yuvBytes);
    if (!rgbaPtr || !yuvPtr) {
        return JNI_FALSE;
    }
    return putyscale::rgbaToYuvStrided(
        rgbaPtr, w, h, yuvPtr, s, sh, static_cast<int>(formatMode)
    ) ? JNI_TRUE : JNI_FALSE;
}

}  // extern "C"
