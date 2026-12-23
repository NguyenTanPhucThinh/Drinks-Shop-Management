package com.uitdrinkapp.app.ui.common;

import android.view.View;
import android.view.animation.AlphaAnimation;
import android.view.animation.Animation;

/** Grey placeholder rows (layout view_skeleton_list) that pulse while a list loads. */
public final class Skeleton {
    private Skeleton() {}

    public static void show(View skeleton, boolean loading) {
        if (loading == (skeleton.getVisibility() == View.VISIBLE)) return;
        if (loading) {
            AlphaAnimation pulse = new AlphaAnimation(1f, 0.4f);
            pulse.setDuration(700);
            pulse.setRepeatMode(Animation.REVERSE);
            pulse.setRepeatCount(Animation.INFINITE);
            skeleton.setVisibility(View.VISIBLE);
            skeleton.startAnimation(pulse);
        } else {
            skeleton.clearAnimation();
            skeleton.setVisibility(View.GONE);
        }
    }
}
