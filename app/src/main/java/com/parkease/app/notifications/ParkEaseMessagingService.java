package com.parkease.app.notifications;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.firebase.messaging.FirebaseMessagingService;
import com.google.firebase.messaging.RemoteMessage;

/** Receives notifications sent by a trusted Firebase backend when FCM is configured. */
public class ParkEaseMessagingService extends FirebaseMessagingService {

    @Override
    public void onNewToken(@NonNull String token) {
        FcmTokenManager.save(this, token);
    }

    @Override
    public void onMessageReceived(@NonNull RemoteMessage message) {
        RemoteMessage.Notification notification = message.getNotification();
        String title = dataOrNotification(message, "title",
                notification == null ? null : notification.getTitle());
        String body = dataOrNotification(message, "message",
                dataOrNotification(message, "body", notification == null ? null : notification.getBody()));
        if (title == null || body == null) return;
        int id = message.getMessageId() == null ? title.hashCode() : message.getMessageId().hashCode();
        ParkEaseNotificationPresenter.show(this, id, title, body);
    }

    @Nullable
    private static String dataOrNotification(@NonNull RemoteMessage message, @NonNull String key,
                                             @Nullable String fallback) {
        String value = message.getData().get(key);
        return value == null || value.trim().isEmpty() ? fallback : value;
    }
}
