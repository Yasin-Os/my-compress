#include <jni.h>
#include <android/bitmap.h>
#include <android/log.h>
#include <cstdio>
#include "turbojpeg.h"

#define LOG_TAG "MozJpegJni"
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

/**
 * Zero-copy MozJPEG JNI encoder.
 * Locks an ARGB_8888 (ANDROID_BITMAP_FORMAT_RGBA_8888) Bitmap directly in memory,
 * runs Mozilla MozJPEG (trellis quantization + progressive scan + accurate DCT) via TurboJPEG API,
 * and writes the encoded JPEG directly to [outputPath] without allocating a large ByteArray on the JVM heap.
 *
 * Returns written byte count (> 0) on success, or negative error code on failure.
 */
extern "C"
JNIEXPORT jlong JNICALL
Java_com_yasin_mycompress_engine_image_MozJpegNative_encodeBitmapToFileNative(
    JNIEnv *env,
    jobject /* thiz */,
    jobject bitmap,
    jint quality,
    jstring outputPath
) {
    if (bitmap == nullptr || outputPath == nullptr) {
        return -1;
    }

    AndroidBitmapInfo info;
    if (AndroidBitmap_getInfo(env, bitmap, &info) != ANDROID_BITMAP_RESULT_SUCCESS) {
        LOGE("AndroidBitmap_getInfo failed");
        return -2;
    }

    if ((info.flags & ANDROID_BITMAP_FLAGS_IS_HARDWARE) != 0 ||
        info.format != ANDROID_BITMAP_FORMAT_RGBA_8888 ||
        info.width == 0 ||
        info.height == 0) {
        LOGE("Bitmap must be software RGBA_8888 (format=%d, w=%u, h=%u)", info.format, info.width, info.height);
        return -3;
    }

    void *pixels = nullptr;
    if (AndroidBitmap_lockPixels(env, bitmap, &pixels) != ANDROID_BITMAP_RESULT_SUCCESS || pixels == nullptr) {
        LOGE("AndroidBitmap_lockPixels failed");
        return -4;
    }

    tjhandle handle = tjInitCompress();
    if (handle == nullptr) {
        AndroidBitmap_unlockPixels(env, bitmap);
        LOGE("tjInitCompress failed");
        return -5;
    }

    unsigned char *jpegBuf = nullptr;
    unsigned long jpegSize = 0;
    const int clampedQuality = quality < 1 ? 1 : (quality > 100 ? 100 : quality);

    // Mozilla MozJPEG enables trellis quantization & optimal Huffman tables by default in JCP_MAX_COMPRESSION;
    // TJFLAG_ACCURATEDCT | TJFLAG_PROGRESSIVE adds accurate integer DCT and progressive multi-scan output.
    const int rc = tjCompress2(
        handle,
        static_cast<const unsigned char *>(pixels),
        static_cast<int>(info.width),
        static_cast<int>(info.stride),
        static_cast<int>(info.height),
        TJPF_RGBA,
        &jpegBuf,
        &jpegSize,
        TJSAMP_420,
        clampedQuality,
        TJFLAG_ACCURATEDCT | TJFLAG_PROGRESSIVE
    );

    AndroidBitmap_unlockPixels(env, bitmap);

    if (rc != 0 || jpegBuf == nullptr || jpegSize == 0) {
        LOGE("tjCompress2 failed: %s", tjGetErrorStr2(handle));
        if (jpegBuf != nullptr) {
            tjFree(jpegBuf);
        }
        tjDestroy(handle);
        return -6;
    }

    const char *pathChars = env->GetStringUTFChars(outputPath, nullptr);
    if (pathChars == nullptr) {
        tjFree(jpegBuf);
        tjDestroy(handle);
        return -7;
    }

    FILE *outFile = std::fopen(pathChars, "wb");
    env->ReleaseStringUTFChars(outputPath, pathChars);
    if (outFile == nullptr) {
        tjFree(jpegBuf);
        tjDestroy(handle);
        LOGE("fopen failed for temp output");
        return -8;
    }

    const size_t written = std::fwrite(jpegBuf, 1, static_cast<size_t>(jpegSize), outFile);
    const int flushRc = std::fflush(outFile);
    const int closeRc = std::fclose(outFile);

    tjFree(jpegBuf);
    tjDestroy(handle);

    if (written != static_cast<size_t>(jpegSize) || flushRc != 0 || closeRc != 0) {
        LOGE("fwrite/fflush/fclose incomplete (written=%zu, expected=%lu)", written, jpegSize);
        return -9;
    }

    return static_cast<jlong>(jpegSize);
}
