package com.uitdrinkapp.app.ui.auth;

import android.content.Context;
import android.view.View;
import android.widget.Button;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.Fragment;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.uitdrinkapp.app.R;
import com.uitdrinkapp.app.data.model.User;
import com.uitdrinkapp.app.data.remote.SupabaseClient.Failure;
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
        Context ctx = fragment.requireContext(); // callbacks may run after a rotation detached the fragment
        AuthRepository auth = RepositoryProvider.get(ctx).auth();
        if (!(auth instanceof SupabaseAuthRepository)) {
            Toast.makeText(ctx, R.string.forgot_unavailable, Toast.LENGTH_LONG).show();
            return;
        }
        SupabaseAuthRepository supabase = (SupabaseAuthRepository) auth;
        DialogForgotPasswordBinding views = DialogForgotPasswordBinding.inflate(fragment.getLayoutInflater());
        User me = auth.getCurrentUser();
        views.etForgotEmail.setText(me != null ? me.email : email);
        views.etForgotEmail.setEnabled(me == null); // another email would put someone else's session on this device
        AlertDialog dialog = new MaterialAlertDialogBuilder(ctx)
                .setTitle(R.string.forgot_title)
                .setView(views.getRoot())
                .setNegativeButton(R.string.pw_cancel, null)
                .setPositiveButton(R.string.forgot_send, null) // set below so errors keep the dialog open
                .show();
        Button ok = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
        boolean[] needCode = {true}; // a code is used up once checked, so a failed save needs a new one
        ok.setOnClickListener(v -> {
            String mail = text(views.etForgotEmail);
            if (!mail.contains("@")) { views.tilForgotEmail.setError(ctx.getString(R.string.vy_error_email)); return; }
            views.tilForgotEmail.setError(null);
            if (needCode[0]) {
                ok.setEnabled(false);
                Background.run(() -> { supabase.sendPasswordResetCode(mail); return null; }, (unused, error) -> {
                    ok.setEnabled(true);
                    if (error != null) { views.tilForgotEmail.setError(Background.messageOf(error)); return; }
                    needCode[0] = false;
                    views.tvForgotMessage.setText(ctx.getString(R.string.forgot_step_code, mail));
                    views.etForgotEmail.setEnabled(false);
                    views.tilForgotCode.setVisibility(View.VISIBLE);
                    views.tilForgotPassword.setVisibility(View.VISIBLE);
                    ok.setText(R.string.forgot_save);
                });
                return;
            }
            String code = text(views.etForgotCode);
            String password = views.etForgotPassword.getText() == null ? "" : views.etForgotPassword.getText().toString();
            views.tilForgotCode.setError(code.isEmpty() ? ctx.getString(R.string.vy_error_required) : null);
            views.tilForgotPassword.setError(password.length() < 6
                    ? ctx.getString(R.string.vy_error_password_short) : null);
            if (code.isEmpty() || password.length() < 6) return;
            ok.setEnabled(false);
            Background.run(() -> { supabase.resetPassword(mail, code, password); return null; }, (unused, error) -> {
                ok.setEnabled(true);
                if (error != null) {
                    (isNewPasswordError(error) ? views.tilForgotPassword : views.tilForgotCode)
                            .setError(Background.messageOf(error));
                    if (codeUsedUp(error)) {
                        needCode[0] = true;
                        views.etForgotCode.setText("");
                        ok.setText(R.string.forgot_send);
                    }
                    return;
                }
                dialog.dismiss();
                if (fragment.getView() != null) {
                    Toast.makeText(ctx, me != null ? R.string.forgot_done_signed_in : R.string.forgot_done,
                            Toast.LENGTH_LONG).show();
                }
            });
        });
    }

    /** The new password was refused (same as the old one, too weak): show it on the password field. */
    public static boolean isNewPasswordError(Exception error) {
        return error instanceof Failure && ("same_password".equals(((Failure) error).code)
                || "weak_password".equals(((Failure) error).code));
    }

    /** The code was checked before the save failed, or it is wrong or expired: either way send a new one. */
    private static boolean codeUsedUp(Exception error) {
        return isNewPasswordError(error)
                || error instanceof Failure && "otp_expired".equals(((Failure) error).code);
    }

    private static String text(android.widget.EditText field) {
        return field.getText() == null ? "" : field.getText().toString().trim();
    }
}
