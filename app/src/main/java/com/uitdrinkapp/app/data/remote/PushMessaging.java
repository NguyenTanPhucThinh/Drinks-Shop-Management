package com.uitdrinkapp.app.data.remote;

import android.content.Context;
import android.util.Log;

import com.google.firebase.FirebaseApp;
import com.google.firebase.FirebaseOptions;
import com.google.firebase.messaging.FirebaseMessaging;
import com.uitdrinkapp.app.BuildConfig;
import com.uitdrinkapp.app.data.model.User;
import com.uitdrinkapp.app.utils.Background;

import java.util.function.Supplier;

/**
 * Push notifications when the app is closed: this device's FCM token is tied to the signed-in profile
 * through the register-push-token Edge Function, and the Edge Functions push each new notice to it.
 * Firebase is set up from the four FIREBASE_* values in local.properties; without them nothing here runs.
 */
public final class PushMessaging {
    private static final String TAG = "PushMessaging";
    private static volatile boolean enabled;
    private static volatile SupabaseClient client;
    private static volatile Supplier<User> currentUser;

    private PushMessaging() { }

    /** From Application.onCreate, before FCM can call PushService. */
    public static void initFirebase(Context context) {
        if (BuildConfig.FIREBASE_API_KEY.isEmpty() || BuildConfig.FIREBASE_APP_ID.isEmpty()
                || BuildConfig.FIREBASE_PROJECT_ID.isEmpty() || BuildConfig.FIREBASE_SENDER_ID.isEmpty()
                || BuildConfig.SUPABASE_URL.isEmpty()) return;
        try {
            if (FirebaseApp.getApps(context).isEmpty()) {
                FirebaseApp.initializeApp(context, new FirebaseOptions.Builder()
                        .setApiKey(BuildConfig.FIREBASE_API_KEY)
                        .setApplicationId(BuildConfig.FIREBASE_APP_ID)
                        .setProjectId(BuildConfig.FIREBASE_PROJECT_ID)
                        .setGcmSenderId(BuildConfig.FIREBASE_SENDER_ID)
                        .build());
            }
            enabled = true;
        } catch (RuntimeException e) {
            Log.w(TAG, "Firebase is not set up; no push notifications", e);
        }
    }

    /** Called once Supabase is in use, so tokens can be sent for the signed-in profile. */
    public static void attach(SupabaseClient supabase, Supplier<User> user) {
        client = supabase;
        currentUser = user;
    }

    /**
     * After sign-in (the profile is passed in: it does not count as signed in yet) and on app start.
     * Failures are ignored: the next start retries.
     */
    public static void register(User user) {
        if (!enabled || client == null || user == null) return;
        try {
            FirebaseMessaging.getInstance().getToken().addOnSuccessListener(token -> send(token, user));
        } catch (RuntimeException e) {
            Log.w(TAG, "No FCM token", e);
        }
    }

    /** When FCM gives this device a new token: tied to whoever is signed in. */
    static void send(String token) {
        send(token, currentUser == null ? null : currentUser.get());
    }

    private static void send(String token, User user) {
        SupabaseClient supabase = client;
        if (supabase == null || user == null || token == null || token.isEmpty()) return;
        Background.run(() -> supabase.function("register-push-token",
                        SupabaseClient.object("token", token, "userId", user.id)),
                (ignored, error) -> { if (error != null) Log.w(TAG, "Token not registered", error); });
    }

    /**
     * On logout the session is already gone, so the token cannot be unlinked on the server. Deleting it at
     * FCM instead makes the next push to it fail, and the server then drops it; PushService also ignores
     * any notice not meant for the signed-in profile.
     */
    public static void unregister() {
        if (!enabled) return;
        try {
            FirebaseMessaging.getInstance().deleteToken();
        } catch (RuntimeException e) {
            Log.w(TAG, "FCM token not deleted", e);
        }
    }
}
