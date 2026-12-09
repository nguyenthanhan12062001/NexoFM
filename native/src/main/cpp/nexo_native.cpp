#include <jni.h>
#include <cstdint>
#include <string>
#include <unordered_map>
#include <vector>

#include "tree_scanner.cpp"

namespace nexo {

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

    if (rc == -5) return -100; // Buffer too small; caller may resize and retry
    if (rc != 0) return -4;
    return entryCount;
}

JNIEXPORT jlong JNICALL
Java_com_nexo_filemanager_nativecore_NativeCore_nativeStartTreeScan(
    JNIEnv* env,
    jobject /* thiz */,
    jstring jRootPath,
    jboolean jIncludeHidden,
    jboolean jSkipAndroidDir,
    jobjectArray jExcludedPrefixes,
    jobjectArray jKnownDirPaths,
    jlongArray jKnownDirMtimes,
    jint jThreadCount
) {
    if (!jRootPath) return 0L;
    const char* cRoot = env->GetStringUTFChars(jRootPath, nullptr);
    if (!cRoot) return 0L;
    std::string rootPath(cRoot);
    env->ReleaseStringUTFChars(jRootPath, cRoot);

    std::vector<std::string> excluded;
    if (jExcludedPrefixes) {
        const jsize len = env->GetArrayLength(jExcludedPrefixes);
        excluded.reserve(static_cast<size_t>(len));
        for (jsize i = 0; i < len; ++i) {
            auto jItem = static_cast<jstring>(env->GetObjectArrayElement(jExcludedPrefixes, i));
            if (jItem) {
                const char* cItem = env->GetStringUTFChars(jItem, nullptr);
                if (cItem) {
                    excluded.emplace_back(cItem);
                    env->ReleaseStringUTFChars(jItem, cItem);
                }
                env->DeleteLocalRef(jItem);
            }
        }
    }

    std::unordered_map<std::string, int64_t> knownMtimes;
    if (jKnownDirPaths && jKnownDirMtimes) {
        const jsize pathLen = env->GetArrayLength(jKnownDirPaths);
        const jsize mtimeLen = env->GetArrayLength(jKnownDirMtimes);
        const jsize count = (pathLen < mtimeLen) ? pathLen : mtimeLen;
        if (count > 0) {
            jlong* mtimes = env->GetLongArrayElements(jKnownDirMtimes, nullptr);
            if (mtimes) {
                knownMtimes.reserve(static_cast<size_t>(count));
                for (jsize i = 0; i < count; ++i) {
                    auto jPath = static_cast<jstring>(env->GetObjectArrayElement(jKnownDirPaths, i));
                    if (jPath) {
                        const char* cDir = env->GetStringUTFChars(jPath, nullptr);
                        if (cDir) {
                            knownMtimes.emplace(std::string(cDir), static_cast<int64_t>(mtimes[i]));
                            env->ReleaseStringUTFChars(jPath, cDir);
                        }
                        env->DeleteLocalRef(jPath);
                    }
                }
                env->ReleaseLongArrayElements(jKnownDirMtimes, mtimes, JNI_ABORT);
            }
        }
    }

    auto* session = new nexo::NativeTreeScanSession(
        std::move(rootPath),
        jIncludeHidden == JNI_TRUE,
        jSkipAndroidDir == JNI_TRUE,
        std::move(excluded),
        std::move(knownMtimes),
        static_cast<int>(jThreadCount)
    );
    return reinterpret_cast<jlong>(session);
}

JNIEXPORT jint JNICALL
Java_com_nexo_filemanager_nativecore_NativeCore_nativePollTreeChunk(
    JNIEnv* env,
    jobject /* thiz */,
    jlong jHandle,
    jobject jDirectBuffer,
    jint jWaitMillis
) {
    if (jHandle == 0L || !jDirectBuffer) return -2;
    auto* session = reinterpret_cast<nexo::NativeTreeScanSession*>(jHandle);
    auto* bufPtr = static_cast<uint8_t*>(env->GetDirectBufferAddress(jDirectBuffer));
    const jlong capacity = env->GetDirectBufferCapacity(jDirectBuffer);
    if (!bufPtr || capacity <= 0) return -2;
    return static_cast<jint>(session->pollChunk(bufPtr, static_cast<int32_t>(capacity), static_cast<int32_t>(jWaitMillis)));
}

JNIEXPORT void JNICALL
Java_com_nexo_filemanager_nativecore_NativeCore_nativeCancelTreeScan(
    JNIEnv* /* env */,
    jobject /* thiz */,
    jlong jHandle
) {
    if (jHandle == 0L) return;
    auto* session = reinterpret_cast<nexo::NativeTreeScanSession*>(jHandle);
    session->cancel();
}

JNIEXPORT void JNICALL
Java_com_nexo_filemanager_nativecore_NativeCore_nativeCloseTreeScan(
    JNIEnv* /* env */,
    jobject /* thiz */,
    jlong jHandle
) {
    if (jHandle == 0L) return;
    auto* session = reinterpret_cast<nexo::NativeTreeScanSession*>(jHandle);
    session->cancel();
    session->joinAll();
    delete session;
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
