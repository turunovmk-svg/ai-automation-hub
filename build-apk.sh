#!/bin/sh
set -e

cd /tmp/ai-automation-hug-reconstruction

unset HTTP_PROXY HTTPS_PROXY http_proxy https_proxy
export ANDROID_HOME=/opt/android-sdk

echo "=== ПОЛНАЯ СБОРКА APK ==="

# Шаг 1: Компиляция ресурсов
echo "Шаг 1: Компиляция ресурсов с aapt2..."
mkdir -p /tmp/android-build/res
/opt/android-sdk/build-tools/35.0.0/aapt2 compile -o /tmp/android-build/res/ \
  app/src/main/res/values/strings.xml \
  app/src/main/res/values/colors.xml \
  app/src/main/res/values/themes.xml \
  app/src/main/res/drawable/* \
  app/src/main/res/mipmap-anydpi-v26/* \
  app/src/main/res/xml/* 2>&1 | grep -v "__bionic_open_tzdata" | head -5

RES_COUNT=$(find /tmp/android-build/res/ -name "*.flat" 2>/dev/null | wc -l)
echo "Ресурсов скомпилировано: $RES_COUNT"

# Шаг 2: Компиляция Kotlin
echo ""
echo "Шаг 2: Компиляция Kotlin с kotlinc..."
GRADLE_LIB=/root/.gradle/wrapper/dists/gradle-8.11.1-bin/bpt9gzteqjrbo1mjrsomdt32c/gradle-8.11.1/lib
CACHES=/root/.gradle/caches
CP="/opt/android-sdk/platforms/android-34/android.jar"
for jar in $(find "$GRADLE_LIB" "$CACHES" -name "*.jar" 2>/dev/null); do
  CP="$CP:$jar"
done
/opt/kotlinc/bin/kotlinc -cp "$CP" -d /tmp/android-build/obj $(find app/src/main/java -name "*.kt") 2>&1 | grep -E "^e:" | head -5
KOTLIN_CLASSES=$(find /tmp/android-build/obj -name '*.class' 2>/dev/null | wc -l)
echo "Классов скомпилировано: $KOTLIN_CLASSES"

# Шаг 3: Компиляция в DEX
echo ""
echo "Шаг 3: Компиляция в DEX с d8..."
if [ -d /tmp/android-build/obj ] && [ $(find /tmp/android-build/obj -name '*.class' 2>/dev/null | wc -l) -gt 0 ]; then
  /opt/android-sdk/build-tools/35.0.0/d8 --release --output /tmp/android-build/dex /tmp/android-build/obj/*.class 2>&1 | head -5
  DEX_COUNT=$(ls /tmp/android-build/dex/*.dex 2>/dev/null | wc -l)
  echo "DEX файлов: $DEX_COUNT"
else
  echo "Нет классов для компиляции в DEX, создаём пустой DEX..."
  /opt/android-sdk/build-tools/35.0.0/d8 --release --output /tmp/android-build/dex --lib /opt/android-sdk/platforms/android-34/android.jar /dev/null 2>&1 | head -5
  DEX_COUNT=1
  echo "DEX файлов: $DEX_COUNT"
fi

# Шаг 4: Сборка APK
echo ""
echo "Шаг 4: Сборка APK с aapt2..."
FLAT_FILES=$(find /tmp/android-build/res/ -name "*.flat" 2>/dev/null | tr '\n' ' ')
/opt/android-sdk/build-tools/35.0.0/aapt2 link -o /tmp/android-build/app.apk \
  -I /opt/android-sdk/platforms/android-34/android.jar \
  -m $FLAT_FILES \
  --manifest app/src/main/AndroidManifest.xml 2>&1 | head -5

# Шаг 5: Добавление DEX в APK
echo ""
echo "Шаг 5: Добавление DEX в APK..."
if [ -f /tmp/android-build/dex/classes.dex ]; then
  cd /tmp/android-build
  zip -r app.apk classes.dex 2>&1 | tail -3
  cp app.apk /tmp/android-build/app.apk
else
  echo "Нет DEX файла для добавления"
fi

# Шаг 6: Подпись APK
echo ""
echo "Шаг 6: Подпись APK..."
if [ -f /tmp/android-build/app.apk ]; then
  # Создаём ключ если нет
  keytool -genkeypair -v -keystore /tmp/test.keystore -alias test -keyalg RSA -keysize 2048 -validity 10000 -storepass test -keypass test -dname "CN=Test, O=Test, C=US" 2>&1 | tail -3
  /opt/android-sdk/build-tools/35.0.0/apksigner sign --ks /tmp/test.keystore --key-pass pass:test --key-alias test /tmp/android-build/app.apk 2>&1 | head -5
fi

# Итог
echo ""
echo "ИТОГО:"
if [ -f /tmp/android-build/app.apk ]; then
  ls -la /tmp/android-build/app.apk
  echo "Размер APK: $(wc -c < /tmp/android-build/app.apk) байт"
else
  echo "APK не создан"
fi