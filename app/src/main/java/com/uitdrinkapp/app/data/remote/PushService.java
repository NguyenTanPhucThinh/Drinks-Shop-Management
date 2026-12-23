package com.uitdrinkapp.app.data.remote;

import androidx.annotation.NonNull;

import com.google.firebase.messaging.FirebaseMessagingService;
import com.google.firebase.messaging.RemoteMessage;
import com.uitdrinkapp.app.data.model.Notification;
import com.uitdrinkapp.app.data.model.User;
import com.uitdrinkapp.app.data.repository.RepositoryProvider;
import com.uitdrinkapp.app.ui.common.OrderSystemNotifications;

import org.json.JSONObject;

/** Receives FCM data messages sent by supabase/functions/_shared/push.ts. */
public final class PushService extends FirebaseMessagingService {
    @Override public void onNewToken(@NonNull String token) {
        RepositoryProvider.get(this); // sets up the Supabase client PushMessaging sends with
        PushMessaging.send(token);
    }

    @Override public void onMessageReceived(@NonNull RemoteMessage message) {
        // The data keys are the Notification columns, the same names Notification.fromJson reads.
        Notification notice = Notification.fromJson(new JSONObject(message.getData()));
        User user = RepositoryProvider.get(this).auth().getCurrentUser();
        // A device whose token was not unlinked yet (logged out offline) must not show someone else's notice.
        if (user == null || !user.id.equals(notice.recipientId)) return;
        // Same tag as the Realtime path, so a notice that arrives both ways shows once.
        OrderSystemNotifications.arrived(this, notice);
    }
}
