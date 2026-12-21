package com.uitdrinkapp.app.ui.customer.order;

import android.app.Dialog;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.DefaultLifecycleObserver;
import androidx.lifecycle.LifecycleOwner;

final class ViewDialogs {
    private ViewDialogs() { }

    /** Closes the dialog with its screen, which can go away under it when the seller clears the table. */
    static void show(Fragment fragment, Dialog dialog) {
        fragment.getViewLifecycleOwner().getLifecycle().addObserver(new DefaultLifecycleObserver() {
            @Override public void onDestroy(LifecycleOwner owner) { dialog.dismiss(); }
        });
        dialog.show();
    }
}
