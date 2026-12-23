package com.uitdrinkapp.app.ui.auth;

import android.view.View;
import android.widget.Button;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.Fragment;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.uitdrinkapp.app.R;
import com.uitdrinkapp.app.data.model.User;
import com.uitdrinkapp.app.data.repository.AuthRepository;
import com.uitdrinkapp.app.data.repository.RepositoryProvider;
import com.uitdrinkapp.app.data.repository.SupabaseAuthRepository;
import com.uitdrinkapp.app.databinding.DialogForgotPasswordBinding;
import com.uitdrinkapp.app.utils.Background;

/** "Quên mật khẩu?": email → 6-digit code from Supabase → new password. Supabase only. */
public final class ForgotPasswordDialog {
    private ForgotPasswordDialog() { }

    /** Signed in: the code goes to the account's own email and the session is kept. */
    public static void show(Fragment fragment, String email) {
        AuthRepository auth = RepositoryProvider.get(fragment.requireContext()).auth();
        if (!(auth instanceof SupabaseAuthRepository)) {
            Toast.makeText(fragment.requireContext(), R.string.forgot_unavailable, Toast.LENGTH_LONG).show();
            return;
        }
        SupabaseAuthRepository supabase = (SupabaseAuthRepository) auth;
        DialogForgotPasswordBinding views = DialogForgotPasswordBinding.inflate(fragment.getLayoutInflater());
        User me = auth.getCurrentUser();
        views.etForgotEmail.setText(me != null ? me.email : email);
        views.etForgotEmail.setEnabled(me == null); // another email would put someone else's session on this device
        AlertDialog dialog = new MaterialAlertDialogBuilder(fragment.requireContext())
                .setTitle(R.string.forgot_title)
                .setView(views.getRoot())
                .setNegativeButton(R.string.pw_cancel, null)
                .setPositiveButton(R.string.forgot_send, null) // set below so errors keep the dialog open
                .show();
        Button ok = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
        ok.setOnClickListener(v -> {
            String mail = text(views.etForgotEmail);
            if (!mail.contains("@")) { views.tilForgotEmail.setError(fragment.getString(R.string.vy_error_email)); return; }
            views.tilForgotEmail.setError(null);
            boolean codeSent = views.tilForgotCode.getVisibility() == View.VISIBLE;
            if (!codeSent) {
                ok.setEnabled(false);
                Background.run(() -> { supabase.sendPasswordResetCode(mail); return null; }, (unused, error) -> {
                    ok.setEnabled(true);
                    if (error != null) { views.tilForgotEmail.setError(Background.messageOf(error)); return; }
                    views.tvForgotMessage.setText(fragment.getString(R.string.forgot_step_code, mail));
                    views.etForgotEmail.setEnabled(false);
                    views.tilForgotCode.setVisibility(View.VISIBLE);
                    views.tilForgotPassword.setVisibility(View.VISIBLE);
                    ok.setText(R.string.forgot_save);
                });
                return;
            }
            String code = text(views.etForgotCode);
            String password = views.etForgotPassword.getText() == null ? "" : views.etForgotPassword.getText().toString();
            views.tilForgotCode.setError(code.isEmpty() ? fragment.getString(R.string.vy_error_required) : null);
            views.tilForgotPassword.setError(password.length() < 6
                    ? fragment.getString(R.string.vy_error_password_short) : null);
            if (code.isEmpty() || password.length() < 6) return;
            ok.setEnabled(false);
            Background.run(() -> { supabase.resetPassword(mail, code, password); return null; }, (unused, error) -> {
                ok.setEnabled(true);
                if (error != null) { views.tilForgotCode.setError(Background.messageOf(error)); return; }
                dialog.dismiss();
                if (fragment.getView() != null) {
                    Toast.makeText(fragment.requireContext(), me != null ? R.string.forgot_done_signed_in : R.string.forgot_done,
                            Toast.LENGTH_LONG).show();
                }
            });
        });
    }

    private static String text(android.widget.EditText field) {
        return field.getText() == null ? "" : field.getText().toString().trim();
    }
}
