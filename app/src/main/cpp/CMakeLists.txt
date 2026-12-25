cmake_minimum_required(VERSION 3.22.1)
project(putyscale_engine LANGUAGES CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)
set(CMAKE_CXX_EXTENSIONS OFF)

set(PUTYSCALE_ENABLE_NCNN "AUTO" CACHE STRING "Enable prebuilt ncnn Vulkan backend (AUTO, ON, OFF)")
set_property(CACHE PUTYSCALE_ENABLE_NCNN PROPERTY STRINGS "AUTO" "ON" "OFF")

set(PUTYSCALE_HAS_NCNN 0)
set(PUTYSCALE_NCNN_SEARCH_PATHS
    "${CMAKE_CURRENT_SOURCE_DIR}/third_party/ncnn-android-vulkan/${ANDROID_ABI}/lib/cmake/ncnn"
)

if(DEFINED ENV{NCNN_ANDROID_DIR} AND NOT "$ENV{NCNN_ANDROID_DIR}" STREQUAL "")
    list(APPEND PUTYSCALE_NCNN_SEARCH_PATHS
        "$ENV{NCNN_ANDROID_DIR}/${ANDROID_ABI}/lib/cmake/ncnn"
        "$ENV{NCNN_ANDROID_DIR}/lib/cmake/ncnn"
    )
endif()

if(PUTYSCALE_ENABLE_NCNN STREQUAL "AUTO" OR PUTYSCALE_ENABLE_NCNN STREQUAL "ON")
    foreach(_ncnn_dir IN LISTS PUTYSCALE_NCNN_SEARCH_PATHS)
        if(EXISTS "${_ncnn_dir}/ncnnConfig.cmake")
            set(ncnn_DIR "${_ncnn_dir}")
            find_package(ncnn QUIET CONFIG PATHS "${_ncnn_dir}" NO_DEFAULT_PATH)
            if(TARGET ncnn)
                set(PUTYSCALE_HAS_NCNN 1)
                message(STATUS "PutyScale: Found prebuilt ncnn for ${ANDROID_ABI} at ${_ncnn_dir}")
                break()
            endif()
        endif()
    endforeach()

    if(PUTYSCALE_ENABLE_NCNN STREQUAL "ON" AND NOT PUTYSCALE_HAS_NCNN)
        message(FATAL_ERROR
            "PutyScale: PUTYSCALE_ENABLE_NCNN=ON but prebuilt ncnn-android-vulkan was not found for ABI '${ANDROID_ABI}'.\n"
            "Run scripts/fetch_ncnn_android.sh or set NCNN_ANDROID_DIR to the extracted ncnn-android-vulkan directory."
        )
    endif()
endif()

if(NOT PUTYSCALE_HAS_NCNN)
    message(STATUS
        "PutyScale: Building without ncnn (PUTYSCALE_HAS_NCNN=0). "
        "Instant Anime4K/FSR upscaling and motion-compensated interpolation remain active. "
        "To enable neural ncnn Vulkan models, run: scripts/fetch_ncnn_android.sh"
    )
endif()

add_library(putyscale_engine SHARED
    native_engine.cpp
    color_convert.cpp
    frame_analyzer.cpp
    upscaler_ncnn.cpp
    rife_ncnn.cpp
)

target_include_directories(putyscale_engine PRIVATE
    "${CMAKE_CURRENT_SOURCE_DIR}"
)

target_compile_definitions(putyscale_engine PRIVATE
    PUTYSCALE_HAS_NCNN=${PUTYSCALE_HAS_NCNN}
)

target_compile_options(putyscale_engine PRIVATE
    -Wall
    -Wextra
    -Wno-unused-parameter
    -fvisibility=hidden
)

# Android 15+ 16 KB page-size ELF alignment requirement
target_link_options(putyscale_engine PRIVATE
    "-Wl,-z,max-page-size=16384"
)

target_link_libraries(putyscale_engine
    android
    log
    jnigraphics
    GLESv3
    EGL
    dl
    m
)

if(PUTYSCALE_HAS_NCNN)
    find_package(Vulkan QUIET)
    target_link_libraries(putyscale_engine ncnn)
    if(TARGET Vulkan::Vulkan)
        target_link_libraries(putyscale_engine Vulkan::Vulkan)
    elseif(Vulkan_FOUND AND Vulkan_LIBRARIES)
        target_link_libraries(putyscale_engine ${Vulkan_LIBRARIES})
    else()
        target_link_libraries(putyscale_engine vulkan)
    endif()
endif()
