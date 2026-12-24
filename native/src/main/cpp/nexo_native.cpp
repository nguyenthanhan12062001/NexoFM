#include <jni.h>
#include <cstdint>
#include <string>
#include <unordered_map>
#include <vector>

#include "dir_scanner.h"
#include "tree_scanner.cpp"

namespace nexo {

// Implemented in hasher.cpp
uint64_t computeFastXxh64(const char* filePath, int64_t maxBytes);
uint64_t computeHeadTailHash64(const char* filePath, int64_t sampleBytes);
void computeHashBatch(
    const std::vector<std::string>& paths,
    int32_t mode,
    int64_t param,
    int32_t workerThreads,
    std::vector<uint64_t>* outHashes
);
bool isLikelyBinaryFile(const char* filePath, int32_t probeBytes);

// Implemented in fuzzy_scorer.cpp
void decodeUtf16ToCodePoints(const uint16_t* data, size_t len, std::vector<char32_t>& out);
int32_t fuzzyScoreBatch(
    const uint8_t* namesBuffer,
    size_t bufferCapacity,
    const int32_t* offsets,
    const int32_t* lengths,
    int32_t count,
    const std::vector<std::vector<char32_t>>& lowerTerms,
    int32_t* outScores
);

// Implemented in natural_sort.cpp
int32_t naturalSortIndices(
    const uint8_t* namesBuffer,
    size_t bufferCapacity,
    const int32_t* offsets,
    const int32_t* lengths,
    const uint8_t* isDirs,
    int32_t count,
    bool foldersFirst,
    bool ascending,
    int32_t* outIndices
);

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
Java_com_nexo_filemanager_nativecore_NativeCore_nativeStartDirScan(
    JNIEnv* env,
    jobject /* thiz */,
    jstring jPath,
    jboolean jIncludeHidden,
    jboolean jEagerStat
) {
    if (!jPath) return 0L;
    const char* cPath = env->GetStringUTFChars(jPath, nullptr);
    if (!cPath) return 0L;
    auto* session = nexo::NativeDirScanSession::open(
        cPath,
        jIncludeHidden == JNI_TRUE,
        jEagerStat == JNI_TRUE
    );
    env->ReleaseStringUTFChars(jPath, cPath);
    if (!session) return 0L;
    return static_cast<jlong>(reinterpret_cast<intptr_t>(session));
}

JNIEXPORT jint JNICALL
Java_com_nexo_filemanager_nativecore_NativeCore_nativePollDirScanChunk(
    JNIEnv* env,
    jobject /* thiz */,
    jlong jHandle,
    jobject jDirectBuffer
) {
    if (jHandle == 0L || !jDirectBuffer) return -1;
    auto* session = reinterpret_cast<nexo::NativeDirScanSession*>(static_cast<intptr_t>(jHandle));
    auto* bufPtr = static_cast<uint8_t*>(env->GetDirectBufferAddress(jDirectBuffer));
    jlong capacity = env->GetDirectBufferCapacity(jDirectBuffer);
    if (!bufPtr || capacity < 24) return -2;
    int32_t rc = session->pollChunk(bufPtr, static_cast<int32_t>(capacity));
    if (rc == -5) return -100;
    return rc;
}

JNIEXPORT void JNICALL
Java_com_nexo_filemanager_nativecore_NativeCore_nativeCloseDirScan(
    JNIEnv* /* env */,
    jobject /* thiz */,
    jlong jHandle
) {
    if (jHandle == 0L) return;
    auto* session = reinterpret_cast<nexo::NativeDirScanSession*>(static_cast<intptr_t>(jHandle));
    delete session;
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
    uint64_t hash = nexo::computeFastXxh64(cPath, static_cast<int64_t>(jMaxBytes));
    env->ReleaseStringUTFChars(jPath, cPath);
    return static_cast<jlong>(hash);
}

JNIEXPORT jlong JNICALL
Java_com_nexo_filemanager_nativecore_NativeCore_nativeHeadTailHash64(
    JNIEnv* env,
    jobject /* thiz */,
    jstring jPath,
    jlong jSampleBytes
) {
    if (!jPath) return 0L;
    const char* cPath = env->GetStringUTFChars(jPath, nullptr);
    if (!cPath) return 0L;
    uint64_t hash = nexo::computeHeadTailHash64(cPath, static_cast<int64_t>(jSampleBytes));
    env->ReleaseStringUTFChars(jPath, cPath);
    return static_cast<jlong>(hash);
}

JNIEXPORT jlongArray JNICALL
Java_com_nexo_filemanager_nativecore_NativeCore_nativeHashBatch(
    JNIEnv* env,
    jobject /* thiz */,
    jobjectArray jPaths,
    jint jMode,
    jlong jParam,
    jint jThreads
) {
    if (!jPaths) return env->NewLongArray(0);
    const jsize count = env->GetArrayLength(jPaths);
    if (count <= 0) return env->NewLongArray(0);

    std::vector<std::string> paths;
    paths.reserve(static_cast<size_t>(count));
    for (jsize i = 0; i < count; ++i) {
        auto jItem = static_cast<jstring>(env->GetObjectArrayElement(jPaths, i));
        if (jItem) {
            const char* cItem = env->GetStringUTFChars(jItem, nullptr);
            if (cItem) {
                paths.emplace_back(cItem);
                env->ReleaseStringUTFChars(jItem, cItem);
            } else {
                paths.emplace_back();
            }
            env->DeleteLocalRef(jItem);
        } else {
            paths.emplace_back();
        }
    }

    std::vector<uint64_t> hashes;
    nexo::computeHashBatch(
        paths,
        static_cast<int32_t>(jMode),
        static_cast<int64_t>(jParam),
        static_cast<int32_t>(jThreads),
        &hashes
    );

    jlongArray out = env->NewLongArray(count);
    if (out) {
        std::vector<jlong> jHashes(static_cast<size_t>(count), 0L);
        for (jsize i = 0; i < count; ++i) {
            jHashes[static_cast<size_t>(i)] = static_cast<jlong>(hashes[static_cast<size_t>(i)]);
        }
        env->SetLongArrayRegion(out, 0, count, jHashes.data());
    }
    return out;
}

JNIEXPORT jint JNICALL
Java_com_nexo_filemanager_nativecore_NativeCore_nativeFuzzyScoreBatch(
    JNIEnv* env,
    jobject /* thiz */,
    jobject jNamesBuffer,
    jintArray jOffsets,
    jintArray jLengths,
    jobjectArray jLowerTerms,
    jintArray jOutScores
) {
    if (!jNamesBuffer || !jOffsets || !jLengths || !jLowerTerms || !jOutScores) {
        return -1;
    }
    auto* bufPtr = static_cast<const uint8_t*>(env->GetDirectBufferAddress(jNamesBuffer));
    const jlong bufCap = env->GetDirectBufferCapacity(jNamesBuffer);
    if (!bufPtr || bufCap < 0) return -2;

    const jsize count = env->GetArrayLength(jOutScores);
    if (count <= 0) return 0;
    if (env->GetArrayLength(jOffsets) < count || env->GetArrayLength(jLengths) < count) {
        return -3;
    }

    const jsize termCount = env->GetArrayLength(jLowerTerms);
    std::vector<std::vector<char32_t>> lowerTerms;
    if (termCount > 0) {
        lowerTerms.reserve(static_cast<size_t>(termCount));
        for (jsize t = 0; t < termCount; ++t) {
            auto jTerm = static_cast<jstring>(env->GetObjectArrayElement(jLowerTerms, t));
            if (jTerm) {
                const jsize u16Len = env->GetStringLength(jTerm);
                if (u16Len > 0) {
                    const jchar* u16Chars = env->GetStringChars(jTerm, nullptr);
                    if (u16Chars) {
                        std::vector<char32_t> termCp;
                        nexo::decodeUtf16ToCodePoints(
                            reinterpret_cast<const uint16_t*>(u16Chars),
                            static_cast<size_t>(u16Len),
                            termCp
                        );
                        env->ReleaseStringChars(jTerm, u16Chars);
                        if (!termCp.empty()) {
                            lowerTerms.push_back(std::move(termCp));
                        }
                    }
                }
                env->DeleteLocalRef(jTerm);
            }
        }
    }

    jint* offsets = env->GetIntArrayElements(jOffsets, nullptr);
    jint* lengths = env->GetIntArrayElements(jLengths, nullptr);
    jint* outScores = env->GetIntArrayElements(jOutScores, nullptr);
    if (!offsets || !lengths || !outScores) {
        if (offsets) env->ReleaseIntArrayElements(jOffsets, offsets, JNI_ABORT);
        if (lengths) env->ReleaseIntArrayElements(jLengths, lengths, JNI_ABORT);
        if (outScores) env->ReleaseIntArrayElements(jOutScores, outScores, JNI_ABORT);
        return -4;
    }

    const int32_t rc = nexo::fuzzyScoreBatch(
        bufPtr,
        static_cast<size_t>(bufCap),
        reinterpret_cast<const int32_t*>(offsets),
        reinterpret_cast<const int32_t*>(lengths),
        static_cast<int32_t>(count),
        lowerTerms,
        reinterpret_cast<int32_t*>(outScores)
    );

    env->ReleaseIntArrayElements(jOffsets, offsets, JNI_ABORT);
    env->ReleaseIntArrayElements(jLengths, lengths, JNI_ABORT);
    env->ReleaseIntArrayElements(jOutScores, outScores, rc >= 0 ? 0 : JNI_ABORT);
    return static_cast<jint>(rc);
}

JNIEXPORT jboolean JNICALL
Java_com_nexo_filemanager_nativecore_NativeCore_nativeIsLikelyBinary(
    JNIEnv* env,
    jobject /* thiz */,
    jstring jPath,
    jint jProbeBytes
) {
    if (!jPath) return JNI_FALSE;
    const char* cPath = env->GetStringUTFChars(jPath, nullptr);
    if (!cPath) return JNI_FALSE;
    bool bin = nexo::isLikelyBinaryFile(cPath, static_cast<int32_t>(jProbeBytes));
    env->ReleaseStringUTFChars(jPath, cPath);
    return bin ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jlongArray JNICALL
Java_com_nexo_filemanager_nativecore_NativeCore_nativeComputeRecursiveStats(
    JNIEnv* env,
    jobject /* thiz */,
    jstring jPath,
    jboolean jIncludeHidden
) {
    jlong values[3] = {0L, 0L, 0L};
    if (jPath) {
        const char* cPath = env->GetStringUTFChars(jPath, nullptr);
        if (cPath) {
            int64_t totalBytes = 0, fileCount = 0, dirCount = 0;
            nexo::computeRecursiveStats(
                cPath,
                jIncludeHidden == JNI_TRUE,
                &totalBytes,
                &fileCount,
                &dirCount
            );
            values[0] = static_cast<jlong>(totalBytes);
            values[1] = static_cast<jlong>(fileCount);
            values[2] = static_cast<jlong>(dirCount);
            env->ReleaseStringUTFChars(jPath, cPath);
        }
    }
    jlongArray out = env->NewLongArray(3);
    if (out) {
        env->SetLongArrayRegion(out, 0, 3, values);
    }
    return out;
}

JNIEXPORT jint JNICALL
Java_com_nexo_filemanager_nativecore_NativeCore_nativeGetPosixMode(
    JNIEnv* env,
    jobject /* thiz */,
    jstring jPath
) {
    if (!jPath) return -1;
    const char* cPath = env->GetStringUTFChars(jPath, nullptr);
    if (!cPath) return -1;
    int32_t mode = nexo::getPosixMode(cPath);
    env->ReleaseStringUTFChars(jPath, cPath);
    return static_cast<jint>(mode);
}

JNIEXPORT jlong JNICALL
Java_com_nexo_filemanager_nativecore_NativeCore_nativeStartBatchStats(
    JNIEnv* env,
    jobject /* thiz */,
    jobjectArray jPaths,
    jboolean jIncludeHidden
) {
    if (!jPaths) return 0L;
    const jsize count = env->GetArrayLength(jPaths);
    if (count <= 0) return 0L;

    std::vector<std::string> paths;
    paths.reserve(static_cast<size_t>(count));
    for (jsize i = 0; i < count; ++i) {
        auto jItem = static_cast<jstring>(env->GetObjectArrayElement(jPaths, i));
        if (jItem) {
            const char* cItem = env->GetStringUTFChars(jItem, nullptr);
            if (cItem) {
                paths.emplace_back(cItem);
                env->ReleaseStringUTFChars(jItem, cItem);
            }
            env->DeleteLocalRef(jItem);
        }
    }
    if (paths.empty()) return 0L;
    auto* session = new nexo::NativeBatchStatsSession(
        std::move(paths),
        jIncludeHidden == JNI_TRUE
    );
    return reinterpret_cast<jlong>(session);
}

JNIEXPORT jint JNICALL
Java_com_nexo_filemanager_nativecore_NativeCore_nativePollBatchStats(
    JNIEnv* env,
    jobject /* thiz */,
    jlong jHandle,
    jlongArray jOutStats
) {
    if (jHandle == 0L || !jOutStats || env->GetArrayLength(jOutStats) < 3) return -1;
    auto* session = reinterpret_cast<nexo::NativeBatchStatsSession*>(jHandle);
    int64_t totalBytes = 0;
    int64_t fileCount = 0;
    int64_t dirCount = 0;
    const bool done = session->poll(&totalBytes, &fileCount, &dirCount);
    jlong values[3] = {
        static_cast<jlong>(totalBytes),
        static_cast<jlong>(fileCount),
        static_cast<jlong>(dirCount)
    };
    env->SetLongArrayRegion(jOutStats, 0, 3, values);
    return done ? 1 : 0;
}

JNIEXPORT void JNICALL
Java_com_nexo_filemanager_nativecore_NativeCore_nativeCancelBatchStats(
    JNIEnv* /* env */,
    jobject /* thiz */,
    jlong jHandle
) {
    if (jHandle == 0L) return;
    auto* session = reinterpret_cast<nexo::NativeBatchStatsSession*>(jHandle);
    session->cancel();
}

JNIEXPORT void JNICALL
Java_com_nexo_filemanager_nativecore_NativeCore_nativeCloseBatchStats(
    JNIEnv* /* env */,
    jobject /* thiz */,
    jlong jHandle
) {
    if (jHandle == 0L) return;
    auto* session = reinterpret_cast<nexo::NativeBatchStatsSession*>(jHandle);
    session->cancel();
    session->join();
    delete session;
}

JNIEXPORT jint JNICALL
Java_com_nexo_filemanager_nativecore_NativeCore_nativeNaturalSortIndices(
    JNIEnv* env,
    jobject /* thiz */,
    jobject jNamesBuffer,
    jintArray jOffsets,
    jintArray jLengths,
    jbooleanArray jIsDirs,
    jboolean jFoldersFirst,
    jboolean jAscending,
    jintArray jOutIndices
) {
    if (!jNamesBuffer || !jOffsets || !jLengths || !jIsDirs || !jOutIndices) return -1;
    auto* bufPtr = static_cast<const uint8_t*>(env->GetDirectBufferAddress(jNamesBuffer));
    const jlong bufCap = env->GetDirectBufferCapacity(jNamesBuffer);
    if (!bufPtr || bufCap < 0) return -2;

    const jsize count = env->GetArrayLength(jOutIndices);
    if (count <= 0) return 0;
    if (env->GetArrayLength(jOffsets) < count ||
        env->GetArrayLength(jLengths) < count ||
        env->GetArrayLength(jIsDirs) < count) {
        return -3;
    }

    jint* offsets = env->GetIntArrayElements(jOffsets, nullptr);
    jint* lengths = env->GetIntArrayElements(jLengths, nullptr);
    jboolean* isDirs = env->GetBooleanArrayElements(jIsDirs, nullptr);
    jint* outIndices = env->GetIntArrayElements(jOutIndices, nullptr);
    if (!offsets || !lengths || !isDirs || !outIndices) {
        if (offsets) env->ReleaseIntArrayElements(jOffsets, offsets, JNI_ABORT);
        if (lengths) env->ReleaseIntArrayElements(jLengths, lengths, JNI_ABORT);
        if (isDirs) env->ReleaseBooleanArrayElements(jIsDirs, isDirs, JNI_ABORT);
        if (outIndices) env->ReleaseIntArrayElements(jOutIndices, outIndices, JNI_ABORT);
        return -4;
    }

    const int32_t rc = nexo::naturalSortIndices(
        bufPtr,
        static_cast<size_t>(bufCap),
        reinterpret_cast<const int32_t*>(offsets),
        reinterpret_cast<const int32_t*>(lengths),
        reinterpret_cast<const uint8_t*>(isDirs),
        static_cast<int32_t>(count),
        jFoldersFirst == JNI_TRUE,
        jAscending == JNI_TRUE,
        reinterpret_cast<int32_t*>(outIndices)
    );

    env->ReleaseIntArrayElements(jOffsets, offsets, JNI_ABORT);
    env->ReleaseIntArrayElements(jLengths, lengths, JNI_ABORT);
    env->ReleaseBooleanArrayElements(jIsDirs, isDirs, JNI_ABORT);
    env->ReleaseIntArrayElements(jOutIndices, outIndices, rc == 0 ? 0 : JNI_ABORT);
    return static_cast<jint>(rc);
}

} // extern "C"
