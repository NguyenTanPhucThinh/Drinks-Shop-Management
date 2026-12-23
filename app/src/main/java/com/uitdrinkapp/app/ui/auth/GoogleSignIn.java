package com.uitdrinkapp.app.ui.auth;

import android.os.CancellationSignal;
import android.view.View;
import android.widget.Toast;

import androidx.core.content.ContextCompat;
import androidx.credentials.Credential;
import androidx.credentials.CredentialManager;
import androidx.credentials.CredentialManagerCallback;
import androidx.credentials.CustomCredential;
import androidx.credentials.GetCredentialRequest;
import androidx.credentials.GetCredentialResponse;
import androidx.credentials.exceptions.GetCredentialCancellationException;
import androidx.credentials.exceptions.GetCredentialException;
import androidx.credentials.exceptions.NoCredentialException;
import androidx.fragment.app.Fragment;

import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption;
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential;
import com.uitdrinkapp.app.BuildConfig;
import com.uitdrinkapp.app.R;
import com.uitdrinkapp.app.data.model.User;
import com.uitdrinkapp.app.data.repository.AuthRepository;
import com.uitdrinkapp.app.data.repository.RepositoryProvider;
import com.uitdrinkapp.app.data.repository.SupabaseAuthRepository;
import com.uitdrinkapp.app.utils.Background;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.UUID;
import java.util.function.Consumer;

/** The Google button on the login and register screens: account picker, then Supabase sign-in for the role. */
final class GoogleSignIn {
    private GoogleSignIn() { }

    /** Runs onSignedIn on the main thread with the profile; errors are shown as a toast. */
    static void start(Fragment fragment, View button, User.Role role, Consumer<User> onSignedIn) {
        AuthRepository auth = RepositoryProvider.get(fragment.requireContext()).auth();
        if (!(auth instanceof SupabaseAuthRepository) || BuildConfig.GOOGLE_WEB_CLIENT_ID.isEmpty()) {
            toast(fragment, fragment.getString(R.string.google_unavailable));
            return;
        }
        // Google puts the hashed nonce in the token; Supabase gets the raw one and checks they match.
        String nonce = UUID.randomUUID().toString();
        GetCredentialRequest request = new GetCredentialRequest.Builder()
                .addCredentialOption(new GetSignInWithGoogleOption.Builder(BuildConfig.GOOGLE_WEB_CLIENT_ID)
                        .setNonce(sha256(nonce)).build())
                .build();
        setBusy(button, true);
        CredentialManager.create(fragment.requireContext()).getCredentialAsync(fragment.requireActivity(), request,
                new CancellationSignal(), ContextCompat.getMainExecutor(fragment.requireContext()),
                new CredentialManagerCallback<GetCredentialResponse, GetCredentialException>() {
                    @Override public void onResult(GetCredentialResponse response) {
                        GoogleIdTokenCredential google = googleCredential(response.getCredential());
                        if (google == null) {
                            setBusy(button, false);
                            toast(fragment, fragment.getString(R.string.google_failed, "?"));
                            return;
                        }
                        Background.run(() -> ((SupabaseAuthRepository) auth).loginWithGoogle(
                                google.getIdToken(), nonce, google.getDisplayName(), role), (user, error) -> {
                            setBusy(button, false);
                            if (error != null) toast(fragment, Background.messageOf(error));
                            else if (fragment.getView() != null) onSignedIn.accept(user);
                        });
                    }

                    @Override public void onError(GetCredentialException e) {
                        setBusy(button, false);
                        if (e instanceof GetCredentialCancellationException) return;
                        toast(fragment, e instanceof NoCredentialException
                                ? fragment.getString(R.string.google_no_account)
                                : fragment.getString(R.string.google_failed, String.valueOf(e.getMessage())));
                    }
                });
    }

    private static GoogleIdTokenCredential googleCredential(Credential credential) {
        if (!(credential instanceof CustomCredential)
                || !GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL.equals(credential.getType())) return null;
        try {
            return GoogleIdTokenCredential.createFrom(credential.getData());
        } catch (Exception e) { // GoogleIdTokenParsingException
            return null;
        }
    }

    private static void setBusy(View button, boolean busy) {
        button.setEnabled(!busy);
        button.setAlpha(busy ? 0.5f : 1f);
    }

    private static void toast(Fragment fragment, String message) {
        if (fragment.getView() == null) return; // the screen was left meanwhile
        Toast.makeText(fragment.requireContext(), message, Toast.LENGTH_LONG).show();
    }

    private static String sha256(String text) {
        try {
            StringBuilder hex = new StringBuilder();
            for (byte b : MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8))) {
                hex.append(String.format("%02x", b));
            }
            return hex.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
