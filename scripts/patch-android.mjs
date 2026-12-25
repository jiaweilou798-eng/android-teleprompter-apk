import fs from 'node:fs';
import path from 'node:path';

const root = process.cwd();
const javaDest = path.join(root, 'android/app/src/main/java/com/mirror/teleprompter/MainActivity.java');
const javaSrc = path.join(root, 'android-overrides/MainActivity.java');
const manifestPath = path.join(root, 'android/app/src/main/AndroidManifest.xml');

if (!fs.existsSync(manifestPath)) {
  console.error('Android project not initialized yet. Run: npx cap add android');
  process.exit(1);
}

// 1. Copy custom MainActivity.java
fs.mkdirSync(path.dirname(javaDest), { recursive: true });
fs.copyFileSync(javaSrc, javaDest);
console.log('Copied custom MainActivity.java');

// 2. Patch AndroidManifest.xml with mic permissions, wake lock, fullSensor orientation, and Android 11+ SpeechRecognizer queries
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

// Add <queries> for RecognitionService (required on Android 11+)
if (!manifest.includes('android.speech.RecognitionService')) {
  const queriesBlock = `    <queries>\n        <intent>\n            <action android:name="android.speech.RecognitionService" />\n        </intent>\n    </queries>\n    <application`;
  manifest = manifest.replace('<application', queriesBlock);
}

// Enable both portrait & landscape rotation smoothly
if (!manifest.includes('android:screenOrientation')) {
  manifest = manifest.replace(
    'android:name=".MainActivity"',
    'android:name=".MainActivity"\n            android:screenOrientation="fullSensor"'
  );
}

fs.writeFileSync(manifestPath, manifest, 'utf8');
console.log('Patched AndroidManifest.xml successfully');
