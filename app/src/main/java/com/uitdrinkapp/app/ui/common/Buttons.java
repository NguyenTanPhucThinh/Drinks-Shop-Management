package com.uitdrinkapp.app.ui.common;

import android.widget.TextView;

import com.uitdrinkapp.app.R;

/** Locks a button and shows "Đang xử lý…" while its work runs; false puts the old label back. */
public final class Buttons {
    private Buttons() {}

    public static void busy(TextView button, boolean busy) {
        Object label = button.getTag(R.id.button_label);
        if (busy && label == null) {
            button.setTag(R.id.button_label, button.getText());
            button.setText(R.string.processing);
        } else if (!busy && label != null) {
            button.setText((CharSequence) label);
            button.setTag(R.id.button_label, null);
        }
        button.setEnabled(!busy);
    }
}
