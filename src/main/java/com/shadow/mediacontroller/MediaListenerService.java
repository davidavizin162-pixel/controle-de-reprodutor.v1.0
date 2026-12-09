package com.shadow.mediacontroller;

import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;

public class MediaListenerService extends NotificationListenerService {
    @Override
    public void onNotificationPosted(StatusBarNotification sbn) {
        // Mantém o serviço vinculado ao sistema para permitir o MediaSessionManager
    }

    @Override
    public void onNotificationRemoved(StatusBarNotification sbn) {
    }
}
