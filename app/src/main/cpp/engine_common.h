#pragma once

#include <algorithm>
#include <cmath>
#include <cstddef>
#include <cstdint>
#include <cstring>
#include <limits>
#include <string>
#include <thread>
#include <vector>

#if defined(__ANDROID__)
#include <android/log.h>
#define PUTYSCALE_LOG_TAG "PutyScaleNative"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, PUTYSCALE_LOG_TAG, __VA_ARGS__)
#define LOGW(...) __android_log_print(ANDROID_LOG_WARN, PUTYSCALE_LOG_TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, PUTYSCALE_LOG_TAG, __VA_ARGS__)
#else
#include <cstdio>
#define LOGI(...) do { std::fprintf(stdout, "[I] " __VA_ARGS__); std::fprintf(stdout, "\n"); } while (0)
#define LOGW(...) do { std::fprintf(stderr, "[W] " __VA_ARGS__); std::fprintf(stderr, "\n"); } while (0)
#define LOGE(...) do { std::fprintf(stderr, "[E] " __VA_ARGS__); std::fprintf(stderr, "\n"); } while (0)
#endif

#ifndef PUTYSCALE_HAS_NCNN
#define PUTYSCALE_HAS_NCNN 0
#endif

#if PUTYSCALE_HAS_NCNN
#include <gpu.h>
#define PUTYSCALE_CAN_PROBE_VULKAN 0
#elif defined(__ANDROID__) || defined(__linux__)
#include <dlfcn.h>
#ifndef VK_NO_PROTOTYPES
#define VK_NO_PROTOTYPES
#endif
#include <vulkan/vulkan.h>
#define PUTYSCALE_CAN_PROBE_VULKAN 1
#else
#define PUTYSCALE_CAN_PROBE_VULKAN 0
#endif

namespace putyscale {

constexpr int ENGINE_OK = 0;
constexpr int ENGINE_ERR_INVALID_ARG = -1;
constexpr int ENGINE_ERR_BUFFER_TOO_SMALL = -2;
constexpr int ENGINE_ERR_NOT_INITIALIZED = -3;
constexpr int ENGINE_ERR_MODEL_NOT_LOADED = -4;
constexpr int ENGINE_ERR_INFERENCE_FAILED = -5;
constexpr int ENGINE_ERR_OUT_OF_MEMORY = -6;

struct VulkanDeviceSummary {
    bool vulkanSupported = false;
    std::string deviceName = "Software / CPU Fallback";
    std::string driverVersion = "N/A";
    bool fp16Supported = true;
    int vramBudgetMb = 0;
    bool ncnnLinked = (PUTYSCALE_HAS_NCNN != 0);
};

inline uint8_t clampToByte(float v) {
    if (v <= 0.0f) return 0;
    if (v >= 255.0f) return 255;
    return static_cast<uint8_t>(v + 0.5f);
}

inline int clampInt(int v, int lo, int hi) {
    return (v < lo) ? lo : (v > hi ? hi : v);
}

inline float clampFloat(float v, float lo, float hi) {
    return (v < lo) ? lo : (v > hi ? hi : v);
}

inline float computeLuma(float r, float g, float b) {
    // Rec.709 luminance coefficients
    return 0.2126f * r + 0.7152f * g + 0.0722f * b;
}

template <typename Fn>
inline void parallelForRows(int rows, Fn&& fn) {
    if (rows <= 0) return;
    const int hwThreads = static_cast<int>(std::thread::hardware_concurrency());
    const int numThreads = clampInt(hwThreads > 0 ? hwThreads : 4, 1, 16);
    if (rows < 32 || numThreads <= 1) {
        fn(0, rows);
        return;
    }
    const int chunk = (rows + numThreads - 1) / numThreads;
    std::vector<std::thread> workers;
    workers.reserve(static_cast<size_t>(numThreads - 1));
    for (int t = 1; t < numThreads; ++t) {
        const int y0 = t * chunk;
        if (y0 >= rows) break;
        const int y1 = std::min(rows, y0 + chunk);
        workers.emplace_back([&, y0, y1]() { fn(y0, y1); });
    }
    fn(0, std::min(rows, chunk));
    for (auto& w : workers) {
        if (w.joinable()) w.join();
    }
}

inline bool computeRgbaBufferBytes(int width, int height, size_t& outBytes) {
    if (width <= 0 || height <= 0) {
        return false;
    }
    const size_t w = static_cast<size_t>(width);
    const size_t h = static_cast<size_t>(height);
    if (w > std::numeric_limits<size_t>::max() / h) {
        return false;
    }
    const size_t pixels = w * h;
    if (pixels > std::numeric_limits<size_t>::max() / 4) {
        return false;
    }
    outBytes = pixels * 4;
    return true;
}

inline std::string sanitizeProtocolField(const std::string& input) {
    std::string out;
    out.reserve(input.size());
    for (char c : input) {
        if (c == '|') {
            out.push_back('/');
        } else if (c == '\r' || c == '\n') {
            out.push_back(' ');
        } else {
            out.push_back(c);
        }
    }
    return out;
}

#if PUTYSCALE_CAN_PROBE_VULKAN
inline std::string formatDriverVersion(uint32_t vendorId, uint32_t rawVersion) {
    // NVIDIA packs driver version with 10/8/8/6 bits; standard Vulkan uses 10/10/12.
    if (vendorId == 0x10DEu) {
        const uint32_t major = (rawVersion >> 22) & 0x3FFu;
        const uint32_t minor = (rawVersion >> 14) & 0xFFu;
        const uint32_t sec = (rawVersion >> 6) & 0xFFu;
        return std::to_string(major) + "." + std::to_string(minor) + "." + std::to_string(sec);
    }
    const uint32_t major = VK_API_VERSION_MAJOR(rawVersion);
    const uint32_t minor = VK_API_VERSION_MINOR(rawVersion);
    const uint32_t patch = VK_API_VERSION_PATCH(rawVersion);
    return std::to_string(major) + "." + std::to_string(minor) + "." + std::to_string(patch);
}
#endif

inline VulkanDeviceSummary probeVulkanDevice() {
    VulkanDeviceSummary summary;
    summary.ncnnLinked = (PUTYSCALE_HAS_NCNN != 0);

#if PUTYSCALE_HAS_NCNN
    if (ncnn::create_gpu_instance() == 0 && ncnn::get_gpu_count() > 0) {
        const int gpuIndex = ncnn::get_default_gpu_index();
        const ncnn::GpuInfo& info = ncnn::get_gpu_info(gpuIndex);
        summary.vulkanSupported = true;
        summary.deviceName = sanitizeProtocolField(info.device_name());
        if (summary.deviceName.empty()) {
            summary.deviceName = "Vulkan GPU";
        }
        const uint32_t apiVer = info.api_version();
        summary.driverVersion =
            std::to_string((apiVer >> 22) & 0x7Fu) + "." +
            std::to_string((apiVer >> 12) & 0x3FFu) + "." +
            std::to_string(apiVer & 0xFFFu);
        summary.fp16Supported = info.support_fp16_storage() || info.support_fp16_arithmetic();
        const ncnn::VulkanDevice* vkDev = ncnn::get_gpu_device(gpuIndex);
        summary.vramBudgetMb = vkDev ? static_cast<int>(vkDev->get_heap_budget()) : 0;
        LOGI("ncnn Vulkan probed: device='%s' api='%s' fp16=%d vram=%dMB",
             summary.deviceName.c_str(),
             summary.driverVersion.c_str(),
             summary.fp16Supported ? 1 : 0,
             summary.vramBudgetMb);
    } else {
        summary.deviceName = "ncnn CPU Fallback";
        LOGW("ncnn linked, but no Vulkan GPU available on this runtime");
    }
    return summary;
#elif !PUTYSCALE_CAN_PROBE_VULKAN
    return summary;
#else
    void* lib = dlopen("libvulkan.so", RTLD_NOW | RTLD_LOCAL);
    if (!lib) {
        LOGW("libvulkan.so not available on this device/runtime: %s", dlerror());
        return summary;
    }

    auto fnCreateInstance = reinterpret_cast<PFN_vkCreateInstance>(
        dlsym(lib, "vkCreateInstance"));
    auto fnEnumeratePhysicalDevices = reinterpret_cast<PFN_vkEnumeratePhysicalDevices>(
        dlsym(lib, "vkEnumeratePhysicalDevices"));
    auto fnGetPhysicalDeviceProperties = reinterpret_cast<PFN_vkGetPhysicalDeviceProperties>(
        dlsym(lib, "vkGetPhysicalDeviceProperties"));
    auto fnGetPhysicalDeviceMemoryProperties = reinterpret_cast<PFN_vkGetPhysicalDeviceMemoryProperties>(
        dlsym(lib, "vkGetPhysicalDeviceMemoryProperties"));
    auto fnEnumerateDeviceExtensionProperties = reinterpret_cast<PFN_vkEnumerateDeviceExtensionProperties>(
        dlsym(lib, "vkEnumerateDeviceExtensionProperties"));
    auto fnDestroyInstance = reinterpret_cast<PFN_vkDestroyInstance>(
        dlsym(lib, "vkDestroyInstance"));

    if (!fnCreateInstance || !fnEnumeratePhysicalDevices ||
        !fnGetPhysicalDeviceProperties || !fnGetPhysicalDeviceMemoryProperties ||
        !fnDestroyInstance) {
        LOGW("Required Vulkan entry points missing from libvulkan.so");
        dlclose(lib);
        return summary;
    }

    VkApplicationInfo appInfo{};
    appInfo.sType = VK_STRUCTURE_TYPE_APPLICATION_INFO;
    appInfo.pApplicationName = "PutyScale";
    appInfo.applicationVersion = VK_MAKE_API_VERSION(0, 1, 0, 0);
    appInfo.pEngineName = "PutyScaleEngine";
    appInfo.engineVersion = VK_MAKE_API_VERSION(0, 1, 0, 0);
    appInfo.apiVersion = VK_API_VERSION_1_1;

    VkInstanceCreateInfo createInfo{};
    createInfo.sType = VK_STRUCTURE_TYPE_INSTANCE_CREATE_INFO;
    createInfo.pApplicationInfo = &appInfo;

    VkInstance instance = VK_NULL_HANDLE;
    VkResult res = fnCreateInstance(&createInfo, nullptr, &instance);
    if (res != VK_SUCCESS || instance == VK_NULL_HANDLE) {
        // Retry with Vulkan 1.0 in case an older API 26 driver rejects 1.1
        appInfo.apiVersion = VK_API_VERSION_1_0;
        res = fnCreateInstance(&createInfo, nullptr, &instance);
    }
    if (res != VK_SUCCESS || instance == VK_NULL_HANDLE) {
        LOGW("vkCreateInstance failed with VkResult=%d", static_cast<int>(res));
        dlclose(lib);
        return summary;
    }

    uint32_t deviceCount = 0;
    res = fnEnumeratePhysicalDevices(instance, &deviceCount, nullptr);
    if (res != VK_SUCCESS || deviceCount == 0) {
        LOGW("No Vulkan physical devices found (VkResult=%d, count=%u)",
             static_cast<int>(res), deviceCount);
        fnDestroyInstance(instance, nullptr);
        dlclose(lib);
        return summary;
    }

    std::vector<VkPhysicalDevice> devices(deviceCount);
    res = fnEnumeratePhysicalDevices(instance, &deviceCount, devices.data());
    if (res != VK_SUCCESS || deviceCount == 0) {
        LOGW("Failed enumerating Vulkan physical devices (VkResult=%d)", static_cast<int>(res));
        fnDestroyInstance(instance, nullptr);
        dlclose(lib);
        return summary;
    }
    devices.resize(deviceCount);

    // Prefer discrete GPU, then integrated GPU, else fallback to first reported device.
    VkPhysicalDevice chosen = devices[0];
    VkPhysicalDeviceProperties chosenProps{};
    fnGetPhysicalDeviceProperties(chosen, &chosenProps);

    for (VkPhysicalDevice dev : devices) {
        VkPhysicalDeviceProperties props{};
        fnGetPhysicalDeviceProperties(dev, &props);
        if (props.deviceType == VK_PHYSICAL_DEVICE_TYPE_DISCRETE_GPU) {
            chosen = dev;
            chosenProps = props;
            break;
        }
        if (chosenProps.deviceType != VK_PHYSICAL_DEVICE_TYPE_INTEGRATED_GPU &&
            props.deviceType == VK_PHYSICAL_DEVICE_TYPE_INTEGRATED_GPU) {
            chosen = dev;
            chosenProps = props;
        }
    }

    VkPhysicalDeviceMemoryProperties memProps{};
    fnGetPhysicalDeviceMemoryProperties(chosen, &memProps);

    uint64_t deviceLocalBytes = 0;
    for (uint32_t i = 0; i < memProps.memoryHeapCount; ++i) {
        if (memProps.memoryHeaps[i].flags & VK_MEMORY_HEAP_DEVICE_LOCAL_BIT) {
            deviceLocalBytes += static_cast<uint64_t>(memProps.memoryHeaps[i].size);
        }
    }

    bool fp16Supported = (VK_API_VERSION_MINOR(chosenProps.apiVersion) >= 2 ||
                          VK_API_VERSION_MAJOR(chosenProps.apiVersion) > 1);
    if (fnEnumerateDeviceExtensionProperties) {
        uint32_t extCount = 0;
        if (fnEnumerateDeviceExtensionProperties(chosen, nullptr, &extCount, nullptr) == VK_SUCCESS &&
            extCount > 0) {
            std::vector<VkExtensionProperties> exts(extCount);
            if (fnEnumerateDeviceExtensionProperties(chosen, nullptr, &extCount, exts.data()) == VK_SUCCESS) {
                for (uint32_t i = 0; i < extCount; ++i) {
                    if (std::strcmp(exts[i].extensionName, "VK_KHR_shader_float16_int8") == 0 ||
                        std::strcmp(exts[i].extensionName, "VK_KHR_16bit_storage") == 0) {
                        fp16Supported = true;
                        break;
                    }
                }
            }
        }
    }

    summary.vulkanSupported = true;
    summary.deviceName = sanitizeProtocolField(chosenProps.deviceName);
    if (summary.deviceName.empty()) {
        summary.deviceName = "Vulkan GPU";
    }
    summary.driverVersion = sanitizeProtocolField(
        formatDriverVersion(chosenProps.vendorID, chosenProps.driverVersion));
    summary.fp16Supported = fp16Supported;

    const uint64_t vramMb = deviceLocalBytes / (1024ULL * 1024ULL);
    summary.vramBudgetMb = (vramMb > static_cast<uint64_t>(std::numeric_limits<int>::max()))
        ? std::numeric_limits<int>::max()
        : static_cast<int>(vramMb);

    LOGI("Vulkan probed: device='%s' driver='%s' api=%u.%u fp16=%d vram=%dMB ncnn=%d",
         summary.deviceName.c_str(),
         summary.driverVersion.c_str(),
         VK_API_VERSION_MAJOR(chosenProps.apiVersion),
         VK_API_VERSION_MINOR(chosenProps.apiVersion),
         summary.fp16Supported ? 1 : 0,
         summary.vramBudgetMb,
         summary.ncnnLinked ? 1 : 0);

    fnDestroyInstance(instance, nullptr);
    dlclose(lib);
    return summary;
#endif
}

}  // namespace putyscale
