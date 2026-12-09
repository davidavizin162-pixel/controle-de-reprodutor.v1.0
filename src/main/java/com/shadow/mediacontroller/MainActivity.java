package com.shadow.mediacontroller;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.KeyEvent;
import android.webkit.JavascriptInterface;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import java.util.List;

public class MainActivity extends Activity {

    private WebView webView;
    private MediaSessionManager sessionManager;
    private MediaController activeController;
    private ComponentName listenerComponent;
    private final Handler handler = new Handler(Looper.getMainLooper());

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        webView = new WebView(this);
        WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true); // Salva as posições dos botões arrastados

        webView.addJavascriptInterface(new AndroidMediaBridge(), "AndroidInterface");
        webView.setWebViewClient(new WebViewClient());
        webView.loadUrl("file:///android_asset/index.html");
        setContentView(webView);

        listenerComponent = new ComponentName(this, MediaListenerService.class);
        sessionManager = (MediaSessionManager) getSystemService(Context.MEDIA_SESSION_SERVICE);

        checkNotificationPermission();
        startSyncLoop();
    }

    private void checkNotificationPermission() {
        String enabledListeners = Settings.Secure.getString(getContentResolver(), "enabled_notification_listeners");
        if (enabledListeners == null || !enabledListeners.contains(getPackageName())) {
            startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS));
        }
    }

    private MediaController getActiveMediaController() {
        try {
            List<MediaController> controllers = sessionManager.getActiveSessions(listenerComponent);
            if (controllers != null && !controllers.isEmpty()) {
                for (MediaController controller : controllers) {
                    PlaybackState state = controller.getPlaybackState();
                    if (state != null && state.getState() == PlaybackState.STATE_PLAYING) {
                        return controller;
                    }
                }
                return controllers.get(0);
            }
        } catch (SecurityException e) {
            // Aguardando permissão de notificação ser ativada pelo usuário
        }
        return null;
    }

    private void startSyncLoop() {
        handler.postDelayed(new Runnable() {
            @Override
            public void run() {
                syncMediaWithWebView();
                handler.postDelayed(this, 500);
            }
        }, 500);
    }

    private void syncMediaWithWebView() {
        activeController = getActiveMediaController();
        if (activeController == null) return;

        MediaMetadata metadata = activeController.getMetadata();
        PlaybackState state = activeController.getPlaybackState();

        String title = "Sem título";
        String artist = activeController.getPackageName();
        long duration = 0;

        if (metadata != null) {
            if (metadata.getString(MediaMetadata.METADATA_KEY_TITLE) != null) {
                title = metadata.getString(MediaMetadata.METADATA_KEY_TITLE);
            }
            if (metadata.getString(MediaMetadata.METADATA_KEY_ARTIST) != null) {
                artist = metadata.getString(MediaMetadata.METADATA_KEY_ARTIST);
            }
            duration = metadata.getLong(MediaMetadata.METADATA_KEY_DURATION);
        }

        boolean isPlaying = false;
        long position = 0;

        if (state != null) {
            isPlaying = (state.getState() == PlaybackState.STATE_PLAYING);
            position = state.getPosition();
        }

        String safeTitle = title.replace("'", "\\'").replace("\"", "\\\"");
        String safeArtist = artist.replace("'", "\\'").replace("\"", "\\\"");

        String js = String.format(
            "if(window.syncFromAndroid) window.syncFromAndroid('%s', '%s', %b, %d, %d);",
            safeTitle, safeArtist, isPlaying, position, duration
        );
        webView.evaluateJavascript(js, null);
    }

    public class AndroidMediaBridge {

        @JavascriptInterface
        public void togglePlayPause() {
            if (activeController == null) return;
            PlaybackState state = activeController.getPlaybackState();
            if (state != null && state.getState() == PlaybackState.STATE_PLAYING) {
                activeController.getTransportControls().pause();
            } else {
                activeController.getTransportControls().play();
            }
        }

        @JavascriptInterface
        public void nextTrack() {
            if (activeController != null) {
                activeController.getTransportControls().skipToNext();
            }
        }

        @JavascriptInterface
        public void prevTrack() {
            if (activeController != null) {
                activeController.getTransportControls().skipToPrevious();
            }
        }

        @JavascriptInterface
        public void seekTo(long positionMs) {
            if (activeController != null) {
                activeController.getTransportControls().seekTo(positionMs);
            }
        }

        @JavascriptInterface
        public void jumpSeconds(long deltaMs) {
            if (activeController != null && activeController.getPlaybackState() != null) {
                long current = activeController.getPlaybackState().getPosition();
                long target = Math.max(0, current + deltaMs);
                activeController.getTransportControls().seekTo(target);
            }
        }

        @JavascriptInterface
        public void sendCustomAction(String actionType) {
            if (activeController == null) return;
            // Envia comando de mídia padrão ou tenta acionar shuffle/repeat via ações customizadas da notificação
            if ("shuffle".equals(actionType)) {
                activeController.dispatchMediaButtonEvent(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE));
                triggerNotificationAction("shuffle", "aleatório", "random");
            } else if ("repeat".equals(actionType)) {
                triggerNotificationAction("repeat", "repetir", "loop");
            }
        }

        private void triggerNotificationAction(String... keywords) {
            if (activeController == null || activeController.getPlaybackState() == null) return;
            List<PlaybackState.CustomAction> actions = activeController.getPlaybackState().getCustomActions();
            if (actions == null) return;
            for (PlaybackState.CustomAction action : actions) {
                String name = action.getName().toString().toLowerCase();
                for (String kw : keywords) {
                    if (name.contains(kw)) {
                        activeController.getTransportControls().sendCustomAction(action, action.getExtras());
                        return;
                    }
                }
            }
        }
    }
}
