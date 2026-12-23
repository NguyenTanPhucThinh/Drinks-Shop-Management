package com.uitdrinkapp.app.data.repository;

import android.content.Context;
import android.content.SharedPreferences;
import com.uitdrinkapp.app.data.local.AppImageStorage;
import com.uitdrinkapp.app.data.model.User;
import com.uitdrinkapp.app.data.remote.SupabaseClient;
import com.uitdrinkapp.app.data.remote.SupabaseClient.Failure;
import java.io.UnsupportedEncodingException;
import java.net.URLEncoder;
import java.util.UUID;
import java.util.function.Consumer;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Sign-in through Supabase Auth. One login per email with one password shared by both roles;
 * each role is its own profile row ("User"), opened by the tab the user picked.
 * login, register and updateProfile go over the network: call them through utils.Background.
 * The signed-in profile is kept on the device, so getCurrentUser() never waits for the network.
 */
public final class SupabaseAuthRepository implements AuthRepository {
    private static final String PREFS = "supabase_profile";
    private static final String KEY_PROFILE = "profile";

    private final SupabaseClient client;
    private final SharedPreferences prefs;
    private final Context context;
    private final Runnable onLogout;
    private final Consumer<User> onSignIn;

    /**
     * @param onSignIn runs on the caller's thread with the profile once the session exists, before the account
     *                 counts as signed in; it loads what the account needs (the catalog). If it throws, sign-in fails.
     * @param onLogout drops device state that must not reach the next account
     */
    public SupabaseAuthRepository(Context context, SupabaseClient client, Consumer<User> onSignIn, Runnable onLogout) {
        this.client = client;
        this.onSignIn = onSignIn;
        this.onLogout = onLogout;
        this.context = context.getApplicationContext();
        prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    /** Null when the email or password is wrong; throws when this email has no profile for the role. */
    @Override public User login(String email, String password, User.Role role) {
        if (email == null || password == null || role == null) return null;
        try {
            client.signIn(email.trim(), password);
        } catch (Failure failure) {
            if ("invalid_credentials".equals(failure.code)) return null;
            throw failure;
        }
        User user = profile(role);
        if (user == null) {
            client.clearSession();
            throw new Failure(0, "no_profile", "Email này chưa có tài khoản " + roleName(role)
                    + ". Hãy đăng ký vai trò " + roleName(role) + " bằng chính mật khẩu đang dùng.");
        }
        finishSignIn(user);
        return user;
    }

    /**
     * False when this email already has a profile for the role. A new email gets a login and a profile;
     * an email that has the other role only gets the new profile, after its current password is checked.
     */
    @Override public boolean register(String fullName, String email, String phone, String password, User.Role role) {
        if (email == null || password == null || role == null) return false;
        email = email.trim();
        if (!client.signUp(email, password)) {
            try {
                client.signIn(email, password);
            } catch (Failure failure) {
                if (!"invalid_credentials".equals(failure.code)) throw failure;
                throw new Failure(400, "wrong_password", "Email này đã có tài khoản. Nhập đúng mật khẩu đang dùng"
                        + " để thêm vai trò " + roleName(role) + " (hai vai trò dùng chung mật khẩu).");
            }
            if (profile(role) != null) {
                client.clearSession();
                return false;
            }
        }
        Object row = client.function("create-my-profile", SupabaseClient.object(
                "role", role.name(), "fullName", fullName == null ? email : fullName.trim(),
                "phone", phone == null ? "" : phone.trim()));
        finishSignIn(toUser((JSONObject) row));
        return true;
    }

    /**
     * Google sign-in: opens the profile of the picked tab, creating it the first time (a seller also gets a shop).
     * @param nonce the raw nonce whose SHA-256 was handed to Google
     */
    public User loginWithGoogle(String idToken, String nonce, String fullName, User.Role role) {
        String email = client.signInWithIdToken("google", idToken, nonce);
        User user;
        try {
            user = profile(role);
            if (user == null) {
                user = toUser((JSONObject) client.function("create-my-profile", SupabaseClient.object(
                        "role", role.name(), "fullName", fullName == null || fullName.trim().isEmpty()
                                ? email : fullName.trim(), "phone", "")));
            }
        } catch (RuntimeException e) {
            client.clearSession();
            throw e;
        }
        finishSignIn(user);
        return user;
    }

    /** Checks the current password by signing in again (same account, fresh session), then sets the new one. */
    public void changePassword(String currentPassword, String newPassword) {
        User user = getCurrentUser();
        if (user == null) throw new Failure(401, "session_missing", "Phiên đăng nhập đã hết. Vui lòng đăng nhập lại.");
        try {
            client.signIn(user.email, currentPassword);
        } catch (Failure failure) {
            if (!"invalid_credentials".equals(failure.code)) throw failure;
            throw new Failure(400, "wrong_password", "Mật khẩu hiện tại không đúng. Tài khoản chỉ đăng nhập bằng"
                    + " Google thì chưa có mật khẩu: bấm \"Quên mật khẩu?\" để đặt.");
        }
        client.updatePassword(newPassword);
    }

    /** Forgot password, step 1: emails a 6-digit code. */
    public void sendPasswordResetCode(String email) { client.sendRecoveryCode(email.trim()); }

    /** Forgot password, step 2: one password for both roles, so either profile signs in with it afterwards. */
    public void resetPassword(String email, String code, String newPassword) {
        client.resetPassword(email.trim(), code.trim(), newPassword);
    }

    private void finishSignIn(User user) {
        try {
            onSignIn.accept(user);
        } catch (RuntimeException e) {
            client.clearSession();
            throw e;
        }
        remember(user);
    }

    @Override public boolean isLoggedIn() { return getCurrentUser() != null; }

    @Override public User getCurrentUser() {
        String saved = prefs.getString(KEY_PROFILE, "");
        if (saved.isEmpty() || !client.hasSession()) return null;
        try {
            return toUser(new JSONObject(saved));
        } catch (JSONException e) {
            return null;
        }
    }

    /** Only the signed-in profile: RLS does not let one account read another's. */
    @Override public User findById(String id) {
        User user = getCurrentUser();
        return user != null && user.id.equals(id) ? user : null;
    }

    @Override public User updateProfile(String fullName, String phone) {
        User user = getCurrentUser();
        if (user == null) return null;
        String trimmedPhone = phone == null ? "" : phone.trim();
        JSONArray rows = (JSONArray) client.rest("PATCH", "/rest/v1/User?id=eq." + encode(user.id),
                SupabaseClient.object("fullName", fullName.trim(),
                        "phone", trimmedPhone.isEmpty() ? null : trimmedPhone));
        if (rows == null || rows.length() == 0) return null;
        User updated = toUser(rows.optJSONObject(0));
        remember(updated);
        return updated;
    }

    private static final String AVATARS = "avatars";

    /** Uploads to the profile's folder in the public "avatars" bucket; the old picture is removed after. */
    @Override public User updateAvatar(String image) {
        User user = getCurrentUser();
        if (user == null) return null;
        String url = client.uploadJpeg(AVATARS, user.id + "/" + UUID.randomUUID() + ".jpg",
                SupabaseCatalog.jpeg(context, image));
        JSONArray rows;
        try {
            rows = (JSONArray) client.rest("PATCH", "/rest/v1/User?id=eq." + encode(user.id),
                    SupabaseClient.object("avatarUrl", url));
        } catch (RuntimeException e) {
            dropAvatar(url);
            throw e;
        }
        if (rows == null || rows.length() == 0) { dropAvatar(url); return null; }
        dropAvatar(user.avatarUrl);
        AppImageStorage.deleteInternalFileIfManaged(context, image); // copy now uploaded
        User updated = toUser(rows.optJSONObject(0));
        remember(updated);
        return updated;
    }

    /** Best effort, like SupabaseCatalog.dropUpload: a failed delete leaves the file in the bucket. */
    private void dropAvatar(String url) {
        String prefix = client.publicUrl(AVATARS, "");
        if (url == null || !url.startsWith(prefix)) return;
        try { client.deleteObject(AVATARS, url.substring(prefix.length())); } catch (Failure ignored) { }
    }

    @Override public void logout() {
        // shortcut: the refresh token is not revoked on the server (it expires on its own); call /auth/v1/logout if that matters.
        client.clearSession();
        prefs.edit().clear().apply();
        onLogout.run();
    }

    /** The caller's profile for this role; RLS returns only the caller's own rows. */
    private User profile(User.Role role) {
        JSONArray rows = (JSONArray) client.rest("GET", "/rest/v1/User?select=*&role=eq." + role.name(), null);
        return rows == null || rows.length() == 0 ? null : toUser(rows.optJSONObject(0));
    }

    private void remember(User user) {
        prefs.edit().putString(KEY_PROFILE, SupabaseClient.object("id", user.id, "fullName", user.fullName,
                "email", user.email, "phone", user.phone, "role", user.role.name(),
                "avatarUrl", user.avatarUrl).toString()).apply();
    }

    private static User toUser(JSONObject row) {
        User.Role role = "SELLER".equals(row.optString("role")) ? User.Role.SELLER : User.Role.BUYER;
        // optString turns a JSON null into "null", so read phone by hand.
        String phone = row.isNull("phone") ? "" : row.optString("phone");
        String avatar = row.isNull("avatarUrl") ? "" : row.optString("avatarUrl");
        return new User(row.optString("id"), row.optString("fullName"), row.optString("email"), phone, role, avatar);
    }

    private static String roleName(User.Role role) {
        return role == User.Role.SELLER ? "Người bán" : "Người mua";
    }

    private static String encode(String value) {
        try {
            return URLEncoder.encode(value, "UTF-8");
        } catch (UnsupportedEncodingException e) {
            throw new IllegalStateException(e);
        }
    }
}
