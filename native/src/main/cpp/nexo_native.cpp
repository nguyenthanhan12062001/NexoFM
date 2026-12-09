#include <jni.h>
#include <cstdint>
#include <string>
#include <vector>

namespace nexo {

struct ScannedEntry {
    std::string name;
    int64_t size;
    int64_t mtimeMillis;
    uint8_t isDirectory;
    uint8_t isHidden;
};

// Implemented in dir_scanner.cpp
int scanDirectoryChunked(
    const char* dirPath,
    bool includeHidden,
    bool eagerStat,
    uint8_t* outBuffer,
    int32_t bufferCapacity,
    int32_t* outWrittenBytes,
    int32_t* outEntryCount
);

// Implemented in hasher.cpp
uint64_t computeFastFnv64(const char* filePath, int64_t maxBytes);

} // namespace nexo

extern "C" {

JNIEXPORT jint JNICALL
Java_com_nexo_filemanager_nativecore_NativeCore_nativeScanDirectoryToBuffer(
    JNIEnv* env,
    jobject /* thiz */,
    jstring jPath,
    jboolean jIncludeHidden,
    jboolean jEagerStat,
    jobject jDirectBuffer
) {
    if (!jPath || !jDirectBuffer) return -1;
    auto* bufPtr = static_cast<uint8_t*>(env->GetDirectBufferAddress(jDirectBuffer));
    jlong capacity = env->GetDirectBufferCapacity(jDirectBuffer);
    if (!bufPtr || capacity <= 16) return -2;

    const char* cPath = env->GetStringUTFChars(jPath, nullptr);
    if (!cPath) return -3;

    int32_t writtenBytes = 0;
    int32_t entryCount = 0;
    int rc = nexo::scanDirectoryChunked(
        cPath,
        jIncludeHidden == JNI_TRUE,
        jEagerStat == JNI_TRUE,
        bufPtr,
        static_cast<int32_t>(capacity),
        &writtenBytes,
        &entryCount
    );
    env->ReleaseStringUTFChars(jPath, cPath);

    if (rc != 0) return -4;
    return entryCount;
}

JNIEXPORT jlong JNICALL
Java_com_nexo_filemanager_nativecore_NativeCore_nativeFastHash64(
    JNIEnv* env,
    jobject /* thiz */,
    jstring jPath,
    jlong jMaxBytes
) {
    if (!jPath) return 0L;
    const char* cPath = env->GetStringUTFChars(jPath, nullptr);
    if (!cPath) return 0L;
    uint64_t hash = nexo::computeFastFnv64(cPath, static_cast<int64_t>(jMaxBytes));
    env->ReleaseStringUTFChars(jPath, cPath);
    return static_cast<jlong>(hash);
}

} // extern "C"
