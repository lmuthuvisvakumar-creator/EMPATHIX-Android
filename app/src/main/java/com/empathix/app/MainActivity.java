
package com.empathix.app;

import android.app.Activity;
import android.os.Bundle;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.speech.RecognitionListener;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.PermissionRequest;
import android.widget.Toast;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Locale;

public class MainActivity extends Activity {

    private WebView webView;
    private PermissionRequest pendingRequest;
    private SpeechRecognizer speechRecognizer;

    private final Handler handler = new Handler(Looper.getMainLooper());

    private boolean isResumed = false;
    private boolean isListening = false;
    private boolean pageLoaded = false;

    private String pendingVoiceCommand = null;

    private static final int CAMERA_PERMISSION_CODE = 100;
    private static final int MICROPHONE_PERMISSION_CODE = 101;

    private final Runnable restartRunnable = new Runnable() {
        @Override
        public void run() {
            startListeningNow();
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        webView = new WebView(this);
        setContentView(webView);

        WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setMediaPlaybackRequiresUserGesture(false);

        webView.setWebViewClient(new WebViewClient() {
            @Override
            public void onPageFinished(WebView view, String url) {
                super.onPageFinished(view, url);

                pageLoaded = true;

                if (pendingVoiceCommand != null) {
                    String command = pendingVoiceCommand;
                    pendingVoiceCommand = null;
                    sendVoiceCommand(command);
                }
            }
        });

        webView.setWebChromeClient(new WebChromeClient() {

            @Override
            public void onPermissionRequest(PermissionRequest request) {

                Uri origin = request.getOrigin();

                if (origin == null ||
                    !"https".equals(origin.getScheme()) ||
                    !"empathy-app-1.onrender.com".equals(origin.getHost())) {
                    request.deny();
                    return;
                }

                for (String resource : request.getResources()) {
                    if (!PermissionRequest.RESOURCE_VIDEO_CAPTURE.equals(resource)) {
                        request.deny();
                        return;
                    }
                }

                if (checkSelfPermission(Manifest.permission.CAMERA)
                    == PackageManager.PERMISSION_GRANTED) {

                    request.grant(new String[]{
                        PermissionRequest.RESOURCE_VIDEO_CAPTURE
                    });

                } else {
                    pendingRequest = request;

                    requestPermissions(
                        new String[]{Manifest.permission.CAMERA},
                        CAMERA_PERMISSION_CODE
                    );
                }
            }

            @Override
            public void onPermissionRequestCanceled(PermissionRequest request) {
                if (pendingRequest == request) {
                    pendingRequest = null;
                }
            }
        });

        webView.loadUrl("https://empathy-app-1.onrender.com/");

        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO)
            == PackageManager.PERMISSION_GRANTED) {

            startVoiceNavigation();

        } else {

            requestPermissions(
                new String[]{Manifest.permission.RECORD_AUDIO},
                MICROPHONE_PERMISSION_CODE
            );
        }
    }

    private void startVoiceNavigation() {

        if (speechRecognizer != null) {
            scheduleRestart(500);
            return;
        }

        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            Toast.makeText(
                this,
                "Speech Recognition is not available",
                Toast.LENGTH_LONG
            ).show();
            return;
        }

        speechRecognizer = SpeechRecognizer.createSpeechRecognizer(this);

        speechRecognizer.setRecognitionListener(new RecognitionListener() {

            @Override
            public void onResults(Bundle results) {

                isListening = false;

                ArrayList<String> matches =
                    results.getStringArrayList(
                        SpeechRecognizer.RESULTS_RECOGNITION
                    );

                if (matches != null && !matches.isEmpty()) {
                    sendVoiceCommand(matches.get(0));
                }

                scheduleRestart(700);
            }

            @Override
            public void onError(int error) {

                isListening = false;

                if (error == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS ||
                    error == SpeechRecognizer.ERROR_CLIENT) {
                    return;
                }

                scheduleRestart(1500);
            }

            @Override
            public void onReadyForSpeech(Bundle params) {}

            @Override
            public void onBeginningOfSpeech() {}

            @Override
            public void onRmsChanged(float rmsdB) {}

            @Override
            public void onBufferReceived(byte[] buffer) {}

            @Override
            public void onEndOfSpeech() {}

            @Override
            public void onPartialResults(Bundle partialResults) {}

            @Override
            public void onEvent(int eventType, Bundle params) {}
        });

        scheduleRestart(500);
    }

    private void scheduleRestart(long delay) {

        if (!isResumed || speechRecognizer == null) {
            return;
        }

        handler.removeCallbacks(restartRunnable);
        handler.postDelayed(restartRunnable, delay);
    }

    private void startListeningNow() {

        if (!isResumed ||
            speechRecognizer == null ||
            isListening ||
            checkSelfPermission(Manifest.permission.RECORD_AUDIO)
                != PackageManager.PERMISSION_GRANTED) {
            return;
        }

        Intent intent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);

        intent.putExtra(
            RecognizerIntent.EXTRA_LANGUAGE_MODEL,
            RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
        );

        intent.putExtra(
            RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE,
            Locale.getDefault().toLanguageTag()
        );

        intent.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true);

        // Language detection support on Android 14 and above.
        if (Build.VERSION.SDK_INT >= 34) {
            intent.putExtra(
                "android.speech.extra.ENABLE_LANGUAGE_DETECTION",
                true
            );

            intent.putExtra(
                "android.speech.extra.ENABLE_LANGUAGE_SWITCH",
                true
            );
        }

        try {
            isListening = true;
            speechRecognizer.startListening(intent);

        } catch (Exception e) {
            isListening = false;
            scheduleRestart(2000);
        }
    }

    private void sendVoiceCommand(String command) {

        if (webView == null || command == null) {
            return;
        }

        if (!pageLoaded) {
            pendingVoiceCommand = command;
            return;
        }

        String safeCommand = JSONObject.quote(command);

        String javascript =
            "if (typeof window.handleVoiceCommand === 'function') {" +
            "window.handleVoiceCommand(" + safeCommand + ");" +
            "}";

        webView.evaluateJavascript(javascript, null);
    }

    @Override
    protected void onResume() {
        super.onResume();

        isResumed = true;

        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO)
            == PackageManager.PERMISSION_GRANTED) {

            startVoiceNavigation();
        }
    }

    @Override
    protected void onPause() {

        isResumed = false;

        handler.removeCallbacks(restartRunnable);

        if (speechRecognizer != null) {
            isListening = false;
            speechRecognizer.cancel();
        }

        super.onPause();
    }

    @Override
    public void onRequestPermissionsResult(
        int requestCode,
        String[] permissions,
        int[] grantResults
    ) {
        super.onRequestPermissionsResult(
            requestCode,
            permissions,
            grantResults
        );

        if (requestCode == CAMERA_PERMISSION_CODE && pendingRequest != null) {

            if (grantResults.length > 0 &&
                grantResults[0] == PackageManager.PERMISSION_GRANTED) {

                pendingRequest.grant(new String[]{
                    PermissionRequest.RESOURCE_VIDEO_CAPTURE
                });

            } else {
                pendingRequest.deny();
            }

            pendingRequest = null;
        }

        if (requestCode == MICROPHONE_PERMISSION_CODE) {

            if (grantResults.length > 0 &&
                grantResults[0] == PackageManager.PERMISSION_GRANTED) {

                startVoiceNavigation();

            } else {
                Toast.makeText(
                    this,
                    "Microphone permission is required for voice navigation",
                    Toast.LENGTH_LONG
                ).show();
            }
        }
    }

    @Override
    public void onBackPressed() {

        if (webView != null && webView.canGoBack()) {
            webView.goBack();
        } else {
            super.onBackPressed();
        }
    }

    @Override
    protected void onDestroy() {

        handler.removeCallbacksAndMessages(null);

        if (pendingRequest != null) {
            pendingRequest.deny();
            pendingRequest = null;
        }

        if (speechRecognizer != null) {
            speechRecognizer.destroy();
            speechRecognizer = null;
        }

        if (webView != null) {
            webView.destroy();
            webView = null;
        }

        super.onDestroy();
    }
}
