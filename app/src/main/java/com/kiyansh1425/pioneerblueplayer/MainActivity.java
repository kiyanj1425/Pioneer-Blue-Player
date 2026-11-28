package com.kiyansh1425.pioneerblueplayer;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.*;
import android.media.AudioManager;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.*;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class MainActivity extends Activity {
    private static final String PREFS = "pioneer_player";
    private static final String KEY_KEEP = "keep_screen";
    private static final String KEY_ANIM = "animations";
    private static final String KEY_BRIGHTNESS = "brightness";
    private static final String KEY_SOURCE = "source_package";

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final List<MediaController> sessions = new ArrayList<>();
    private final Runnable ticker = new Runnable() {
        @Override public void run() {
            refreshSessions();
            if (playerView != null) playerView.invalidate();
            handler.postDelayed(this, prefs.getBoolean(KEY_ANIM, true) ? 180 : 700);
        }
    };

    private SharedPreferences prefs;
    private AudioManager audio;
    private MediaSessionManager sessionManager;
    private MediaController controller;
    private PlayerView playerView;
    private boolean callbackRegistered = false;

    private final MediaController.Callback mediaCallback = new MediaController.Callback() {
        @Override public void onMetadataChanged(MediaMetadata metadata) { redraw(); }
        @Override public void onPlaybackStateChanged(PlaybackState state) { redraw(); }
        @Override public void onSessionDestroyed() {
            unregisterController();
            controller = null;
            refreshSessions();
            redraw();
        }
    };

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        audio = (AudioManager) getSystemService(AUDIO_SERVICE);
        sessionManager = (MediaSessionManager) getSystemService(MEDIA_SESSION_SERVICE);
        getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION |
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_LAYOUT_STABLE |
                View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
        setRequestedOrientation(0);
        applyKeepScreen();
        applySavedBrightness();
        playerView = new PlayerView(this);
        setContentView(playerView);
        refreshSessions();
        if (!hasMediaAccess()) showMediaAccessDialog();
    }

    @Override protected void onResume() {
        super.onResume();
        applyKeepScreen();
        handler.removeCallbacks(ticker);
        handler.post(ticker);
        refreshSessions();
    }

    @Override protected void onPause() {
        handler.removeCallbacks(ticker);
        super.onPause();
    }

    @Override protected void onDestroy() {
        handler.removeCallbacks(ticker);
        unregisterController();
        super.onDestroy();
    }

    private void redraw() {
        if (playerView != null) playerView.postInvalidateOnAnimation();
    }

    private boolean hasMediaAccess() {
        String enabled = Settings.Secure.getString(getContentResolver(), "enabled_notification_listeners");
        return enabled != null && enabled.contains(getPackageName());
    }

    private void showMediaAccessDialog() {
        new AlertDialog.Builder(this)
                .setTitle("CONNECT YOUR MUSIC")
                .setMessage("Allow notification access to read the active music session, track title, artist, cover art and playback state. Playback controls are sent to the selected music app.")
                .setPositiveButton("OPEN SETTINGS", (d, w) -> {
                    try { startActivity(new Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS")); }
                    catch (Exception e) { startActivity(new Intent(Settings.ACTION_SETTINGS)); }
                })
                .setNegativeButton("LATER", null)
                .show();
    }

    private void applyKeepScreen() {
        if (prefs != null && prefs.getBoolean(KEY_KEEP, true))
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    }

    private void unregisterController() {
        if (controller != null && callbackRegistered) {
            try { controller.unregisterCallback(mediaCallback); } catch (Exception ignored) { }
        }
        callbackRegistered = false;
    }

    private void refreshSessions() {
        if (!hasMediaAccess() || sessionManager == null) return;
        try {
            List<MediaController> active = sessionManager.getActiveSessions(
                    new ComponentName(this, MediaAccessService.class));
            sessions.clear();
            if (active != null) sessions.addAll(active);
            String preferred = prefs.getString(KEY_SOURCE, "");
            MediaController chosen = null;
            if (!preferred.isEmpty()) {
                for (MediaController c : sessions) {
                    if (preferred.equals(c.getPackageName())) { chosen = c; break; }
                }
            }
            if (chosen == null) {
                for (MediaController c : sessions) {
                    PlaybackState s = c.getPlaybackState();
                    if (s != null && (s.getState() == PlaybackState.STATE_PLAYING ||
                            s.getState() == PlaybackState.STATE_BUFFERING)) { chosen = c; break; }
                }
            }
            if (chosen == null && !sessions.isEmpty()) chosen = sessions.get(0);
            if (chosen != controller) {
                unregisterController();
                controller = chosen;
                if (controller != null) {
                    try { controller.registerCallback(mediaCallback); callbackRegistered = true; }
                    catch (Exception ignored) { callbackRegistered = false; }
                }
                redraw();
            }
        } catch (SecurityException ignored) {
            controller = null;
            sessions.clear();
        } catch (Exception ignored) { }
    }

    private MediaMetadata metadata() {
        try { return controller == null ? null : controller.getMetadata(); }
        catch (Exception e) { return null; }
    }

    private String title() {
        MediaMetadata m = metadata();
        CharSequence s = m == null ? null : m.getText(MediaMetadata.METADATA_KEY_TITLE);
        return s == null || s.length() == 0 ? (controller == null ? "NO ACTIVE TRACK" : "UNKNOWN TRACK") : s.toString();
    }

    private String artist() {
        MediaMetadata m = metadata();
        CharSequence s = m == null ? null : m.getText(MediaMetadata.METADATA_KEY_ARTIST);
        if (s == null && m != null) s = m.getText(MediaMetadata.METADATA_KEY_ALBUM_ARTIST);
        return s == null || s.length() == 0 ? (controller == null ? "Select a music source" : controller.getPackageName()) : s.toString();
    }

    private Bitmap cover() {
        MediaMetadata m = metadata();
        if (m == null) return null;
        Bitmap b = m.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART);
        if (b == null) b = m.getBitmap(MediaMetadata.METADATA_KEY_ART);
        if (b == null) b = m.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON);
        return b;
    }

    private boolean playing() {
        try {
            PlaybackState s = controller == null ? null : controller.getPlaybackState();
            return s != null && (s.getState() == PlaybackState.STATE_PLAYING ||
                    s.getState() == PlaybackState.STATE_BUFFERING);
        } catch (Exception e) { return false; }
    }

    private long duration() {
        MediaMetadata m = metadata();
        return m == null ? 0 : Math.max(0, m.getLong(MediaMetadata.METADATA_KEY_DURATION));
    }

    private long position() {
        try {
            PlaybackState s = controller == null ? null : controller.getPlaybackState();
            if (s == null) return 0;
            long p = s.getPosition();
            if (s.getState() == PlaybackState.STATE_PLAYING) {
                long delta = Math.max(0, System.currentTimeMillis() - s.getLastPositionUpdateTime());
                p += (long) (delta * s.getPlaybackSpeed());
            }
            long d = duration();
            return d > 0 ? Math.max(0, Math.min(d, p)) : Math.max(0, p);
        } catch (Exception e) { return 0; }
    }

    private void transport(int action) {
        if (controller == null) { chooseSource(); return; }
        try {
            MediaController.TransportControls t = controller.getTransportControls();
            if (action == 0) t.skipToPrevious();
            else if (action == 1) { if (playing()) t.pause(); else t.play(); }
            else if (action == 2) t.skipToNext();
        } catch (Exception ignored) { }
        redraw();
    }

    private void seek(float fraction) {
        long d = duration();
        if (controller != null && d > 0) {
            try { controller.getTransportControls().seekTo((long) (d * Math.max(0, Math.min(1, fraction)))); }
            catch (Exception ignored) { }
        }
        redraw();
    }

    private int volume() { return audio.getStreamVolume(AudioManager.STREAM_MUSIC); }
    private int maxVolume() { return Math.max(1, audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)); }

    private void setVolume(int value) {
        int v = Math.max(0, Math.min(maxVolume(), value));
        try { audio.setStreamVolume(AudioManager.STREAM_MUSIC, v, 0); } catch (Exception ignored) { }
        redraw();
    }

    private String time(long ms) {
        long sec = Math.max(0, ms / 1000);
        return String.format(Locale.US, "%02d:%02d", sec / 60, sec % 60);
    }

    private void chooseSource() {
        refreshSessions();
        if (sessions.isEmpty()) {
            new AlertDialog.Builder(this).setTitle("NO MEDIA SESSION")
                    .setMessage(hasMediaAccess()
                            ? "Start playback in a music app, then return here. The app must publish an Android media session."
                            : "Notification access is required to discover music sessions.")
                    .setPositiveButton(hasMediaAccess() ? "OK" : "OPEN SETTINGS", (d, w) -> {
                        if (!hasMediaAccess()) showMediaAccessDialog();
                    }).setNegativeButton("CLOSE", null).show();
            return;
        }
        String[] labels = new String[sessions.size()];
        int checked = 0;
        for (int i = 0; i < sessions.size(); i++) {
            MediaController c = sessions.get(i);
            String app = c.getPackageName();
            CharSequence name = app;
            try {
                name = getPackageManager().getApplicationLabel(
                        getPackageManager().getApplicationInfo(app, 0));
            } catch (Exception ignored) { }
            labels[i] = name + (c.getPlaybackState() != null &&
                    c.getPlaybackState().getState() == PlaybackState.STATE_PLAYING ? "  •  PLAYING" : "");
            if (c == controller) checked = i;
        }
        new AlertDialog.Builder(this).setTitle("SELECT MUSIC SOURCE")
                .setSingleChoiceItems(labels, checked, (dialog, which) -> {
                    MediaController selected = sessions.get(which);
                    prefs.edit().putString(KEY_SOURCE, selected.getPackageName()).apply();
                    unregisterController();
                    controller = selected;
                    try { controller.registerCallback(mediaCallback); callbackRegistered = true; }
                    catch (Exception ignored) { }
                    dialog.dismiss();
                    redraw();
                }).setNegativeButton("CANCEL", null).show();
    }

    private void openMusicApp() {
        if (controller != null) {
            try {
                Intent launch = getPackageManager().getLaunchIntentForPackage(controller.getPackageName());
                if (launch != null) { startActivity(launch); return; }
            } catch (Exception ignored) { }
        }
        chooseSource();
    }

    private void showSettings() {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(24, 12, 24, 4);
        final AlertDialog[] settingsDialog = new AlertDialog[1];
        Button source = new Button(this);
        source.setText("SELECT MUSIC SOURCE");
        layout.addView(source, new LinearLayout.LayoutParams(-1, -2));
        source.setOnClickListener(v -> {
            if (settingsDialog[0] != null) settingsDialog[0].dismiss();
            chooseSource();
        });

        Switch keep = new Switch(this);
        keep.setText("Keep screen awake");
        keep.setTextColor(Color.WHITE);
        keep.setPadding(4, 18, 4, 18);
        keep.setChecked(prefs.getBoolean(KEY_KEEP, true));
        layout.addView(keep);
        keep.setOnCheckedChangeListener((b, checked) -> {
            prefs.edit().putBoolean(KEY_KEEP, checked).apply();
            applyKeepScreen();
        });

        Switch animations = new Switch(this);
        animations.setText("Animated equalizer and controls");
        animations.setTextColor(Color.WHITE);
        animations.setPadding(4, 18, 4, 18);
        animations.setChecked(prefs.getBoolean(KEY_ANIM, true));
        layout.addView(animations);
        animations.setOnCheckedChangeListener((b, checked) -> {
            prefs.edit().putBoolean(KEY_ANIM, checked).apply();
            redraw();
        });

        TextView brightnessLabel = new TextView(this);
        brightnessLabel.setText("SCREEN BRIGHTNESS");
        brightnessLabel.setTextColor(Color.WHITE);
        brightnessLabel.setPadding(4, 18, 4, 4);
        layout.addView(brightnessLabel);
        SeekBar brightness = new SeekBar(this);
        brightness.setMax(100);
        brightness.setProgress(prefs.getInt(KEY_BRIGHTNESS, 100));
        layout.addView(brightness);
        brightness.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar bar, int value, boolean fromUser) {
                if (fromUser) setBrightness(value);
            }
            @Override public void onStartTrackingTouch(SeekBar bar) { }
            @Override public void onStopTrackingTouch(SeekBar bar) { }
        });

        Button access = new Button(this);
        access.setText(hasMediaAccess() ? "NOTIFICATION ACCESS: ENABLED" : "GRANT NOTIFICATION ACCESS");
        layout.addView(access, new LinearLayout.LayoutParams(-1, -2));
        access.setOnClickListener(v -> {
            try { startActivity(new Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS")); }
            catch (Exception e) { startActivity(new Intent(Settings.ACTION_SETTINGS)); }
        });

        AlertDialog dialog = new AlertDialog.Builder(this).setTitle("PIONEER SETTINGS")
                .setView(layout).setPositiveButton("DONE", null).create();
        settingsDialog[0] = dialog;
        dialog.show();
        if (dialog.getWindow() != null) dialog.getWindow().setBackgroundDrawableResource(android.R.color.black);
    }

    private void applySavedBrightness() {
        setBrightness(prefs.getInt(KEY_BRIGHTNESS, 100));
    }

    private void setBrightness(int value) {
        int v = Math.max(5, Math.min(100, value));
        prefs.edit().putInt(KEY_BRIGHTNESS, v).apply();
        WindowManager.LayoutParams lp = getWindow().getAttributes();
        lp.screenBrightness = v / 100f;
        getWindow().setAttributes(lp);
    }

    private class PlayerView extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF seekRect = new RectF();
        private boolean draggingSeek = false, draggingVolume = false;
        private float lastVolumeAngle = 0f;
        private long downTime;
        private float downX, downY;

        PlayerView(Context context) { super(context); setLayerType(View.LAYER_TYPE_SOFTWARE, null); }

        private void fill(int color) {
            p.setColor(color); p.setStyle(Paint.Style.FILL); p.setShader(null);
            p.clearShadowLayer();
        }
        private void text(Canvas c, String value, float x, float y, float size, int color, boolean bold) {
            fill(color);
            p.setTextSize(size);
            p.setTypeface(Typeface.create("sans-serif", bold ? Typeface.BOLD : Typeface.NORMAL));
            c.drawText(value, x, y, p);
        }
        private void centered(Canvas c, String value, float x, float y, float size, int color, boolean bold) {
            p.setTextSize(size);
            p.setTypeface(Typeface.create("sans-serif", bold ? Typeface.BOLD : Typeface.NORMAL));
            text(c, value, x - p.measureText(value) / 2f, y, size, color, bold);
        }
        private String shorten(String s, int max) {
            if (s == null) return "";
            return s.length() > max ? s.substring(0, max - 1) + "…" : s;
        }

        @Override protected void onDraw(Canvas raw) {
            super.onDraw(raw);
            float sx = getWidth() / 960f, sy = getHeight() / 540f;
            Canvas c = raw;
            c.save();
            c.scale(sx, sy);
            p.setShader(new LinearGradient(0, 0, 0, 540,
                    Color.rgb(8, 28, 49), Color.rgb(1, 5, 13), Shader.TileMode.CLAMP));
            c.drawRect(0, 0, 960, 540, p);
            p.setShader(null);

            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(2); p.setColor(Color.rgb(18, 111, 165));
            c.drawRoundRect(12, 12, 948, 528, 17, 17, p);
            p.setStyle(Paint.Style.FILL);

            p.setShadowLayer(12, 0, 0, Color.rgb(24, 165, 230));
            text(c, "PIONEER", 34, 55, 28, Color.rgb(87, 211, 255), true);
            p.clearShadowLayer();
            text(c, "BLUE  /  DIGITAL MEDIA RECEIVER", 205, 53, 13, Color.rgb(119, 184, 214), false);
            text(c, controller == null ? "NO SOURCE" : "MEDIA SESSION", 758, 48, 12,
                    controller == null ? Color.rgb(210, 150, 85) : Color.rgb(64, 196, 240), true);
            // Settings touch target
            p.setColor(Color.rgb(11, 49, 75)); c.drawCircle(914, 40, 20, p);
            centered(c, "⚙", 914, 47, 20, Color.rgb(110, 210, 245), true);

            p.setColor(Color.rgb(9, 34, 56)); c.drawRoundRect(28, 78, 700, 405, 12, 12, p);
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(1); p.setColor(Color.rgb(19, 101, 147));
            c.drawRoundRect(28, 78, 700, 405, 12, 12, p); p.setStyle(Paint.Style.FILL);

            Bitmap art = cover();
            if (art != null && !art.isRecycled()) {
                p.setColor(Color.WHITE); p.setFilterBitmap(true);
                c.drawBitmap(art, null, new RectF(48, 103, 250, 305), p);
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(1); p.setColor(Color.rgb(65, 175, 220));
                c.drawRoundRect(48, 103, 250, 305, 7, 7, p); p.setStyle(Paint.Style.FILL);
            } else {
                p.setShader(new LinearGradient(48, 103, 250, 305,
                        Color.rgb(0, 89, 145), Color.rgb(0, 13, 30), Shader.TileMode.CLAMP));
                c.drawRoundRect(48, 103, 250, 305, 8, 8, p); p.setShader(null);
                centered(c, "♪", 149, 226, 68, Color.rgb(52, 202, 255), true);
                centered(c, "NO ARTWORK", 149, 278, 11, Color.rgb(93, 162, 193), true);
            }

            text(c, "NOW PLAYING", 278, 125, 12, Color.rgb(83, 185, 223), true);
            p.setShadowLayer(7, 0, 0, Color.rgb(20, 150, 220));
            text(c, shorten(title(), 29), 278, 177, 26, Color.rgb(225, 247, 255), true);
            p.clearShadowLayer();
            text(c, shorten(artist(), 36), 278, 211, 18, Color.rgb(111, 188, 218), false);
            String source = controller == null ? "START MUSIC ON YOUR PHONE" : controller.getPackageName();
            text(c, "SOURCE  /  " + shorten(source.toUpperCase(Locale.US), 31), 278, 253, 10,
                    Color.rgb(66, 143, 179), true);

            long d = duration(), pos = position();
            text(c, time(pos), 278, 301, 12, Color.rgb(133, 198, 222), false);
            String total = d > 0 ? time(d) : "--:--";
            p.setTextSize(12); p.setTypeface(Typeface.DEFAULT);
            text(c, total, 650 - p.measureText(total), 301, 12, Color.rgb(133, 198, 222), false);
            seekRect.set(278, 316, 650, 324);
            p.setColor(Color.rgb(17, 63, 88)); c.drawRoundRect(seekRect, 4, 4, p);
            if (d > 0) {
                p.setColor(Color.rgb(35, 190, 250));
                c.drawRoundRect(278, 316, 278 + 372 * Math.min(1f, (float) pos / d), 324, 4, 4, p);
                p.setColor(Color.WHITE); c.drawCircle(278 + 372 * Math.min(1f, (float) pos / d), 320, 6, p);
            }
            text(c, playing() ? "▶  PLAYING" : (controller == null ? "WAITING FOR MEDIA SESSION" : "Ⅱ  PAUSED"),
                    278, 365, 11, playing() ? Color.rgb(66, 205, 255) : Color.rgb(91, 150, 180), true);

            // Animated spectrum display
            long now = System.currentTimeMillis();
            for (int i = 0; i < 24; i++) {
                float h = prefs.getBoolean(KEY_ANIM, true)
                        ? 7 + (float) Math.abs(Math.sin(now / 210.0 + i * .71)) * (playing() ? 42 : 5)
                        : 8;
                p.setColor(i % 4 == 0 ? Color.rgb(36, 175, 237) : Color.rgb(12, 91, 139));
                c.drawRoundRect(42 + i * 26, 435 - h, 58 + i * 26, 435, 3, 3, p);
            }

            // Rotary volume control with 270-degree illuminated scale
            p.setColor(Color.rgb(6, 27, 46)); c.drawCircle(820, 250, 112, p);
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(9);
            p.setColor(Color.rgb(13, 64, 94)); c.drawCircle(820, 250, 91, p);
            p.setColor(Color.rgb(31, 185, 244));
            c.drawArc(729, 159, 911, 341, 135, 270f * volume() / maxVolume(), false, p);
            p.setStyle(Paint.Style.FILL);
            p.setShader(new LinearGradient(755, 180, 885, 320,
                    Color.rgb(43, 91, 119), Color.rgb(3, 15, 28), Shader.TileMode.CLAMP));
            c.drawCircle(820, 250, 76, p); p.setShader(null);
            centered(c, "VOLUME", 820, 224, 12, Color.rgb(93, 190, 226), true);
            centered(c, String.valueOf(Math.round(100f * volume() / maxVolume())), 820, 270,
                    31, Color.WHITE, true);
            centered(c, "LEVEL", 820, 292, 10, Color.rgb(91, 164, 194), false);
            centered(c, "−", 730, 375, 19, Color.rgb(72, 160, 195), true);
            centered(c, "+", 910, 375, 19, Color.rgb(72, 160, 195), true);

            drawButton(c, 330, 478, "◀|", false);
            drawButton(c, 480, 478, playing() ? "Ⅱ" : "▶", true);
            drawButton(c, 630, 478, "|▶", false);
            text(c, "PIONEER BLUE PLAYER  •  TOUCH TO CONTROL", 34, 510, 10,
                    Color.rgb(47, 118, 154), false);
            text(c, "SOURCE", 790, 470, 10, Color.rgb(52, 133, 168), true);
            c.restore();
        }

        private void drawButton(Canvas c, float x, float y, String label, boolean main) {
            p.setColor(main ? Color.rgb(8, 63, 94) : Color.rgb(7, 36, 58));
            c.drawCircle(x, y, main ? 32 : 27, p);
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(main ? 3 : 2);
            p.setColor(Color.rgb(27, 153, 207)); c.drawCircle(x, y, main ? 32 : 27, p);
            p.setStyle(Paint.Style.FILL);
            centered(c, label, x, y + 7, main ? 22 : 18, Color.rgb(135, 224, 255), true);
        }

        private float angle(float x, float y) {
            return (float) Math.toDegrees(Math.atan2(y - 250f, x - 820f));
        }

        private float normalizeDelta(float delta) {
            while (delta > 180) delta -= 360;
            while (delta < -180) delta += 360;
            return delta;
        }

        @Override public boolean onTouchEvent(MotionEvent event) {
            float x = event.getX() * 960f / getWidth();
            float y = event.getY() * 540f / getHeight();
            int action = event.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) {
                downX = x; downY = y; downTime = System.currentTimeMillis();
                if (x > 880 && y < 70) { showSettings(); return true; }
                if (y > 440 && y < 520) {
                    if (x < 405) transport(0);
                    else if (x < 555) transport(1);
                    else transport(2);
                    return true;
                }
                if (x > 700 && y > 130 && y < 380) {
                    float dist = (float) Math.hypot(x - 820, y - 250);
                    if (dist < 120) {
                        draggingVolume = true;
                        lastVolumeAngle = angle(x, y);
                        return true;
                    }
                    if (x < 770) { setVolume(volume() - 1); return true; }
                    if (x > 870) { setVolume(volume() + 1); return true; }
                }
                if (x > 270 && x < 670 && y > 300 && y < 342) {
                    draggingSeek = true; seek((x - 278) / 372f); return true;
                }
                if (x > 750 && y > 440) { chooseSource(); return true; }
                if (x > 280 && x < 700 && y > 90 && y < 290) {
                    if (System.currentTimeMillis() - downTime < 500) openMusicApp();
                }
                return true;
            }
            if (action == MotionEvent.ACTION_MOVE) {
                if (draggingVolume) {
                    float a = angle(x, y);
                    float delta = normalizeDelta(a - lastVolumeAngle);
                    lastVolumeAngle = a;
                    int step = Math.round(delta / 270f * maxVolume());
                    if (step != 0) setVolume(volume() + step);
                    return true;
                }
                if (draggingSeek) { seek((x - 278) / 372f); return true; }
            }
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                draggingVolume = false; draggingSeek = false;
                return true;
            }
            return true;
        }
    }
}
