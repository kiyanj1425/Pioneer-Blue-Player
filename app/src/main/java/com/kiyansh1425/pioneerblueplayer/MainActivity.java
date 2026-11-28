package com.kiyansh1425.pioneerblueplayer;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ComponentName;
import android.content.Intent;
import android.media.AudioManager;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.view.View;
import android.view.WindowManager;
import android.webkit.JavascriptInterface;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Toast;
import org.json.JSONObject;
import java.util.List;

public class MainActivity extends Activity {
    private static final int PICK_AUDIO = 4102;
    private WebView web;
    private ValueCallback<Uri[]> fileCallback;
    private MediaSessionManager sessionManager;
    private MediaController controller;
    private AudioManager audio;
    private boolean accessDialogShown;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        getWindow().getDecorView().setSystemUiVisibility(
            View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION |
            View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_LAYOUT_STABLE |
            View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
        setRequestedOrientation(0);
        audio = (AudioManager) getSystemService(AUDIO_SERVICE);
        sessionManager = (MediaSessionManager) getSystemService(MEDIA_SESSION_SERVICE);

        web = new WebView(this);
        WebSettings settings = web.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setAllowFileAccess(true);
        settings.setMediaPlaybackRequiresUserGesture(false);
        web.setBackgroundColor(0xff08090b);
        web.addJavascriptInterface(new PioneerBridge(), "AndroidBridge");
        web.setWebViewClient(new WebViewClient());
        web.setWebChromeClient(new WebChromeClient() {
            @Override public boolean onShowFileChooser(WebView view, ValueCallback<Uri[]> callback,
                    FileChooserParams params) {
                if (fileCallback != null) fileCallback.onReceiveValue(null);
                fileCallback = callback;
                Intent pick = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                pick.addCategory(Intent.CATEGORY_OPENABLE);
                pick.setType("audio/*");
                pick.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
                pick.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION |
                              Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
                try { startActivityForResult(pick, PICK_AUDIO); }
                catch (Exception e) {
                    fileCallback = null;
                    callback.onReceiveValue(null);
                    Toast.makeText(MainActivity.this, "File picker is unavailable", Toast.LENGTH_LONG).show();
                }
                return true;
            }
        });
        setContentView(web);
        web.loadUrl("file:///android_asset/index.html");
        refreshController();
    }

    @Override protected void onResume() {
        super.onResume();
        if (web != null) web.onResume();
        refreshController();
        if (!hasMediaAccess() && !accessDialogShown) {
            accessDialogShown = true;
            new AlertDialog.Builder(this)
                .setTitle("BLUETOOTH MUSIC CONTROL")
                .setMessage("برای نمایش نام آهنگ و کنترل موسیقی گوشی، دسترسی اعلان‌ها را فعال کنید. صدای بلوتوث از مسیر گیرنده بلوتوث خود مانیتور پخش می‌شود.")
                .setPositiveButton("OPEN SETTINGS", (d, w) -> {
                    try { startActivity(new Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS")); }
                    catch (Exception e) { startActivity(new Intent(Settings.ACTION_SETTINGS)); }
                })
                .setNegativeButton("LATER", null).show();
        }
    }

    @Override protected void onPause() {
        if (web != null) web.onPause();
        super.onPause();
    }

    @Override protected void onDestroy() {
        if (web != null) {
            web.removeJavascriptInterface("AndroidBridge");
            web.destroy();
            web = null;
        }
        super.onDestroy();
    }

    private boolean hasMediaAccess() {
        String enabled = Settings.Secure.getString(getContentResolver(), "enabled_notification_listeners");
        return enabled != null && enabled.contains(getPackageName());
    }

    private void refreshController() {
        if (!hasMediaAccess() || sessionManager == null) { controller = null; return; }
        try {
            List<MediaController> active = sessionManager.getActiveSessions(
                new ComponentName(this, MediaAccessService.class));
            MediaController selected = null;
            if (active != null) {
                for (MediaController c : active) {
                    PlaybackState s = c.getPlaybackState();
                    if (s != null && (s.getState() == PlaybackState.STATE_PLAYING ||
                        s.getState() == PlaybackState.STATE_BUFFERING)) { selected = c; break; }
                }
                if (selected == null && !active.isEmpty()) selected = active.get(0);
            }
            controller = selected;
        } catch (Exception ignored) { controller = null; }
    }

    private JSONObject mediaInfo() {
        refreshController();
        JSONObject o = new JSONObject();
        try {
            if (controller == null) { o.put("active", false); return o; }
            MediaMetadata m = controller.getMetadata();
            PlaybackState s = controller.getPlaybackState();
            CharSequence title = m == null ? null : m.getText(MediaMetadata.METADATA_KEY_TITLE);
            CharSequence artist = m == null ? null : m.getText(MediaMetadata.METADATA_KEY_ARTIST);
            long duration = m == null ? 0 : m.getLong(MediaMetadata.METADATA_KEY_DURATION);
            long position = s == null ? 0 : s.getPosition();
            if (s != null && s.getState() == PlaybackState.STATE_PLAYING)
                position += (long)((System.currentTimeMillis() - s.getLastPositionUpdateTime()) * s.getPlaybackSpeed());
            o.put("active", true);
            o.put("title", title == null ? "" : title.toString());
            o.put("artist", artist == null ? "" : artist.toString());
            o.put("duration", Math.max(0, duration));
            o.put("position", Math.max(0, position));
            o.put("playing", s != null && (s.getState() == PlaybackState.STATE_PLAYING ||
                    s.getState() == PlaybackState.STATE_BUFFERING));
            o.put("package", controller.getPackageName());
        } catch (Exception ignored) { }
        return o;
    }

    private class PioneerBridge {
        @JavascriptInterface public String getMediaInfo() { return mediaInfo().toString(); }
        @JavascriptInterface public void transport(int action) {
            runOnUiThread(() -> {
                refreshController();
                if (controller == null) return;
                try {
                    MediaController.TransportControls t = controller.getTransportControls();
                    if (action == 0) t.skipToPrevious();
                    else if (action == 1) {
                        PlaybackState s = controller.getPlaybackState();
                        if (s != null && s.getState() == PlaybackState.STATE_PLAYING) t.pause();
                        else t.play();
                    } else if (action == 2) t.skipToNext();
                } catch (Exception ignored) { }
            });
        }
        @JavascriptInterface public void setVolume(int level) {
            runOnUiThread(() -> {
                if (audio == null) return;
                int max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
                audio.setStreamVolume(AudioManager.STREAM_MUSIC,
                    Math.round(Math.max(0, Math.min(30, level)) * max / 30f), 0);
            });
        }
    }

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != PICK_AUDIO || fileCallback == null) return;
        Uri[] results = null;
        if (resultCode == RESULT_OK && data != null) {
            if (data.getClipData() != null) {
                int count = data.getClipData().getItemCount();
                results = new Uri[count];
                for (int i = 0; i < count; i++) results[i] = data.getClipData().getItemAt(i).getUri();
            } else if (data.getData() != null) results = new Uri[] { data.getData() };
        }
        fileCallback.onReceiveValue(results);
        fileCallback = null;
    }
}
