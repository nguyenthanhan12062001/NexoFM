#include <cstdint>
#include <cstring>
#include <dirent.h>
#include <fcntl.h>
#include <sys/stat.h>

namespace nexo {

namespace {
inline void writeInt32(uint8_t* dst, int32_t v) {
    std::memcpy(dst, &v, sizeof(v));
}

inline void writeInt64(uint8_t* dst, int64_t v) {
    std::memcpy(dst, &v, sizeof(v));
}

inline int64_t statMtimeMillis(const struct stat& st) {
    return static_cast<int64_t>(st.st_mtim.tv_sec) * 1000LL +
           static_cast<int64_t>(st.st_mtim.tv_nsec) / 1000000LL;
}
} // namespace

/**
 * Packed binary record format in DirectByteBuffer (little-endian):
 * [4 bytes] int32 record_count (written at offset 0)
 * Followed by records:
 *   [1 byte]  flags (bit 0 = isDirectory, bit 1 = isHidden, bit 2 = hasStat)
 *   [8 bytes] int64 size
 *   [8 bytes] int64 mtimeMillis
 *   [2 bytes] uint16 nameLengthBytes
 *   [N bytes] UTF-8 filename
 *
 * Returns:
 *   0  on success
 *  -1  if opendir failed
 *  -5  if bufferCapacity was insufficient (caller may retry with larger buffer)
 */
int scanDirectoryChunked(
    const char* dirPath,
    bool includeHidden,
    bool eagerStat,
    uint8_t* outBuffer,
    int32_t bufferCapacity,
    int32_t* outWrittenBytes,
    int32_t* outEntryCount
) {
    DIR* dir = opendir(dirPath);
    if (!dir) return -1;

    const int dfd = dirfd(dir);
    int32_t offset = 4; // reserve 4 bytes for entry count
    int32_t count = 0;

    struct dirent* entry;
    while ((entry = readdir(dir)) != nullptr) {
        const char* name = entry->d_name;
        if (name[0] == '.' && (name[1] == '\0' || (name[1] == '.' && name[2] == '\0'))) {
            continue;
        }
        bool isHidden = (name[0] == '.');
        if (!includeHidden && isHidden) {
            continue;
        }

        size_t nameLen = std::strlen(name);
        if (nameLen > 4096) continue;
        int32_t recordSize = 1 + 8 + 8 + 2 + static_cast<int32_t>(nameLen);
        if (offset + recordSize > bufferCapacity) {
            closedir(dir);
            return -5;
        }

        bool isDir = (entry->d_type == DT_DIR);
        bool hasStat = false;
        int64_t size = 0;
        int64_t mtimeMillis = 0;

        if (eagerStat || entry->d_type == DT_UNKNOWN || entry->d_type == DT_LNK) {
            struct stat st {};
            if (dfd >= 0 && fstatat(dfd, name, &st, AT_SYMLINK_NOFOLLOW) == 0) {
                isDir = S_ISDIR(st.st_mode);
                size = isDir ? 0 : static_cast<int64_t>(st.st_size);
                mtimeMillis = statMtimeMillis(st);
                hasStat = true;
            }
        }

        uint8_t flags = 0;
        if (isDir) flags |= 0x01;
        if (isHidden) flags |= 0x02;
        if (hasStat) flags |= 0x04;

        outBuffer[offset] = flags;
        writeInt64(outBuffer + offset + 1, size);
        writeInt64(outBuffer + offset + 9, mtimeMillis);
        uint16_t len16 = static_cast<uint16_t>(nameLen);
        std::memcpy(outBuffer + offset + 17, &len16, sizeof(len16));
        std::memcpy(outBuffer + offset + 19, name, nameLen);

        offset += recordSize;
        count++;
    }

    closedir(dir);
    writeInt32(outBuffer, count);
    *outWrittenBytes = offset;
    *outEntryCount = count;
    return 0;
}

} // namespace nexo
