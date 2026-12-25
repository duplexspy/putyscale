# PutyScale

A native Android local AI video upscaler and Twixtor (RIFE optical-flow) app built with **Kotlin + Jetpack Compose + C++17 NDK/JNI + Vulkan/ncnn**.

## Highlights
- **Cute Chubby Puty Cat Mascot & Cozy Dark-Plum UI**: Custom Compose `Canvas` illustrations (`#110B18` deep plum, `#8B7CF6` lavender, `#F472B6` pink, `#FACC15` amber, `#FFFDF9` cream CTA) with a twilight night-city skyline hero banner and floating pill navigation dock.
- **Studio / Clips / Settings Tabs**:
  - **Studio**: Import videos or images via Photo Picker, 1-tap Presets sheet, 3-tile Processing Mode selector (`Upscale` | `Twixtor` | `Both`), dynamic AI Upscaler and Twixtor cards, and interactive Speed Ramp Curve Editor.
  - **Clips**: Live render progress card (stage, FPS, ETA, thermal status, Pause/Resume/Cancel), completed clips gallery with before/after badges, Save to Gallery, Share, and full-screen **Split-Screen Before/After Comparison Player** (synced Media3 ExoPlayer for video, Coil for images).
  - **Settings**: On-device AI Model Manager (resumable downloads with SHA-256 verification and storage management) and Engine & Performance controls (GPU/Vulkan info, FP16, RIFE UHD mode, Tile Size, H.264/HEVC codec, Bitrate, Slow-Mo Audio, Thermal Guard).
- **Zero-Download Out-of-the-Box Experience**: Ships with a built-in **Anime4K + AMD FSR 1.0 (EASU + RCAS)** inspired fast upscaler so users can process clips immediately without waiting for AI weights.

## Architecture
```
app/src/main/
├── java/com/putyscale/app/
│   ├── domain/
│   │   ├── model/         # Shared models, Presets, UI state & action contracts
│   │   └── repository/    # Model, Clip, Settings & ProcessingController interfaces
│   ├── data/
│   │   ├── local/         # Room DB (completed_clips)
│   │   ├── models/        # ModelRegistry (7 upscalers + 3 RIFE) & resumable OkHttp downloader
│   │   └── settings/      # DataStore Preferences engine settings
│   ├── media/             # SpeedRampMath, MediaMetadataHelper, VideoProcessor, GalleryExporter
│   ├── service/           # ThermalGuard, ProcessingService (ForegroundService), controller
│   ├── native/            # NativeEngine JNI bridge contract
│   ├── di/                # Manual lightweight AppContainer
│   └── ui/                # Theme, Puty Cat Canvas art, screens, sheets, ComparePlayerScreen
└── cpp/
    ├── CMakeLists.txt     # Builds libputyscale_engine.so (arm64-v8a, 16KB page aligned)
    ├── engine_common.h    # Dynamic dlopen("libvulkan.so") Vulkan probe & logging
    ├── frame_analyzer.*   # SSIM + 3-channel histogram duplicate & scene-cut detector
    ├── upscaler_ncnn.*    # Tiled FP16 ncnn inference (16px overlap) + Anime4K/FSR fallback
    ├── rife_ncnn.*        # RIFE optical flow (UHD 0.5x auto) + block-matching fallback
    ├── native_engine.cpp  # Thread-safe JNI bindings
    └── shaders/           # GLSL 450 Vulkan compute shaders (anime4k_fsr.comp, cas_sharpen.comp)
```

## Enabling Real `ncnn` Vulkan Inference
By default, `CMakeLists.txt` uses `-DPUTYSCALE_ENABLE_NCNN=AUTO`. If prebuilt `ncnn-android-vulkan` binaries aren't present locally, it compiles cleanly with `PUTYSCALE_HAS_NCNN=0` and uses the built-in Anime4K/FSR C++ upscaler and motion-compensated frame interpolation fallback.

To fetch official Tencent `ncnn-android-vulkan` binaries:
```bash
./scripts/fetch_ncnn_android.sh
```
This downloads and extracts `arm64-v8a` into `app/src/main/cpp/third_party/ncnn-android-vulkan/`. Then rebuild with `./gradlew assembleDebug`.

## Adding / Dropping In AI Model Weights
Models are stored per ID under app-private storage:
```
/data/data/com.putyscale.app/files/models/<model_id>/
```
Each directory holds the model's `.param` and `.bin` files declared in `ModelRegistry.kt`.

## Building & Testing
```bash
./gradlew testDebugUnitTest
./gradlew assembleDebug
```
Output APK: `app/build/outputs/apk/debug/app-debug.apk`
