
package com.empathix.app;

import android.app.Activity;
import android.os.Bundle;
import android.os.Build;
import android.content.Context;
import android.content.pm.PackageManager;
import android.Manifest;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.net.Uri;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.PermissionRequest;
import android.widget.Toast;

public class MainActivity extends Activity {

    private WebView webView;
    private PermissionRequest pendingRequest;

    private AudioManager audioManager;
    private AudioFocusRequest audioFocusRequest;

    private static final int CAMERA_PERMISSION_CODE = 100;
    private static final String WEBSITE_URL =
        "https://empathy-app-1.onrender.com/";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        audioManager = (AudioManager)
            getSystemService(Context.AUDIO_SERVICE);

        webView = new WebView(this);
        setContentView(webView);

        WebSettings settings = webView.getSettings();

        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);

        // Allow website audio without requiring a user gesture.
        settings.setMediaPlaybackRequiresUserGesture(false);

        webView.setWebViewClient(new WebViewClient());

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

                    if (!PermissionRequest.RESOURCE_VIDEO_CAPTURE
                        .equals(resource)) {

                        request.deny();
                        return;
                    }
                }

                if (checkSelfPermission(Manifest.permission.CAMERA)
                    == PackageManager.PERMISSION_GRANTED) {

                    request.grant(new String[] {
                        PermissionRequest.RESOURCE_VIDEO_CAPTURE
                    });

                } else {

                    pendingRequest = request;

                    requestPermissions(
                        new String[] { Manifest.permission.CAMERA },
                        CAMERA_PERMISSION_CODE
                    );
                }
            }

            @Override
            public void onPermissionRequestCanceled(
                PermissionRequest request) {

                if (pendingRequest == request) {
                    pendingRequest = null;
                }
            }
        });

        webView.loadUrl(WEBSITE_URL);
    }

    private void requestAudioFocus() {

        if (audioManager == null) return;

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {

            AudioAttributes attributes =
                new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(
                        AudioAttributes.CONTENT_TYPE_SPEECH
                    )
                    .build();

            audioFocusRequest =
                new AudioFocusRequest.Builder(
                    AudioManager.AUDIOFOCUS_GAIN
                )
                .setAudioAttributes(attributes)
                .setAcceptsDelayedFocusGain(false)
                .setOnAudioFocusChangeListener(
                    focusChange -> { }
                )
                .build();

            audioManager.requestAudioFocus(audioFocusRequest);

        } else {

            audioManager.requestAudioFocus(
                null,
                AudioManager.STREAM_MUSIC,
                AudioManager.AUDIOFOCUS_GAIN
            );
        }
    }

    private void releaseAudioFocus() {

        if (audioManager == null) return;

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {

            if (audioFocusRequest != null) {
                audioManager.abandonAudioFocusRequest(
                    audioFocusRequest
                );
            }

        } else {

            audioManager.abandonAudioFocus(null);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();

        requestAudioFocus();

        if (webView != null) {
            webView.onResume();
        }
    }

    @Override
    protected void onPause() {

        if (webView != null) {
            webView.onPause();
        }

        releaseAudioFocus();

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

        if (requestCode == CAMERA_PERMISSION_CODE &&
            pendingRequest != null) {

            if (grantResults.length > 0 &&
                grantResults[0] == PackageManager.PERMISSION_GRANTED) {

                pendingRequest.grant(new String[] {
                    PermissionRequest.RESOURCE_VIDEO_CAPTURE
                });

            } else {

                pendingRequest.deny();

                Toast.makeText(
                    this,
                    "Camera permission denied",
                    Toast.LENGTH_SHORT
                ).show();
            }

            pendingRequest = null;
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

        releaseAudioFocus();

        if (pendingRequest != null) {
            pendingRequest.deny();
            pendingRequest = null;
        }

        if (webView != null) {
            webView.destroy();
            webView = null;
        }

        super.onDestroy();
    }
}
