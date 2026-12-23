package com.uitdrinkapp.app.ui.common;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.Fragment;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.uitdrinkapp.app.R;
import com.uitdrinkapp.app.data.repository.AuthRepository;
import com.uitdrinkapp.app.data.repository.RepositoryProvider;
import com.uitdrinkapp.app.data.repository.SupabaseAuthRepository;
import com.uitdrinkapp.app.ui.auth.ForgotPasswordDialog;
import com.uitdrinkapp.app.utils.Background;

/** "Đổi mật khẩu" on the buyer and seller profiles; the one password covers both roles. Supabase only. */
public final class ChangePasswordDialog {
    private ChangePasswordDialog() { }

    public static void show(Fragment fragment) {
        Context context = fragment.requireContext();
        AuthRepository auth = RepositoryProvider.get(context).auth();
        View content = LayoutInflater.from(context).inflate(R.layout.dialog_change_password, null);
        AlertDialog dialog = new MaterialAlertDialogBuilder(context)
                .setTitle(R.string.pw_title)
                .setView(content)
                .setNegativeButton(R.string.pw_cancel, null)
                .setPositiveButton(R.string.pw_confirm, null) // set below so errors keep the dialog open
                .show();
        content.findViewById(R.id.tv_pw_forgot).setOnClickListener(v -> {
            dialog.dismiss();
            ForgotPasswordDialog.show(fragment, "");
        });
        EditText current = content.findViewById(R.id.et_current_password);
        EditText fresh = content.findViewById(R.id.et_new_password);
        EditText confirm = content.findViewById(R.id.et_confirm_new_password);
        Button ok = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
        ok.setOnClickListener(v -> {
            if (!(auth instanceof SupabaseAuthRepository)) {
                Toast.makeText(context, R.string.forgot_unavailable, Toast.LENGTH_LONG).show();
                return;
            }
            String oldPassword = current.getText().toString();
            String newPassword = fresh.getText().toString();
            current.setError(oldPassword.isEmpty() ? context.getString(R.string.vy_error_required) : null);
            fresh.setError(newPassword.length() < 6 ? context.getString(R.string.vy_error_password_short) : null);
            confirm.setError(newPassword.equals(confirm.getText().toString())
                    ? null : context.getString(R.string.vy_error_password_mismatch));
            if (current.getError() != null || fresh.getError() != null || confirm.getError() != null) return;
            ok.setEnabled(false);
            Background.run(() -> {
                ((SupabaseAuthRepository) auth).changePassword(oldPassword, newPassword);
                return null;
            }, (unused, error) -> {
                ok.setEnabled(true);
                if (error != null) {
                    (ForgotPasswordDialog.isNewPasswordError(error) ? fresh : current)
                            .setError(Background.messageOf(error));
                    return;
                }
                dialog.dismiss();
                if (fragment.getView() != null) {
                    Toast.makeText(context, R.string.forgot_done_signed_in, Toast.LENGTH_LONG).show();
                }
            });
        });
    }
}
