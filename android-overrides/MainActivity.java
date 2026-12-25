package com.mirror.teleprompter;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.view.View;
import android.view.WindowManager;
import android.webkit.JavascriptInterface;
import android.webkit.WebView;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import com.getcapacitor.BridgeActivity;
import java.util.ArrayList;
import org.json.JSONObject;

public class MainActivity extends BridgeActivity {
    private static final int REQ_RECORD_AUDIO = 1001;
    private SpeechRecognizer speechRecognizer;
    private Intent recognizerIntent;
    private boolean shouldListen = false;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        // Keep screen awake during talking-head recording
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        enableImmersiveMode();

        // Request microphone permission up front if not granted
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
                != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(
                    this,
                    new String[]{Manifest.permission.RECORD_AUDIO},
                    REQ_RECORD_AUDIO
            );
        }

        // Attach JS bridge for native Android SpeechRecognizer
        WebView webView = getBridge().getWebView();
        if (webView != null) {
            webView.addJavascriptInterface(new AndroidSpeechBridge(), "AndroidSpeech");
        }
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) {
            enableImmersiveMode();
        }
    }

    private void enableImmersiveMode() {
        View decorView = getWindow().getDecorView();
        decorView.setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                        | View.SYSTEM_UI_FLAG_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                        | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
        );
    }

    private void evalJs(final String js) {
        mainHandler.post(() -> {
            WebView webView = getBridge() != null ? getBridge().getWebView() : null;
            if (webView != null) {
                webView.evaluateJavascript(js, null);
            }
        });
    }

    private void notifyStatus(String status, String detail) {
        String s = JSONObject.quote(status == null ? "" : status);
        String d = JSONObject.quote(detail == null ? "" : detail);
        evalJs("window.__onNativeSpeechStatus && window.__onNativeSpeechStatus(" + s + "," + d + ");");
    }

    private void notifyResult(String text, boolean isFinal) {
        String t = JSONObject.quote(text == null ? "" : text);
        evalJs("window.__onNativeSpeechResult && window.__onNativeSpeechResult(" + t + "," + (isFinal ? "true" : "false") + ");");
    }

    private void initAndStartRecognizer() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
                != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(
                    this,
                    new String[]{Manifest.permission.RECORD_AUDIO},
                    REQ_RECORD_AUDIO
            );
            notifyStatus("permission_denied", "RECORD_AUDIO required");
            return;
        }

        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            notifyStatus("unavailable", "No system speech recognition service");
            return;
        }

        destroyRecognizer();
        speechRecognizer = SpeechRecognizer.createSpeechRecognizer(this);
        recognizerIntent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        recognizerIntent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        recognizerIntent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, "zh-CN");
        recognizerIntent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "zh-CN");
        recognizerIntent.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true);
        recognizerIntent.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1);

        speechRecognizer.setRecognitionListener(new RecognitionListener() {
            @Override
            public void onReadyForSpeech(Bundle params) {
                notifyStatus("ready", "");
            }

            @Override
            public void onBeginningOfSpeech() {}

            @Override
            public void onRmsChanged(float rmsdB) {}

            @Override
            public void onBufferReceived(byte[] buffer) {}

            @Override
            public void onEndOfSpeech() {}

            @Override
            public void onError(int error) {
                if (!shouldListen) return;
                if (error == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) {
                    shouldListen = false;
                    notifyStatus("permission_denied", "code=" + error);
                    return;
                }
                if (error == SpeechRecognizer.ERROR_NETWORK || error == SpeechRecognizer.ERROR_NETWORK_TIMEOUT) {
                    shouldListen = false;
                    notifyStatus("unavailable", "network_error");
                    return;
                }
                // Recover seamlessly from silence/no-match/client timeouts
                scheduleRestart(220);
            }

            @Override
            public void onResults(Bundle results) {
                ArrayList<String> matches = results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                if (matches != null && !matches.isEmpty()) {
                    notifyResult(matches.get(0), true);
                }
                if (shouldListen) {
                    scheduleRestart(80);
                }
            }

            @Override
            public void onPartialResults(Bundle partialResults) {
                ArrayList<String> matches = partialResults.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                if (matches != null && !matches.isEmpty()) {
                    notifyResult(matches.get(0), false);
                }
            }

            @Override
            public void onEvent(int eventType, Bundle params) {}
        });

        try {
            speechRecognizer.startListening(recognizerIntent);
        } catch (Exception e) {
            notifyStatus("error_fatal", e.getMessage());
        }
    }

    private void scheduleRestart(long delayMs) {
        mainHandler.postDelayed(() -> {
            if (shouldListen) {
                initAndStartRecognizer();
            }
        }, delayMs);
    }

    private void destroyRecognizer() {
        if (speechRecognizer != null) {
            try {
                speechRecognizer.cancel();
                speechRecognizer.destroy();
            } catch (Exception ignored) {}
            speechRecognizer = null;
        }
    }

    @Override
    public void onDestroy() {
        shouldListen = false;
        destroyRecognizer();
        super.onDestroy();
    }

    private class AndroidSpeechBridge {
        @JavascriptInterface
        public void startListening() {
            mainHandler.post(() -> {
                shouldListen = true;
                initAndStartRecognizer();
            });
        }

        @JavascriptInterface
        public void stopListening() {
            mainHandler.post(() -> {
                shouldListen = false;
                destroyRecognizer();
            });
        }
    }
}
