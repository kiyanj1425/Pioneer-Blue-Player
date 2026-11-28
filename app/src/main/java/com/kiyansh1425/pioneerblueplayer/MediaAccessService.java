package com.kiyansh1425.pioneerblueplayer;

import android.content.Intent;
import android.service.notification.NotificationListenerService;

public class MediaAccessService extends NotificationListenerService {
    public static final String ACTION_MEDIA_ACCESS_CHANGED =
            "com.kiyansh1425.pioneerblueplayer.MEDIA_ACCESS_CHANGED";

    @Override public void onListenerConnected() {
        super.onListenerConnected();
        sendBroadcast(new Intent(ACTION_MEDIA_ACCESS_CHANGED).setPackage(getPackageName()));
    }

    @Override public void onListenerDisconnected() {
        super.onListenerDisconnected();
        sendBroadcast(new Intent(ACTION_MEDIA_ACCESS_CHANGED).setPackage(getPackageName()));
    }
}
