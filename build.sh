set -e
mkdir -p www && cp index.html www/
npm init -y
npm i @capacitor/core@7.0.0 @capacitor/cli@7.0.0 @capacitor/android@7.0.0
npx cap init "Editor TikTok" pt.editor.tiktok --web-dir www
npx cap add android
cp *.java android/app/src/main/java/pt/editor/tiktok/
python3 - <<'PY'
p='android/app/src/main/AndroidManifest.xml';s=open(p).read()
perm=''.join(f'<uses-permission android:name="android.permission.{x}"/>' for x in ['FOREGROUND_SERVICE','FOREGROUND_SERVICE_DATA_SYNC','FOREGROUND_SERVICE_MEDIA_PROCESSING','POST_NOTIFICATIONS'])
s=s.replace('<application',perm+'<application',1).replace('</application>','<service android:name=".ExportService" android:exported="false" android:foregroundServiceType="dataSync|mediaProcessing"/></application>')
open(p,'w').write(s)
PY
cat >> android/app/build.gradle <<'G'
dependencies { implementation "androidx.media3:media3-transformer:1.5.1"; implementation "androidx.media3:media3-effect:1.5.1"; implementation "androidx.media3:media3-common:1.5.1" }
G
cd android && chmod +x gradlew && ./gradlew assembleDebug
