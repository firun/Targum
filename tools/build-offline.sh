#!/bin/bash
# Checks the code only: the APK it makes has no ML Kit, so no on-device translator.
# Builds and tests without Gradle or the Android SDK, using Debian/Ubuntu packages:
#   aapt android-framework-res libandroid-23-java dalvik-exchange zipalign apksigner junit4 libandroid-json-org-java
set -euo pipefail
cd "$(dirname "$0")/.."
B=build/offline; rm -rf $B; mkdir -p $B/{stubs,gen,classes,test}
SDK=$(ls /usr/lib/android-sdk/platforms/android-23/android.jar)
FW=/usr/share/android-framework-res/framework-res.apk
JC="javac -nowarn -Xlint:-options -encoding UTF-8 -source 8 -target 8"
$JC -bootclasspath $SDK -d $B/stubs $(find tools/stubs -name '*.java')
sed 's|<manifest |<manifest package="ru.firun.targum" |' app/src/main/AndroidManifest.xml > $B/AndroidManifest.xml
aapt package -f -m -J $B/gen -M $B/AndroidManifest.xml -S app/src/main/res -I $FW \
  --custom-package ru.firun.targum --min-sdk-version 28 --target-sdk-version 33 \
  --version-code 4 --version-name 0.4 -0 arsc -F $B/raw.apk
$JC -bootclasspath $B/stubs:$SDK -d $B/classes $(find app/src/main/java $B/gen -name '*.java')
dalvik-exchange --dex --min-sdk-version=26 --output=$B/classes.dex $B/classes
(cd $B && aapt add raw.apk classes.dex >/dev/null)
zipalign -f 4 $B/raw.apk $B/aligned.apk
apksigner sign --v2-signing-enabled true --v3-signing-enabled true --ks tools/debug.keystore --ks-pass pass:android --ks-key-alias targum --out $B/targum.apk $B/aligned.apk
# Unit tests run against the real JSON library, not Android's stub.
L=/usr/share/java/junit4.jar:$(ls /usr/share/java/hamcrest*.jar | tr '\n' ':')/usr/share/java/json-android.jar
mkdir -p $B/logic
$JC -cp $L -d $B/logic app/src/main/java/ru/firun/targum/{Hebrew,NumberTemplate,Block,GoogleClient}.java
$JC -cp $L:$B/logic -d $B/test $(find app/src/test -name '*.java')
java -cp $L:$B/logic:$B/test org.junit.runner.JUnitCore ru.firun.targum.LogicTest
echo "APK: $B/targum.apk"
