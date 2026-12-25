package com.mirror.teleprompter;

import android.Manifest;
import android.content.pm.PackageManager;
import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.View;
import android.view.WindowManager;
import android.webkit.JavascriptInterface;
import android.webkit.WebView;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import com.getcapacitor.BridgeActivity;
import com.k2fsa.sherpa.onnx.OnlineModelConfig;
import com.k2fsa.sherpa.onnx.OnlineRecognizer;
import com.k2fsa.sherpa.onnx.OnlineRecognizerConfig;
import com.k2fsa.sherpa.onnx.OnlineRecognizerKt;
import com.k2fsa.sherpa.onnx.OnlineStream;
import java.util.concurrent.atomic.AtomicBoolean;
import org.json.JSONObject;

public class MainActivity extends BridgeActivity {
    private static final String TAG = "MirrorTeleprompter";
    private static final int REQ_RECORD_AUDIO = 1001;
    private static final int SAMPLE_RATE = 16000;

    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final AtomicBoolean isRecording = new AtomicBoolean(false);
    private final Object recognizerLock = new Object();

    private OnlineRecognizer recognizer;
    private AudioRecord audioRecord;
    private Thread recordingThread;

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        // Keep screen awake during talking-head recording
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        enableImmersiveMode();

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
                != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(
                    this,
                    new String[]{Manifest.permission.RECORD_AUDIO},
                    REQ_RECORD_AUDIO
            );
        }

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

    private void ensureRecognizerInitialized() {
        synchronized (recognizerLock) {
            if (recognizer != null) return;
            // Type 9 = sherpa-onnx-streaming-zipformer-zh-14M-2023-02-23 (bundled in assets)
            OnlineModelConfig modelConfig = OnlineRecognizerKt.getModelConfig(9);
            if (modelConfig == null) {
                throw new IllegalStateException("Sherpa-ONNX model config (type 9) not found");
            }
            modelConfig.setNumThreads(2);
            modelConfig.setProvider("cpu");
            modelConfig.setDebug(false);

            OnlineRecognizerConfig config = new OnlineRecognizerConfig();
            config.setModelConfig(modelConfig);
            config.setEndpointConfig(OnlineRecognizerKt.getEndpointConfig());
            config.setEnableEndpoint(true);
            config.setDecodingMethod("greedy_search");

            recognizer = new OnlineRecognizer(getAssets(), config);
            Log.i(TAG, "Sherpa-ONNX offline Chinese streaming recognizer initialized");
        }
    }

    private void startOfflineAsr() {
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

        stopOfflineAsr();
        isRecording.set(true);

        recordingThread = new Thread(() -> {
            OnlineStream stream = null;
            try {
                notifyStatus("loading", "");
                ensureRecognizerInitialized();
                if (!isRecording.get()) return;

                int minBuf = AudioRecord.getMinBufferSize(
                        SAMPLE_RATE,
                        AudioFormat.CHANNEL_IN_MONO,
                        AudioFormat.ENCODING_PCM_16BIT
                );
                int bufferSize = Math.max(minBuf * 2, SAMPLE_RATE / 2);

                audioRecord = new AudioRecord(
                        MediaRecorder.AudioSource.VOICE_RECOGNITION,
                        SAMPLE_RATE,
                        AudioFormat.CHANNEL_IN_MONO,
                        AudioFormat.ENCODING_PCM_16BIT,
                        bufferSize
                );

                if (audioRecord.getState() != AudioRecord.STATE_INITIALIZED) {
                    audioRecord.release();
                    audioRecord = new AudioRecord(
                            MediaRecorder.AudioSource.MIC,
                            SAMPLE_RATE,
                            AudioFormat.CHANNEL_IN_MONO,
                            AudioFormat.ENCODING_PCM_16BIT,
                            bufferSize
                    );
                }

                if (audioRecord.getState() != AudioRecord.STATE_INITIALIZED) {
                    notifyStatus("error_fatal", "麦克风初始化失败");
                    return;
                }

                stream = recognizer.createStream("");
                audioRecord.startRecording();
                notifyStatus("ready", "");

                short[] pcm = new short[1600]; // 100ms chunks at 16kHz
                float[] samples = new float[pcm.length];
                String lastEmitted = "";

                while (isRecording.get()) {
                    int read = audioRecord.read(pcm, 0, pcm.length);
                    if (read <= 0) continue;

                    float[] chunk = (read == samples.length) ? samples : new float[read];
                    for (int i = 0; i < read; i++) {
                        chunk[i] = pcm[i] / 32768.0f;
                    }

                    stream.acceptWaveform(chunk, SAMPLE_RATE);
                    while (recognizer.isReady(stream)) {
                        recognizer.decode(stream);
                    }

                    String text = recognizer.getResult(stream).getText();
                    boolean isEnd = recognizer.isEndpoint(stream);

                    if (text != null) {
                        text = text.trim();
                        if (!text.isEmpty() && !text.equals(lastEmitted)) {
                            lastEmitted = text;
                            notifyResult(text, isEnd);
                        }
                    }

                    if (isEnd) {
                        recognizer.reset(stream);
                        lastEmitted = "";
                    }
                }
            } catch (Throwable t) {
                Log.e(TAG, "Offline ASR error", t);
                if (isRecording.get()) {
                    notifyStatus("error_fatal", t.getMessage());
                }
            } finally {
                isRecording.set(false);
                if (audioRecord != null) {
                    try {
                        if (audioRecord.getRecordingState() == AudioRecord.RECORDSTATE_RECORDING) {
                            audioRecord.stop();
                        }
                    } catch (Exception ignored) {}
                    try { audioRecord.release(); } catch (Exception ignored) {}
                    audioRecord = null;
                }
                if (stream != null) {
                    try { stream.release(); } catch (Exception ignored) {}
                }
            }
        }, "SherpaOfflineAsrThread");

        recordingThread.start();
    }

    private void stopOfflineAsr() {
        isRecording.set(false);
        if (recordingThread != null) {
            try {
                recordingThread.join(400);
            } catch (InterruptedException ignored) {}
            recordingThread = null;
        }
    }

    @Override
    public void onDestroy() {
        stopOfflineAsr();
        synchronized (recognizerLock) {
            if (recognizer != null) {
                try { recognizer.release(); } catch (Exception ignored) {}
                recognizer = null;
            }
        }
        super.onDestroy();
    }

    private class AndroidSpeechBridge {
        @JavascriptInterface
        public void startListening() {
            mainHandler.post(() -> startOfflineAsr());
        }

        @JavascriptInterface
        public void stopListening() {
            mainHandler.post(() -> stopOfflineAsr());
        }
    }
}
