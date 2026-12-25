import fs from 'node:fs';
import path from 'node:path';

const root = process.cwd();
const javaDest = path.join(root, 'android/app/src/main/java/com/mirror/teleprompter/MainActivity.java');
const javaSrc = path.join(root, 'android-overrides/MainActivity.java');
const manifestPath = path.join(root, 'android/app/src/main/AndroidManifest.xml');
const appGradlePath = path.join(root, 'android/app/build.gradle');

if (!fs.existsSync(manifestPath)) {
  console.error('Android project not initialized yet. Run: npx cap add android');
  process.exit(1);
}

// 1. Copy custom MainActivity.java
fs.mkdirSync(path.dirname(javaDest), { recursive: true });
fs.copyFileSync(javaSrc, javaDest);
console.log('Copied Sherpa-ONNX MainActivity.java');

// 2. Patch AndroidManifest.xml
let manifest = fs.readFileSync(manifestPath, 'utf8');
const permissions = [
  'android.permission.RECORD_AUDIO',
  'android.permission.MODIFY_AUDIO_SETTINGS',
  'android.permission.WAKE_LOCK'
];
for (const perm of permissions) {
  if (!manifest.includes(perm)) {
    manifest = manifest.replace(
      '<application',
      `    <uses-permission android:name="${perm}" />\n    <application`
    );
  }
}
if (!manifest.includes('android:screenOrientation')) {
  manifest = manifest.replace(
    'android:name=".MainActivity"',
    'android:name=".MainActivity"\n            android:screenOrientation="fullSensor"'
  );
}
fs.writeFileSync(manifestPath, manifest, 'utf8');
console.log('Patched AndroidManifest.xml');

// 3. Patch android/app/build.gradle to link sherpa-onnx.aar, kotlin-stdlib, ABI filters & noCompress
let gradle = fs.readFileSync(appGradlePath, 'utf8');

if (!gradle.includes('sherpa-onnx.aar')) {
  gradle = gradle.replace(
    'dependencies {',
    `dependencies {\n    implementation files('libs/sherpa-onnx.aar')\n    implementation 'org.jetbrains.kotlin:kotlin-stdlib:1.9.24'`
  );
}

if (!gradle.includes('abiFilters')) {
  gradle = gradle.replace(
    'defaultConfig {',
    `defaultConfig {\n        ndk {\n            abiFilters "arm64-v8a", "armeabi-v7a"\n        }`
  );
}

if (!gradle.includes('noCompress')) {
  gradle = gradle.replace(
    'android {',
    `android {\n    aaptOptions {\n        noCompress "onnx", "txt"\n    }`
  );
}

fs.writeFileSync(appGradlePath, gradle, 'utf8');
console.log('Patched android/app/build.gradle for Sherpa-ONNX');
