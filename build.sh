#!/data/data/com.termux/files/usr/bin/bash
set -euo pipefail

# ============ 可覆盖的默认配置 ============
ANDROID_JAR="${ANDROID_JAR:-$HOME/android-34.jar}"
D8_JAR="${D8_JAR:-$PREFIX/share/java/d8.jar}"
KEYSTORE="${KEYSTORE:-$HOME/.android/debug.keystore}"

MANIFEST="AndroidManifest.xml"
SRC="src"
RES="res"
OUT="build"
MIN_SDK=23
TARGET_SDK=33
APP="app"

# ============ 前置检查 ============
if [ ! -f "$ANDROID_JAR" ]; then
  echo "ERROR: android.jar 不存在: $ANDROID_JAR"
  echo ""
  echo "下载一份："
  echo "  wget https://github.com/Sable/android-platforms/raw/master/android-34/android.jar -O $HOME/android-34.jar"
  exit 1
fi

if [ ! -f "$KEYSTORE" ]; then
  echo "ERROR: 调试密钥不存在: $KEYSTORE"
  echo ""
  echo "生成一个（只需一次）："
  echo "  mkdir -p ~/.android && keytool -genkeypair \\"
  echo "    -keystore ~/.android/debug.keystore \\"
  echo "    -storepass android -keypass android \\"
  echo "    -alias androiddebugkey \\"
  echo "    -keyalg RSA -keysize 2048 -validity 10000 \\"
  echo "    -dname 'CN=Android Debug,O=Android,C=US'"
  exit 1
fi

rm -rf "$OUT"
mkdir -p "$OUT"/{gen,classes,dex}

VERSION_CODE=$(grep -oP 'android:versionCode="\K[0-9]+' "$MANIFEST")
VERSION_NAME=$(grep -oP 'android:versionName="\K[^"]+' "$MANIFEST")
echo "Version: $VERSION_NAME ($VERSION_CODE)"

# ============ [1/7] 编译资源（有 res 才做）============
if [ -d "$RES" ]; then
  echo "[1/7] aapt2 compile"
  aapt2 compile --dir "$RES" -o "$OUT/res.zip"
else
  echo "[1/7] aapt2 compile (skipped, 无 res/ 目录)"
fi

# ============ [2/7] 链接资源 + 生成 R.java ============
echo "[2/7] aapt2 link"
if [ -f "$OUT/res.zip" ]; then
  aapt2 link -I "$ANDROID_JAR" --manifest "$MANIFEST" \
    --min-sdk-version $MIN_SDK --target-sdk-version $TARGET_SDK \
    --version-code "$VERSION_CODE" --version-name "$VERSION_NAME" \
    --java "$OUT/gen" -o "$OUT/unsigned.apk" "$OUT/res.zip"
else
  aapt2 link -I "$ANDROID_JAR" --manifest "$MANIFEST" \
    --min-sdk-version $MIN_SDK --target-sdk-version $TARGET_SDK \
    --version-code "$VERSION_CODE" --version-name "$VERSION_NAME" \
    --java "$OUT/gen" -o "$OUT/unsigned.apk"
fi

# ============ [3/7] javac ============
echo "[3/7] javac"
javac -source 8 -target 8 -nowarn \
  -bootclasspath "$ANDROID_JAR" -classpath "$ANDROID_JAR" \
  -d "$OUT/classes" \
  $(find "$SRC" "$OUT/gen" -name '*.java')

# ============ [4/7] d8 → classes.dex ============
echo "[4/7] d8"
if command -v d8 >/dev/null 2>&1; then
  d8 --release --min-api $MIN_SDK --lib "$ANDROID_JAR" \
     --output "$OUT/dex" $(find "$OUT/classes" -name '*.class')
else
  java -cp "$D8_JAR" com.android.tools.r8.D8 \
    --release --min-api $MIN_SDK --lib "$ANDROID_JAR" \
    --output "$OUT/dex" $(find "$OUT/classes" -name '*.class')
fi

# ============ [5/7] 注入 classes.dex ============
echo "[5/7] inject dex"
python3 - "$OUT/unsigned.apk" "$OUT/dex/classes.dex" <<'PY'
import sys, zipfile
with zipfile.ZipFile(sys.argv[1], 'a') as z:
    z.write(sys.argv[2], 'classes.dex')
PY

# ============ [6/7] zipalign ============
echo "[6/7] zipalign"
zipalign -p -f 4 "$OUT/unsigned.apk" "$OUT/aligned.apk"

# ============ [7/7] apksigner ============
echo "[7/7] apksigner"
apksigner sign --ks "$KEYSTORE" \
  --ks-pass pass:android --key-pass pass:android \
  --out "$OUT/$APP.apk" "$OUT/aligned.apk"
apksigner verify "$OUT/$APP.apk"

echo ""
echo "✔ done: $OUT/$APP.apk"
ls -lh "$OUT/$APP.apk"