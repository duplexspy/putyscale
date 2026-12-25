#!/usr/bin/env bash
set -euo pipefail

NCNN_VERSION="${NCNN_VERSION:-20241226}"
SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd "${SCRIPT_DIR}/.." && pwd)"
TARGET_DIR="${REPO_ROOT}/app/src/main/cpp/third_party/ncnn-android-vulkan"
ZIP_NAME="ncnn-${NCNN_VERSION}-android-vulkan.zip"
DOWNLOAD_URL="https://github.com/Tencent/ncnn/releases/download/${NCNN_VERSION}/${ZIP_NAME}"
NCNN_ALL_ABIS="${NCNN_ALL_ABIS:-0}"

for cmd in curl unzip; do
    if ! command -v "${cmd}" >/dev/null 2>&1; then
        echo "ERROR: Required tool '${cmd}' is not installed." >&2
        exit 1
    fi
done

TMP_DIR="$(mktemp -d)"
cleanup() {
    rm -rf "${TMP_DIR}"
}
trap cleanup EXIT

echo "Downloading Tencent ncnn android-vulkan (${NCNN_VERSION})..."
echo "  URL: ${DOWNLOAD_URL}"
curl -fL --retry 3 --retry-delay 2 -o "${TMP_DIR}/${ZIP_NAME}" "${DOWNLOAD_URL}"

echo "Extracting ${ZIP_NAME}..."
unzip -q "${TMP_DIR}/${ZIP_NAME}" -d "${TMP_DIR}/extract"

CMAKE_CONFIG_PATH="$(find "${TMP_DIR}/extract" -path "*/arm64-v8a/lib/cmake/ncnn/ncnnConfig.cmake" -print -quit)"
if [[ -z "${CMAKE_CONFIG_PATH}" ]]; then
    echo "ERROR: Extracted archive does not contain arm64-v8a/lib/cmake/ncnn/ncnnConfig.cmake" >&2
    exit 1
fi

SRC_ROOT="$(cd "$(dirname "${CMAKE_CONFIG_PATH}")/../../../.." && pwd)"

echo "Installing ncnn-android-vulkan into ${TARGET_DIR}..."
rm -rf "${TARGET_DIR}"
mkdir -p "${TARGET_DIR}"

if [[ "${NCNN_ALL_ABIS}" == "1" ]]; then
    cp -a "${SRC_ROOT}/." "${TARGET_DIR}/"
else
    cp -a "${SRC_ROOT}/arm64-v8a" "${TARGET_DIR}/arm64-v8a"
    for meta in LICENSE README.md; do
        if [[ -f "${SRC_ROOT}/${meta}" ]]; then
            cp -a "${SRC_ROOT}/${meta}" "${TARGET_DIR}/${meta}"
        fi
    done
fi

INSTALLED_CONFIG="${TARGET_DIR}/arm64-v8a/lib/cmake/ncnn/ncnnConfig.cmake"
if [[ ! -f "${INSTALLED_CONFIG}" ]]; then
    echo "ERROR: Verification failed; missing ${INSTALLED_CONFIG}" >&2
    exit 1
fi

echo "SUCCESS: Installed ncnn ${NCNN_VERSION} (arm64-v8a) at:"
echo "  ${TARGET_DIR}"
echo "  Verified CMake config: ${INSTALLED_CONFIG}"
echo ""
echo "Rebuild the Android project — CMake (PUTYSCALE_ENABLE_NCNN=AUTO) will automatically enable PUTYSCALE_HAS_NCNN=1."
