package com.kiyansh1425.pioneerblueplayer;

import android.app.*;
import android.os.*;
import android.content.*;
import android.graphics.*;
import android.media.AudioManager;
import android.media.MediaMetadata;
import android.media.session.*;
import android.provider.Settings;
import android.service.notification.NotificationListenerService;
import android.view.*;
import android.widget.*;
import java.util.List;
import java.util.Locale;

public class MainActivity extends Activity {
    private AudioManager audio;
    private MediaController controller;
    private PlayerView playerView;
    private final MediaController.Callback callback = new MediaController.Callback() {
        @Override public void onMetadataChanged(MediaMetadata metadata) { refresh(); }
        @Override public void onPlaybackStateChanged(PlaybackState state) { refresh(); }
        @Override public void onSessionDestroyed() { controller = null; refresh(); }
    };

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().getDecorView().setSystemUiVisibility(5894 | 1024 | 512);
        setRequestedOrientation(0);
        audio = (AudioManager)getSystemService(AUDIO_SERVICE);
        playerView = new PlayerView(this);
        setContentView(playerView);
        refresh();
        if (!hasMediaAccess()) new AlertDialog.Builder(this)
            .setTitle("Connect your music")
            .setMessage("Allow notification access so Pioneer Blue Player can read the title, cover art and playback controls from your phone's active music app.")
            .setPositiveButton("OPEN SETTINGS", (d,w) -> startActivity(new Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS")))
            .setNegativeButton("LATER", null).show();
    }

    private boolean hasMediaAccess() {
        String enabled = Settings.Secure.getString(getContentResolver(), "enabled_notification_listeners");
        return enabled != null && enabled.contains(getPackageName());
    }

    @Override protected void onResume() { super.onResume(); refresh(); }
    @Override protected void onDestroy() {
        if (controller != null) controller.unregisterCallback(callback);
        super.onDestroy();
    }

    private void refresh() {
        try {
            if (hasMediaAccess()) {
                MediaSessionManager msm = (MediaSessionManager)getSystemService(MEDIA_SESSION_SERVICE);
                List<MediaController> sessions = msm.getActiveSessions(new ComponentName(this, MediaAccessService.class));
                MediaController best = null;
                for (MediaController c : sessions) {
                    if (c.getPlaybackState() != null && c.getPlaybackState().getState() == PlaybackState.STATE_PLAYING) { best = c; break; }
                    if (best == null) best = c;
                }
                if (best != controller) {
                    if (controller != null) controller.unregisterCallback(callback);
                    controller = best;
                    if (controller != null) controller.registerCallback(callback);
                }
            }
        } catch (Exception ignored) { }
        if (playerView != null) playerView.postInvalidate();
    }

    private String title() {
        if (controller == null || controller.getMetadata() == null) return "NO ACTIVE TRACK";
        CharSequence s = controller.getMetadata().getText(MediaMetadata.METADATA_KEY_TITLE);
        return s == null ? "UNKNOWN TRACK" : s.toString();
    }
    private String artist() {
        if (controller == null || controller.getMetadata() == null) return "Connect a music app";
        CharSequence s = controller.getMetadata().getText(MediaMetadata.METADATA_KEY_ARTIST);
        return s == null ? "Bluetooth / Media session" : s.toString();
    }
    private Bitmap cover() {
        if (controller == null || controller.getMetadata() == null) return null;
        MediaMetadata m = controller.getMetadata();
        Bitmap b = m.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART);
        if (b == null) b = m.getBitmap(MediaMetadata.METADATA_KEY_ART);
        return b;
    }
    private boolean playing() {
        return controller != null && controller.getPlaybackState() != null &&
            controller.getPlaybackState().getState() == PlaybackState.STATE_PLAYING;
    }
    private long duration() {
        return controller != null && controller.getMetadata() != null ?
            controller.getMetadata().getLong(MediaMetadata.METADATA_KEY_DURATION) : 0;
    }
    private long position() {
        if (controller == null || controller.getPlaybackState() == null) return 0;
        return Math.max(0, controller.getPlaybackState().getPosition());
    }
    private void transport(int action) {
        if (controller == null) { refresh(); return; }
        try {
            MediaController.TransportControls t = controller.getTransportControls();
            if (action == 0) t.skipToPrevious();
            if (action == 1) { if (playing()) t.pause(); else t.play(); }
            if (action == 2) t.skipToNext();
        } catch (Exception ignored) { }
        refresh();
    }
    private void seek(float fraction) {
        if (controller != null && duration() > 0) {
            try { controller.getTransportControls().seekTo((long)(duration() * Math.max(0, Math.min(1, fraction)))); } catch (Exception ignored) { }
        }
    }
    private void setVolume(float fraction) {
        int max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
        int value = Math.max(0, Math.min(max, Math.round(fraction * max)));
        audio.setStreamVolume(AudioManager.STREAM_MUSIC, value, 0);
        if (playerView != null) playerView.postInvalidate();
    }
    private int volume() { return audio.getStreamVolume(AudioManager.STREAM_MUSIC); }
    private int maxVolume() { return Math.max(1, audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)); }
    private String time(long ms) {
        long sec = ms / 1000;
        return String.format(Locale.US, "%02d:%02d", sec / 60, sec % 60);
    }

    private class PlayerView extends View {
        Paint p = new Paint(3);
        float sx, sy;
        RectF seekRect = new RectF();
        boolean draggingSeek = false, draggingVolume = false;
        PlayerView(Context c) { super(c); setLayerType(View.LAYER_TYPE_SOFTWARE, null); }
        void paint(Canvas c, int color, float size, boolean bold) {
            p.setColor(color); p.setTextSize(size); p.setTypeface(bold ? Typeface.create("sans-serif", Typeface.BOLD) : Typeface.create("sans-serif", Typeface.NORMAL));
            p.setStyle(Paint.Style.FILL); p.setShadowLayer(0,0,0,Color.TRANSPARENT);
        }
        void glow(Canvas c, int color, float size) { p.setColor(color); p.setTextSize(size); p.setTypeface(Typeface.create("sans-serif",Typeface.BOLD)); p.setShadowLayer(12,0,0,color); }
        @Override protected void onDraw(Canvas raw) {
            super.onDraw(raw);
            Canvas c = raw; c.save(); c.scale(getWidth()/960f, getHeight()/540f);
            c.drawColor(Color.rgb(3,10,20));
            p.setShader(new LinearGradient(0,0,0,540,Color.rgb(7,25,47),Color.rgb(1,5,13),Shader.TileMode.CLAMP));
            c.drawRect(0,0,960,540,p); p.setShader(null);
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(2); p.setColor(Color.rgb(15,104,160)); c.drawRoundRect(12,12,948,528,18,18,p); p.setStyle(Paint.Style.FILL);
            glow(c,Color.rgb(55,202,255),28); c.drawText("PIONEER",34,55,p);
            paint(c,Color.rgb(115,185,218),13,false); c.drawText("BLUE  /  DIGITAL MEDIA RECEIVER",205,53,p);
            paint(c,Color.rgb(70,170,215),13,true); c.drawText("BT AUDIO",805,48,p);
            p.setColor(Color.rgb(11,38,62)); c.drawRoundRect(28,78,700,405,12,12,p);
            p.setStyle(Paint.Style.STROKE); p.setColor(Color.rgb(20,104,151)); p.setStrokeWidth(1); c.drawRoundRect(28,78,700,405,12,12,p); p.setStyle(Paint.Style.FILL);
            Bitmap b = cover();
            if (b != null) { p.setAlpha(255); c.drawBitmap(b,null,new RectF(48,103,250,305),p); }
            else {
                p.setShader(new LinearGradient(48,103,250,305,Color.rgb(0,75,130),Color.rgb(0,17,39),Shader.TileMode.CLAMP));
                c.drawRoundRect(48,103,250,305,8,8,p); p.setShader(null);
                paint(c,Color.rgb(40,195,255),50,true); c.drawText("♪",112,225,p);
                paint(c,Color.rgb(76,153,190),11,true); c.drawText("NO ARTWORK",96,278,p);
            }
            paint(c,Color.rgb(80,180,220),12,true); c.drawText("NOW PLAYING",278,125,p);
            glow(c,Color.rgb(220,248,255),27); String t = title(); if (t.length()>27) t=t.substring(0,26)+"…"; c.drawText(t,278,177,p);
            paint(c,Color.rgb(99,183,215),19,false); String a=artist(); if(a.length()>34)a=a.substring(0,33)+"…"; c.drawText(a,278,211,p);
            paint(c,Color.rgb(54,130,168),11,true); c.drawText("SOURCE  /  ANDROID MEDIA SESSION",278,253,p);
            long d=duration(), pos=position();
            paint(c,Color.rgb(112,185,215),12,false); c.drawText(time(pos),278,301,p); c.drawText(time(d),632,301,p);
            seekRect.set(278,316,650,324); p.setColor(Color.rgb(17,65,92)); c.drawRoundRect(seekRect,4,4,p);
            if(d>0){p.setColor(Color.rgb(42,197,255)); c.drawRoundRect(278,316,278+372*Math.min(1f,(float)pos/d),324,4,4,p);}
            paint(c,Color.rgb(80,162,198),11,true); c.drawText(playing()?"PLAYING":"READY / PAUSED",278,365,p);
            // Animated equalizer
            for(int i=0;i<24;i++){float h=8+(float)(Math.abs(Math.sin(System.currentTimeMillis()/230.0+i*.72))* (playing()?42:7)); p.setColor(i%3==0?Color.rgb(25,160,230):Color.rgb(12,85,135)); c.drawRoundRect(42+i*26,435-h,58+i*26,435,3,3,p);}
            // Rotary volume dial
            p.setColor(Color.rgb(8,34,57)); c.drawCircle(820,250,112,p);
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(9); p.setColor(Color.rgb(14,68,99)); c.drawCircle(820,250,91,p);
            p.setColor(Color.rgb(28,185,245)); p.setStrokeWidth(5); c.drawArc(729,159,911,341,135,270f*volume()/maxVolume(),false,p); p.setStyle(Paint.Style.FILL);
            p.setShader(new LinearGradient(755,180,885,320,Color.rgb(35,83,111),Color.rgb(4,15,27),Shader.TileMode.CLAMP)); c.drawCircle(820,250,76,p); p.setShader(null);
            paint(c,Color.rgb(75,182,224),12,true); c.drawText("VOLUME",790,225,p);
            glow(c,Color.WHITE,30); c.drawText(String.valueOf(Math.round(100f*volume()/maxVolume())),793,270,p);
            paint(c,Color.rgb(80,160,197),11,false); c.drawText("LEVEL",798,292,p);
            // Transport buttons
            button(c,330,478,"|◀"); button(c,480,478,playing()?"Ⅱ":"▶"); button(c,630,478,"▶|");
            paint(c,Color.rgb(45,113,150),10,false); c.drawText("PIONEER BLUE PLAYER  •  TOUCH TO CONTROL",34,510,p);
            c.restore();
            postInvalidateDelayed(500);
        }
        void button(Canvas c,float x,float y,String s) {
            p.setColor(Color.rgb(7,38,62)); c.drawCircle(x,y,28,p);
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(2); p.setColor(Color.rgb(22,150,205)); c.drawCircle(x,y,28,p); p.setStyle(Paint.Style.FILL);
            paint(c,Color.rgb(115,220,255),21,true); c.drawText(s,x-p.measureText(s)/2,y+7,p);
        }
        @Override public boolean onTouchEvent(android.view.MotionEvent e) {
            float x=e.getX()*960f/getWidth(), y=e.getY()*540f/getHeight();
            if(e.getAction()==MotionEvent.ACTION_DOWN) {
                if(y>450 && y<515) { if(x<405)transport(0); else if(x<555)transport(1); else transport(2); return true; }
                if(x>710 && y>135 && y<365) { draggingVolume=true; setVolume(1f-(y-135)/230f); return true; }
                if(x>270 && x<670 && y>300 && y<340) { draggingSeek=true; seek((x-278)/372f); return true; }
            }
            if(e.getAction()==MotionEvent.ACTION_MOVE) {
                if(draggingVolume){setVolume(1f-(y-135)/230f);return true;}
                if(draggingSeek){seek((x-278)/372f);return true;}
            }
            if(e.getAction()==MotionEvent.ACTION_UP){draggingVolume=false;draggingSeek=false;return true;}
            return true;
        }
    }
}
