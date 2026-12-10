#!/usr/bin/env bash
set -euo pipefail

# Cross-compiles PHP 8.x (php-cgi SAPI) + static OpenSSL, SQLite3, PDO_SQLITE, and zlib
# for Android arm64-v8a and armeabi-v7a using the Android NDK.
# Outputs executable PIE binaries named `libphp_cgi.so` into app/src/main/jniLibs/<abi>/
# so Android PackageManager extracts them into nativeLibraryDir (W^X safe for targetSdk 36).

PHP_VERSION="${PHP_VERSION:-8.3.17}"
OPENSSL_VERSION="${OPENSSL_VERSION:-3.3.2}"
SQLITE_AUTOCONF_VERSION="${SQLITE_AUTOCONF_VERSION:-3470200}"
ZLIB_VERSION="${ZLIB_VERSION:-1.3.1}"
ANDROID_API="${ANDROID_API:-26}"

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
OUT_JNILIBS="${ROOT_DIR}/app/src/main/jniLibs"
STAMP_FILE="${ROOT_DIR}/app/php-runtime.stamp"
WORK_DIR="${WORK_DIR:-${RUNNER_TEMP:-/tmp}/nexo-php-build}"
SRC_DIR="${WORK_DIR}/src"

NDK_HOME="${ANDROID_NDK_ROOT:-${ANDROID_NDK_HOME:-}}"
if [[ -z "${NDK_HOME}" ]]; then
  SDK_HOME="${ANDROID_SDK_ROOT:-${ANDROID_HOME:-}}"
  if [[ -n "${SDK_HOME}" && -d "${SDK_HOME}/ndk" ]]; then
    NDK_HOME="$(find "${SDK_HOME}/ndk" -mindepth 1 -maxdepth 1 -type d | sort -V | tail -n 1)"
  fi
fi

if [[ -z "${NDK_HOME}" || ! -d "${NDK_HOME}" ]]; then
  echo "ERROR: Android NDK not found. Set ANDROID_NDK_ROOT or install NDK in ANDROID_SDK_ROOT." >&2
  exit 1
fi

HOST_TAG="$(uname -s | tr '[:upper:]' '[:lower:]')-$(uname -m)"
TOOLCHAIN="${NDK_HOME}/toolchains/llvm/prebuilt/${HOST_TAG}"
if [[ ! -d "${TOOLCHAIN}" ]]; then
  TOOLCHAIN="$(find "${NDK_HOME}/toolchains/llvm/prebuilt" -mindepth 1 -maxdepth 1 -type d | head -n 1)"
fi

NCPU="$(nproc 2>/dev/null || echo 4)"
mkdir -p "${SRC_DIR}" "${OUT_JNILIBS}"

download_and_extract() {
  local name="$1"
  local url="$2"
  local archive="${SRC_DIR}/${name}.tar.gz"
  local target_dir="${SRC_DIR}/${name}"
  if [[ ! -d "${target_dir}" ]]; then
    echo "==> Downloading ${url}"
    curl -fsSL --retry 3 "${url}" -o "${archive}"
    mkdir -p "${target_dir}"
    tar -xzf "${archive}" -C "${target_dir}" --strip-components=1
  fi
}

download_and_extract "zlib-${ZLIB_VERSION}" "https://github.com/madler/zlib/releases/download/v${ZLIB_VERSION}/zlib-${ZLIB_VERSION}.tar.gz"
download_and_extract "openssl-${OPENSSL_VERSION}" "https://github.com/openssl/openssl/releases/download/openssl-${OPENSSL_VERSION}/openssl-${OPENSSL_VERSION}.tar.gz"
download_and_extract "sqlite-autoconf-${SQLITE_AUTOCONF_VERSION}" "https://www.sqlite.org/2024/sqlite-autoconf-${SQLITE_AUTOCONF_VERSION}.tar.gz"
download_and_extract "php-${PHP_VERSION}" "https://www.php.net/distributions/php-${PHP_VERSION}.tar.gz"

build_abi() {
  local abi="$1"
  local clang_triple=""
  local autoconf_host=""
  local openssl_target=""
  local extra_cflags=""

  case "${abi}" in
    arm64-v8a)
      clang_triple="aarch64-linux-android"
      autoconf_host="aarch64-linux-android"
      openssl_target="android-arm64"
      extra_cflags="-Os -fPIC"
      ;;
    armeabi-v7a)
      clang_triple="armv7a-linux-androideabi"
      autoconf_host="arm-linux-androideabi"
      openssl_target="android-arm"
      extra_cflags="-Os -fPIC -march=armv7-a -mfloat-abi=softfp -mfpu=vfpv3-d16"
      ;;
    *)
      echo "Unsupported ABI: ${abi}" >&2
      exit 1
      ;;
  esac

  local prefix="${WORK_DIR}/install/${abi}"
  local build_root="${WORK_DIR}/build/${abi}"
  rm -rf "${prefix}" "${build_root}"
  mkdir -p "${prefix}" "${build_root}"

  export PATH="${TOOLCHAIN}/bin:${PATH}"
  export ANDROID_NDK_ROOT="${NDK_HOME}"
  export CC="${TOOLCHAIN}/bin/${clang_triple}${ANDROID_API}-clang"
  export CXX="${TOOLCHAIN}/bin/${clang_triple}${ANDROID_API}-clang++"
  export AR="${TOOLCHAIN}/bin/llvm-ar"
  export AS="${CC}"
  export LD="${TOOLCHAIN}/bin/ld.lld"
  export RANLIB="${TOOLCHAIN}/bin/llvm-ranlib"
  export STRIP="${TOOLCHAIN}/bin/llvm-strip"
  export PKG_CONFIG_LIBDIR="${prefix}/lib/pkgconfig"
  export PKG_CONFIG_PATH="${prefix}/lib/pkgconfig"

  echo "==> [${abi}] Building zlib ${ZLIB_VERSION}"
  cp -a "${SRC_DIR}/zlib-${ZLIB_VERSION}" "${build_root}/zlib"
  pushd "${build_root}/zlib" >/dev/null
  CFLAGS="${extra_cflags}" CHOST="${autoconf_host}" ./configure --prefix="${prefix}" --static
  make -j"${NCPU}"
  make install
  popd >/dev/null

  echo "==> [${abi}] Building OpenSSL ${OPENSSL_VERSION}"
  cp -a "${SRC_DIR}/openssl-${OPENSSL_VERSION}" "${build_root}/openssl"
  pushd "${build_root}/openssl" >/dev/null
  ./Configure "${openssl_target}" \
    -D__ANDROID_API__="${ANDROID_API}" \
    --prefix="${prefix}" \
    --openssldir="${prefix}/ssl" \
    no-shared \
    no-tests \
    no-ui-console \
    no-docs \
    -Os -fPIC
  make -j"${NCPU}" build_libs
  make install_dev
  popd >/dev/null

  echo "==> [${abi}] Building SQLite ${SQLITE_AUTOCONF_VERSION}"
  cp -a "${SRC_DIR}/sqlite-autoconf-${SQLITE_AUTOCONF_VERSION}" "${build_root}/sqlite"
  pushd "${build_root}/sqlite" >/dev/null
  CFLAGS="${extra_cflags} -DSQLITE_THREADSAFE=1 -DSQLITE_ENABLE_FTS5" \
    ./configure \
      --host="${autoconf_host}" \
      --prefix="${prefix}" \
      --enable-static \
      --disable-shared \
      --disable-readline
  make -j"${NCPU}"
  make install
  popd >/dev/null

  echo "==> [${abi}] Building PHP ${PHP_VERSION} (php-cgi SAPI)"
  cp -a "${SRC_DIR}/php-${PHP_VERSION}" "${build_root}/php"
  pushd "${build_root}/php" >/dev/null
  export ac_cv_func_getaddrinfo=yes
  export ac_cv_c_bigendian_php=no
  export ac_cv_pwrite=yes
  export ac_cv_pread=yes
  export OPENSSL_CFLAGS="-I${prefix}/include"
  export OPENSSL_LIBS="-L${prefix}/lib -lssl -lcrypto"
  export SQLITE_CFLAGS="-I${prefix}/include"
  export SQLITE_LIBS="-L${prefix}/lib -lsqlite3"
  export ZLIB_CFLAGS="-I${prefix}/include"
  export ZLIB_LIBS="-L${prefix}/lib -lz"

  CFLAGS="${extra_cflags} -I${prefix}/include" \
  CXXFLAGS="${extra_cflags} -I${prefix}/include" \
  CPPFLAGS="-I${prefix}/include" \
  LDFLAGS="-pie -L${prefix}/lib" \
  LIBS="-ldl -lm -lz" \
    ./configure \
      --host="${autoconf_host}" \
      --prefix="${prefix}" \
      --disable-all \
      --enable-cgi \
      --disable-cli \
      --disable-fpm \
      --disable-phpdbg \
      --enable-pdo \
      --with-pdo-sqlite="${prefix}" \
      --with-sqlite3="${prefix}" \
      --with-openssl="${prefix}" \
      --with-zlib="${prefix}" \
      --enable-mbstring \
      --disable-mbregex \
      --enable-session \
      --enable-ctype \
      --enable-filter \
      --enable-tokenizer \
      --enable-fileinfo \
      --enable-posix \
      --without-pear \
      --with-pic

  # Android Bionic exports __res_nsearch and __dn_skipname in libc.so without declaring
  # struct __res_state / res_n* / dn_skipname in NDK <resolv.h>, causing configure link
  # checks to define HAVE_RES_NSEARCH and HAVE_DN_SKIPNAME even though headers lack them.
  if ! "${CC}" -Werror=implicit-function-declaration -x c - -c -o /dev/null <<'EOF' 2>/dev/null
#include <netinet/in.h>
#include <arpa/nameser.h>
#include <resolv.h>
int main(void) {
  struct __res_state s;
  res_ninit(&s);
  res_nclose(&s);
  return 0;
}
EOF
  then
    echo "==> [${abi}] Disabling HAVE_RES_NSEARCH (using Bionic res_init/res_search fallback)"
    sed -i '/#define HAVE_RES_NSEARCH 1/c\/* #undef HAVE_RES_NSEARCH */' main/php_config.h
  fi

  if ! "${CC}" -Werror=implicit-function-declaration -x c - -c -o /dev/null <<'EOF' 2>/dev/null
#include <netinet/in.h>
#include <arpa/nameser.h>
#include <resolv.h>
int main(void) {
  unsigned char buf[4] = {0};
  return dn_skipname(buf, buf + 1);
}
EOF
  then
    echo "==> [${abi}] Enabling RFC-1035 dn_skipname compatibility helper in ext/standard/dns.c"
    cat >> main/php_config.h <<'EOF'
#ifndef PHP_ANDROID_NEED_DN_SKIPNAME
#define PHP_ANDROID_NEED_DN_SKIPNAME 1
#endif
EOF
  fi

  python3 - <<'PY'
from pathlib import Path

dns_path = Path("ext/standard/dns.c")
src = dns_path.read_text(encoding="utf-8")
needle = '#include "php_dns.h"'
if needle in src and "php_android_dn_skipname" not in src:
    helper = '''#include "php_dns.h"

#if defined(__ANDROID__) && defined(PHP_ANDROID_NEED_DN_SKIPNAME)
static int php_android_dn_skipname(const unsigned char *comp_dn, const unsigned char *eom) {
\tconst unsigned char *cp = comp_dn;
\twhile (cp < eom) {
\t\tunsigned char len = *cp++;
\t\tif (len == 0) {
\t\t\treturn (int)(cp - comp_dn);
\t\t}
\t\tif ((len & 0xC0) == 0xC0) {
\t\t\tif (cp >= eom) {
\t\t\t\treturn -1;
\t\t\t}
\t\t\treturn (int)(cp + 1 - comp_dn);
\t\t}
\t\tif ((len & 0xC0) != 0 || cp + len > eom) {
\t\t\treturn -1;
\t\t}
\t\tcp += len;
\t}
\treturn -1;
}
#define dn_skipname php_android_dn_skipname
#endif'''
    dns_path.write_text(src.replace(needle, helper, 1), encoding="utf-8")
PY

  # Android NDK (API 21+) removed non-POSIX getdtablesize() from <unistd.h>,
  # while ext/standard/php_fopen_wrapper.c assumes HAVE_UNISTD_H implies it.
  if ! "${CC}" -Werror=implicit-function-declaration -x c - -c -o /dev/null <<'EOF' 2>/dev/null
#include <unistd.h>
int main(void) {
  return getdtablesize();
}
EOF
  then
    echo "==> [${abi}] Replacing getdtablesize() with sysconf(_SC_OPEN_MAX) in ext/standard/php_fopen_wrapper.c"
    python3 - <<'PY'
from pathlib import Path

fopen_path = Path("ext/standard/php_fopen_wrapper.c")
src = fopen_path.read_text(encoding="utf-8")
old = "dtablesize = getdtablesize();"
new = "{ long _open_max = sysconf(_SC_OPEN_MAX); dtablesize = (_open_max > 0 && _open_max <= INT_MAX) ? (int)_open_max : INT_MAX; }"
if old in src:
    fopen_path.write_text(src.replace(old, new, 1), encoding="utf-8")
PY
  fi

  # Android NDK (API 26) lacks fopencookie (added in API 32), so PHP selects funopen().
  # Bionic's funopen() expects `fpos_t (*)(void *, fpos_t, int)`, whereas PHP 8.3 defines
  # stream_cookie_seeker(void *cookie, zend_off_t position, int whence). On 32-bit armeabi-v7a,
  # fpos_t is long while zend_off_t is int, triggering -Wincompatible-function-pointer-types.
  if grep -qE '^#define HAVE_FUNOPEN 1' main/php_config.h && ! grep -qE '^#define HAVE_FOPENCOOKIE 1' main/php_config.h; then
    echo "==> [${abi}] Aligning stream_cookie_seeker() parameter type with Bionic funopen() in main/streams/cast.c"
    python3 - <<'PY'
import re
from pathlib import Path

cast_path = Path("main/streams/cast.c")
src = cast_path.read_text(encoding="utf-8")
pattern = re.compile(
    r"(static\s+(?:fpos_t|PHP_FPOS_T)\s+stream_cookie_seeker\s*\(\s*void\s*\*\s*\w+\s*,\s*)zend_off_t(\s+\w+\s*,\s*int\s+\w+\s*\))"
)
updated, count = pattern.subn(r"\1fpos_t\2", src, count=1)
if count == 0 and not re.search(r"stream_cookie_seeker\s*\(\s*void\s*\*\s*\w+\s*,\s*fpos_t\s+", src):
    raise SystemExit("ERROR: Could not locate funopen stream_cookie_seeker signature in main/streams/cast.c")
if count > 0:
    cast_path.write_text(updated, encoding="utf-8")
PY
  fi

  make -j"${NCPU}" cgi
  "${STRIP}" --strip-unneeded sapi/cgi/php-cgi

  mkdir -p "${OUT_JNILIBS}/${abi}"
  cp sapi/cgi/php-cgi "${OUT_JNILIBS}/${abi}/libphp_cgi.so"
  chmod 0755 "${OUT_JNILIBS}/${abi}/libphp_cgi.so"
  file "${OUT_JNILIBS}/${abi}/libphp_cgi.so" || true
  ls -lh "${OUT_JNILIBS}/${abi}/libphp_cgi.so"
  popd >/dev/null
}

SCRIPT_HASH="$(sha256sum "${BASH_SOURCE[0]}" | awk '{print $1}')"
EXPECTED_STAMP="php=${PHP_VERSION};openssl=${OPENSSL_VERSION};sqlite=${SQLITE_AUTOCONF_VERSION};zlib=${ZLIB_VERSION};api=${ANDROID_API};ndk=$(basename "${NDK_HOME%/}");script=${SCRIPT_HASH}"
CURRENT_STAMP=""
if [[ -f "${STAMP_FILE}" ]]; then
  CURRENT_STAMP="$(cat "${STAMP_FILE}")"
fi

REBUILT_ANY=false
for target_abi in arm64-v8a armeabi-v7a; do
  if [[ "${FORCE_PHP_BUILD:-false}" != "true" && -x "${OUT_JNILIBS}/${target_abi}/libphp_cgi.so" && "${CURRENT_STAMP}" == "${EXPECTED_STAMP}" ]]; then
    echo "==> [${target_abi}] Up-to-date libphp_cgi.so already present, skipping rebuild."
  else
    build_abi "${target_abi}"
    REBUILT_ANY=true
  fi
done

if [[ "${REBUILT_ANY}" == "true" || "${CURRENT_STAMP}" != "${EXPECTED_STAMP}" ]]; then
  printf '%s\n' "${EXPECTED_STAMP}" > "${STAMP_FILE}"
fi

echo "==> PHP cross-compile completed successfully."
