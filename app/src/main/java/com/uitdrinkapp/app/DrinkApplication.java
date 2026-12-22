package com.uitdrinkapp.app;

import com.uitdrinkapp.app.data.remote.PushMessaging;

import android.app.Application;
import com.uitdrinkapp.app.utils.ThemeManager;

public final class DrinkApplication extends Application {
    @Override public void onCreate() {
        super.onCreate();
        // Must run before any activity is attached. Applied in an activity's onCreate, the chosen mode only
        // patches its resources, and Android can undo that later: dark window, light-mode text.
        ThemeManager.applyTheme(this);
        PushMessaging.initFirebase(this); // before FCM delivers anything to PushService
    }
}
