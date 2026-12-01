package com.voiceprompter;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.media.AudioManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.webkit.JavascriptInterface;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import org.json.JSONObject;

import java.util.ArrayList;

/**
 * 보이스 프롬프터
 * - assets/index.html 을 WebView로 띄우고
 * - 안드로이드 SpeechRecognizer 로 받은 음성을 JS(window.onNativeSpeech)로 전달합니다.
 *   (WebView 안에서는 웹 음성 인식 API가 동작하지 않기 때문)
 */
public class MainActivity extends Activity {

    private static final int REQ_MIC = 1;

    private WebView web;
    private SpeechRecognizer recognizer;
    private AudioManager audio;
    private final Handler ui = new Handler(Looper.getMainLooper());

    private boolean listening = false;
    private boolean muted = false;
    private String lang = "ko-KR";

    private final Runnable listenTask = this::listen;

    // ---------------------------------------------------------------- 생명주기

    @SuppressLint("SetJavaScriptEnabled")
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        audio = (AudioManager) getSystemService(AUDIO_SERVICE);

        web = new WebView(this);
        web.setBackgroundColor(0xFF0E1116);
        WebSettings ws = web.getSettings();
        ws.setJavaScriptEnabled(true);
        ws.setDomStorageEnabled(true);          // 대본·설정 저장(localStorage)
        ws.setAllowFileAccess(true);            // file:///android_asset 로드
        ws.setMediaPlaybackRequiresUserGesture(false);
        web.setWebViewClient(new WebViewClient());
        web.addJavascriptInterface(new Bridge(), "AndroidSpeech");
        setContentView(web);
        web.loadUrl("file:///android_asset/index.html");
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) hideSystemBars();
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (listening) {
            stopListening();
            js("onNativePaused", "");
        }
    }

    @Override
    protected void onDestroy() {
        stopListening();
        if (web != null) web.destroy();
        super.onDestroy();
    }

    @SuppressWarnings("deprecation")
    @Override
    public void onBackPressed() {
        // 설정/편집 패널이 열려 있으면 닫고, 아니면 앱 종료
        web.evaluateJavascript("window.onNativeBack && window.onNativeBack()", v -> {
            if (!"true".equals(v)) finish();
        });
    }

    /** 볼륨 키로 대본 앞/뒤 이동 (화면 터치 없이 조작) */
    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        int k = e.getKeyCode();
        if (k == KeyEvent.KEYCODE_VOLUME_DOWN || k == KeyEvent.KEYCODE_VOLUME_UP) {
            if (e.getAction() == KeyEvent.ACTION_DOWN) {
                js("onNativeKey", k == KeyEvent.KEYCODE_VOLUME_DOWN ? "'next'" : "'prev'");
            }
            return true;
        }
        return super.dispatchKeyEvent(e);
    }

    // ---------------------------------------------------------------- JS 브리지

    private class Bridge {
        @JavascriptInterface
        public void start(String language) {
            ui.post(() -> {
                if (language != null && !language.isEmpty()) lang = language;
                startListening();
            });
        }

        @JavascriptInterface
        public void stop() {
            ui.post(MainActivity.this::stopListening);
        }
    }

    private void js(String fn, String args) {
        ui.post(() -> {
            if (web != null) {
                web.evaluateJavascript("window." + fn + " && window." + fn + "(" + args + ")", null);
            }
        });
    }

    // ---------------------------------------------------------------- 음성 인식

    private void startListening() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, REQ_MIC);
            return;
        }
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            js("onNativeSpeechError", "'unavailable'");
            return;
        }
        listening = true;
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        muteBeep(true);
        listen();
    }

    private void stopListening() {
        listening = false;
        ui.removeCallbacks(listenTask);
        destroyRecognizer();
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        muteBeep(false);
    }

    private void destroyRecognizer() {
        if (recognizer != null) {
            try {
                recognizer.cancel();
                recognizer.destroy();
            } catch (Exception ignored) { }
            recognizer = null;
        }
    }

    private void restart(long delayMs) {
        ui.removeCallbacks(listenTask);
        if (listening) ui.postDelayed(listenTask, delayMs);
    }

    /** 안드로이드 인식기는 한 문장이 끝나면 멈추므로, 끝날 때마다 다시 시작해 연속 인식처럼 동작시킵니다. */
    private void listen() {
        if (!listening) return;
        if (recognizer == null) {
            recognizer = SpeechRecognizer.createSpeechRecognizer(this);
            recognizer.setRecognitionListener(listener);
        }
        Intent i = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE, lang);
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, lang);
        i.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true);
        i.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1);
        i.putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, getPackageName());
        i.putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 4000L);
        i.putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 4000L);
        try {
            recognizer.startListening(i);
        } catch (Exception e) {
            destroyRecognizer();
            restart(500);
        }
    }

    private static String first(Bundle b) {
        if (b == null) return null;
        ArrayList<String> list = b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
        return (list == null || list.isEmpty()) ? null : list.get(0);
    }

    private final RecognitionListener listener = new RecognitionListener() {
        @Override public void onPartialResults(Bundle b) {
            String t = first(b);
            if (t != null && !t.isEmpty()) js("onNativeSpeech", JSONObject.quote(t) + ",false");
        }

        @Override public void onResults(Bundle b) {
            String t = first(b);
            if (t != null && !t.isEmpty()) js("onNativeSpeech", JSONObject.quote(t) + ",true");
            restart(50);
        }

        @Override public void onError(int error) {
            if (!listening) return;
            switch (error) {
                case SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS:
                    stopListening();
                    js("onNativeSpeechError", "'permission'");
                    break;
                case SpeechRecognizer.ERROR_RECOGNIZER_BUSY:
                case SpeechRecognizer.ERROR_CLIENT:
                    destroyRecognizer();
                    restart(300);
                    break;
                case SpeechRecognizer.ERROR_NETWORK:
                case SpeechRecognizer.ERROR_NETWORK_TIMEOUT:
                case SpeechRecognizer.ERROR_SERVER:
                    js("onNativeSpeechError", "'network'");
                    destroyRecognizer();
                    restart(1000);
                    break;
                default: // NO_MATCH, SPEECH_TIMEOUT 등: 조용히 다시 듣기
                    restart(120);
            }
        }

        @Override public void onReadyForSpeech(Bundle params) { }
        @Override public void onBeginningOfSpeech() { }
        @Override public void onRmsChanged(float rmsdB) { }
        @Override public void onBufferReceived(byte[] buffer) { }
        @Override public void onEndOfSpeech() { }
        @Override public void onEvent(int eventType, Bundle params) { }
    };

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(requestCode, permissions, results);
        if (requestCode != REQ_MIC) return;
        if (results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED) {
            startListening();
        } else {
            js("onNativeSpeechError", "'permission'");
        }
    }

    // ---------------------------------------------------------------- 보조

    /** 인식기를 다시 시작할 때마다 나는 '띵' 소리를 발표 중에는 끕니다. 정지하면 원래대로 돌아옵니다. */
    private void muteBeep(boolean on) {
        if (audio == null || on == muted) return;
        int dir = on ? AudioManager.ADJUST_MUTE : AudioManager.ADJUST_UNMUTE;
        int[] streams = {AudioManager.STREAM_NOTIFICATION, AudioManager.STREAM_SYSTEM, AudioManager.STREAM_MUSIC};
        for (int s : streams) {
            try { audio.adjustStreamVolume(s, dir, 0); } catch (Exception ignored) { }
        }
        muted = on;
    }

    @SuppressWarnings("deprecation")
    private void hideSystemBars() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            WindowInsetsController c = getWindow().getInsetsController();
            if (c != null) {
                c.hide(WindowInsets.Type.systemBars());
                c.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
            }
        } else {
            getWindow().getDecorView().setSystemUiVisibility(
                    View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                            | View.SYSTEM_UI_FLAG_FULLSCREEN
                            | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                            | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                            | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                            | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN);
        }
    }
}
