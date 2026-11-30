package com.uitdrinkapp.app.utils;

import android.content.Context;
import android.content.SharedPreferences;
import androidx.appcompat.app.AppCompatDelegate;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

public final class ThemeManager {
    private static final String PREF_NAME = "app_theme_prefs";
    private static final String KEY_THEME_MODE = "theme_mode";

    public static final int MODE_SYSTEM = 0;
    public static final int MODE_LIGHT = 1;
    public static final int MODE_DARK = 2;

    private ThemeManager() {}

    public static int getThemeMode(Context context) {
        SharedPreferences prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
        return prefs.getInt(KEY_THEME_MODE, MODE_SYSTEM);
    }

    public static void setThemeMode(Context context, int mode) {
        SharedPreferences prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
        prefs.edit().putInt(KEY_THEME_MODE, mode).apply();
        applyTheme(context);
    }

    public static void applyTheme(Context context) {
        int mode = getThemeMode(context);
        int nightMode;
        switch (mode) {
            case MODE_LIGHT:
                nightMode = AppCompatDelegate.MODE_NIGHT_NO;
                break;
            case MODE_DARK:
                nightMode = AppCompatDelegate.MODE_NIGHT_YES;
                break;
            case MODE_SYSTEM:
            default:
                nightMode = AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM;
                break;
        }
        AppCompatDelegate.setDefaultNightMode(nightMode);
    }

    public static String getThemeModeName(int mode) {
        switch (mode) {
            case MODE_LIGHT:
                return "Chế độ sáng";
            case MODE_DARK:
                return "Chế độ tối";
            case MODE_SYSTEM:
            default:
                return "Theo hệ thống";
        }
    }

    public static void showThemeSelectionDialog(Context context, Runnable onThemeChanged) {
        int currentMode = getThemeMode(context);
        String[] items = new String[] {
                "Theo hệ thống",
                "Chế độ sáng",
                "Chế độ tối"
        };

        new MaterialAlertDialogBuilder(context)
                .setTitle("Chọn giao diện")
                .setSingleChoiceItems(items, currentMode, (dialog, which) -> {
                    dialog.dismiss();
                    setThemeMode(context, which);
                    if (onThemeChanged != null) {
                        onThemeChanged.run();
                    }
                })
                .setNegativeButton("Hủy", null)
                .show();
    }
}
