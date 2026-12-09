#!/usr/bin/env bash
set -euo pipefail

# Rebuild only the ARM64 JNI implementation; keep the exact release's Java classes
# and ONNX Runtime binaries. API 27 is required to compile Sherpa's NNAPI branch.
out=$(realpath -m "${1:?Usage: build-sherpa-nnapi.sh ivy-repository}")
ndk=${ANDROID_NDK_HOME:?Set ANDROID_NDK_HOME to Android NDK r27d}
script_dir=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
work=$(mktemp -d)
trap 'rm -rf -- "$work"' EXIT
cd "$work"

download() {
  local file=$1 digest=$2 url=$3
  curl --fail --location --retry 3 --connect-timeout 20 --max-time 300 "$url" -o "$file"
  printf '%s  %s\n' "$digest" "$file" | sha256sum --check
}
download source.tgz 40e2ded061e16eda9750a49d1dee78ba308d5c37fc544108d8a660611d3b4c8d \
  https://codeload.github.com/k2-fsa/sherpa-onnx/tar.gz/refs/tags/v2.0.3
download stock.aar 4c766e2e74c9d33d595338c21fe3b305c73ba45d47e96a235675c33142a2ec50 \
  https://github.com/k2-fsa/sherpa-onnx/releases/download/v2.0.3/sherpa-onnx-2.0.3.aar
download ort.zip 01518867f78241138b6aa25925802e843a4fa9085af8d303d49e35bbb52aff4d \
  https://github.com/csukuangfj/onnxruntime-libs/releases/download/v1.28.2/onnxruntime-android-1.28.2.zip
tar -xf source.tgz
patch --batch -d sherpa-onnx-2.0.3 -p1 < "$script_dir/patches/sherpa-whisper-nnapi.patch"
unzip -q ort.zip 'headers/*' -d ort
mkdir ort-lib
unzip -p stock.aar jni/arm64-v8a/libonnxruntime.so > ort-lib/libonnxruntime.so
export SHERPA_ONNXRUNTIME_LIB_DIR="$work/ort-lib"
export SHERPA_ONNXRUNTIME_INCLUDE_DIR="$work/ort/headers"
# Download the exact dependencies declared in the verified source. Use codeload
# directly to avoid redirects from github.com/archive; preserve upstream hashes.
while IFS=$'\t' read -r file digest url; do
  download "sherpa-onnx-2.0.3/$file" "$digest" "$url"
done < <(python3 - <<'PY'
from pathlib import Path
import re
names = ('json', 'kaldi-native-io', 'kaldi-native-fbank', 'kaldi-decoder',
         'kaldi-hmm-gmm', 'kaldifst', 'kissfft', 'openfst', 'simple-sentencepiece', 'utf8proc')
for name in names:
    source = (Path('sherpa-onnx-2.0.3/cmake') / f'{name}.cmake').read_text()
    repo, ref = re.search(r'https://github\.com/([^/]+/[^/]+)/archive/([^"]+)', source).groups()
    extension = 'zip' if ref.endswith('.zip') else 'tar.gz'
    ref = ref.removesuffix('.' + extension)
    digest = re.search(r'SHA256=([0-9a-f]{64})', source).group(1)
    file = re.search(r'\$\{CMAKE_SOURCE_DIR\}/([^\s]+)', source).group(1)
    print(file, digest, f'https://codeload.github.com/{repo}/{extension}/{ref}', sep='\t')
PY
)
cmake -S sherpa-onnx-2.0.3 -B arm64 -G Ninja \
  -DCMAKE_TOOLCHAIN_FILE="$ndk/build/cmake/android.toolchain.cmake" \
  -DANDROID_ABI=arm64-v8a -DANDROID_PLATFORM=android-27 -DCMAKE_BUILD_TYPE=Release \
  -DBUILD_SHARED_LIBS=ON -DSHERPA_ONNX_ENABLE_JNI=ON -DSHERPA_ONNX_ENABLE_PYTHON=OFF \
  -DSHERPA_ONNX_ENABLE_TESTS=OFF -DSHERPA_ONNX_ENABLE_CHECK=OFF -DSHERPA_ONNX_ENABLE_PORTAUDIO=OFF \
  -DSHERPA_ONNX_ENABLE_BINARY=OFF -DSHERPA_ONNX_ENABLE_C_API=OFF -DSHERPA_ONNX_ENABLE_WEBSOCKET=OFF \
  -DSHERPA_ONNX_ENABLE_TTS=OFF -DSHERPA_ONNX_ENABLE_SPEAKER_DIARIZATION=OFF \
  -DSHERPA_ONNX_LINK_LIBSTDCPP_STATICALLY=OFF
cmake --build arm64 --target sherpa-onnx-jni --parallel "${JOBS:-4}"
jni=$(find arm64 -type f -name libsherpa-onnx-jni.so -print -quit)
test -n "$jni"
"$ndk/toolchains/llvm/prebuilt/linux-x86_64/bin/llvm-strip" --strip-unneeded "$jni"
mkdir -p "$out/v2.0.3"
python3 - "$jni" "$out" <<'PY'
import hashlib
import pathlib
import re
import struct
import subprocess
import sys
import zipfile

jni, repo = map(pathlib.Path, sys.argv[1:])
out = repo / 'v2.0.3' / 'sherpa-onnx-2.0.3.aar'
name = 'jni/arm64-v8a/libsherpa-onnx-jni.so'
payload = jni.read_bytes()
if not payload.startswith(b'\x7fELF\x02\x01') or struct.unpack_from('<H', payload, 18)[0] != 183:
    raise SystemExit('Expected an ARM64 Android library')
if (b'OrtSessionOptionsAppendExecutionProvider_Nnapi' not in payload
        or b'Use nnapi' not in payload
        or b'Java_com_k2fsa_sherpa_onnx_TonSentenceNnapi_take' not in payload
        or b'Java_com_k2fsa_sherpa_onnx_TonSentenceNnapi_setFp16' not in payload):
    raise SystemExit('Sherpa JNI was built without NNAPI')

prefix = rb'Java_com_k2fsa_sherpa_onnx_(?:OfflineRecognizer|OnlineRecognizer|OfflineStream|OnlineStream)_[a-zA-Z0-9_]+'
with zipfile.ZipFile('stock.aar') as stock:
    original = stock.read(name)
    if not set(re.findall(prefix, original)) <= set(re.findall(prefix, payload)):
        raise SystemExit('Rebuilt JNI is missing recognition bindings')
    pathlib.Path('old.so').write_bytes(original)
    def needed(file):
        return set(re.findall(rb'\(NEEDED\).*?\[([^\]]+)\]',
                   subprocess.check_output(['readelf', '-d', str(file)])))
    if needed(jni) - needed('old.so'):
        raise SystemExit('Rebuilt JNI requires an additional shared library')
    with zipfile.ZipFile(out, 'w') as archive:
        for info in stock.infolist():
            archive.writestr(info, payload if info.filename == name else stock.read(info))
digest = hashlib.file_digest(out.open('rb'), 'sha256').hexdigest()
(repo / 'sherpa-nnapi.sha256').write_text(digest + '\n', encoding='ascii')
print(f'{digest}  {out}')
PY
