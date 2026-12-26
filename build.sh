set -e
: "${ANDROID_JAR:?ANDROID_JAR=/path/android-34/android.jar}"
: "${KEYSTORE:?KEYSTORE=/path/to/keystore}"
: "${KEYSTORE_PASS:?KEYSTORE_PASS=password}"
rm -rf out && mkdir -p out/gen out/cls out/aar out/apk/lib
unzip -q localrepo/tr/motor/tun2socks/1.0.4/tun2socks-1.0.4.aar -d out/aar
sed 's/<manifest /<manifest package="tr.goodbyedpi.app" /' app/src/main/AndroidManifest.xml > out/AndroidManifest.xml
aapt2 compile --dir app/src/main/res -o out/res.zip
aapt2 link -I "$ANDROID_JAR" --manifest out/AndroidManifest.xml --java out/gen --min-sdk-version 21 --target-sdk-version 34 --version-code 2 --version-name 1.0.1-beta -o out/unsigned.apk out/res.zip
javac -Xlint:-options --release 8 -encoding utf-8 -cp "$ANDROID_JAR:out/aar/classes.jar" -d out/cls $(find app/src/main/java out/gen -name '*.java' ! -path 'app/src/main/java/engine/*')
dalvik-exchange --dex --min-sdk-version=21 --output=out/apk/classes.dex out/cls out/aar/classes.jar
cp -r out/aar/jni/. out/apk/lib/
(cd out/apk && zip -qr ../unsigned.apk classes.dex lib)
zipalign -f -p 4 out/unsigned.apk out/aligned.apk
apksigner sign --ks "$KEYSTORE" --ks-pass env:KEYSTORE_PASS --min-sdk-version 21 --out out/GoodbyeDPI-TR-1.0.1-beta.apk out/aligned.apk
apksigner verify out/GoodbyeDPI-TR-1.0.1-beta.apk
