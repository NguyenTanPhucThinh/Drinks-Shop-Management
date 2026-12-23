package com.uitdrinkapp.app.data.remote;

import android.content.Context;
import android.content.SharedPreferences;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import org.json.JSONException;
import org.json.JSONObject;
import org.json.JSONTokener;

/**
 * Talks to Supabase over HTTPS: Auth (sign in, sign up, refresh), the REST API and Edge Functions.
 * Every call blocks, so run it off the main thread (see utils.Background).
 * The session (access and refresh token) is kept in SharedPreferences.
 */
public final class SupabaseClient {
    /** A failed call. The message can be shown to the user as is. */
    public static final class Failure extends RuntimeException {
        /** HTTP status, or 0 when the server was not reached. */
        public final int status;
        /** Machine-readable reason, e.g. "invalid_credentials", "user_already_exists"; may be empty. */
        public final String code;

        public Failure(int status, String code, String message) {
            super(message);
            this.status = status;
            this.code = code == null ? "" : code;
        }
    }

    private static final String PREFS = "supabase_session";
    private static final String KEY_ACCESS = "access_token";
    private static final String KEY_REFRESH = "refresh_token";
    private static final String KEY_EXPIRES = "expires_at";
    private static final String KEY_USER = "auth_user_id";
    private static final String NETWORK = "Không kết nối được máy chủ. Kiểm tra mạng rồi thử lại.";
    private static final String EXPIRED = "Phiên đăng nhập đã hết hạn, vui lòng đăng nhập lại.";
    private static final String SERVER = "Máy chủ đang lỗi, vui lòng thử lại sau.";

    final String url; // also read by SupabaseRealtime
    final String key;
    private final SharedPreferences prefs;

    public SupabaseClient(Context context, String url, String publishableKey) {
        this.url = url.endsWith("/") ? url.substring(0, url.length() - 1) : url;
        this.key = publishableKey;
        prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public boolean hasSession() { return !prefs.getString(KEY_REFRESH, "").isEmpty(); }

    public void clearSession() { prefs.edit().clear().apply(); }

    /** Throws Failure with code "invalid_credentials" when the email or password is wrong. */
    public void signIn(String email, String password) {
        saveSession(send("POST", "/auth/v1/token?grant_type=password", null,
                object("email", email, "password", password)));
    }

    /**
     * Signs in with an ID token from Google; a new email gets an account, a known one is linked by Supabase.
     * @param nonce the raw nonce whose SHA-256 the token carries
     * @return the account's email
     */
    public String signInWithIdToken(String provider, String idToken, String nonce) {
        JSONObject session = (JSONObject) send("POST", "/auth/v1/token?grant_type=id_token", null,
                object("provider", provider, "id_token", idToken, "nonce", nonce));
        saveSession(session);
        JSONObject user = session.optJSONObject("user");
        return user == null ? "" : user.optString("email");
    }

    /** Sets the signed-in account's password. */
    public void updatePassword(String newPassword) {
        send("PUT", "/auth/v1/user", accessToken(), object("password", newPassword));
    }

    /** Emails a recovery code; Supabase answers the same whether or not the email has an account. */
    public void sendRecoveryCode(String email) {
        send("POST", "/auth/v1/recover", null, object("email", email));
    }

    /**
     * Checks the emailed code, then sets the new password. Signed out, it leaves no session so the user signs in
     * on the chosen tab; signed in (same account, the email is locked), it keeps the fresh session.
     */
    public void resetPassword(String email, String code, String newPassword) {
        boolean signedIn = hasSession();
        saveSession(send("POST", "/auth/v1/verify", null, object("type", "recovery", "email", email, "token", code)));
        try {
            updatePassword(newPassword);
        } finally {
            if (!signedIn) clearSession();
        }
    }

    /** @return false when the email already has an account (the password is then not checked). */
    public boolean signUp(String email, String password) {
        JSONObject result;
        try {
            result = (JSONObject) send("POST", "/auth/v1/signup", null, object("email", email, "password", password));
        } catch (Failure failure) {
            if ("user_already_exists".equals(failure.code) || "email_exists".equals(failure.code)) return false;
            throw failure;
        }
        // No session means the project still asks new users to confirm their email.
        if (!result.has(KEY_ACCESS)) {
            throw new Failure(0, "email_not_confirmed", "Vui lòng xác nhận email rồi đăng nhập.");
        }
        saveSession(result);
        return true;
    }

    /** GET, POST, PATCH or DELETE on the REST API, e.g. path "/rest/v1/User?role=eq.BUYER". */
    public Object rest(String method, String path, Object body) {
        return send(method, path, accessToken(), body);
    }

    /** Calls an Edge Function; its refusals ({"error": "..."}) become a Failure with that message. */
    public Object function(String name, JSONObject body) {
        return send("POST", "/functions/v1/" + name, accessToken(), body);
    }

    /** Uploads a JPEG to Storage, e.g. bucket "catalog", path "shopId/name.jpg"; returns its public address. */
    public String uploadJpeg(String bucket, String path, byte[] jpeg) {
        send("POST", "/storage/v1/object/" + bucket + "/" + path, accessToken(), jpeg);
        return publicUrl(bucket, path);
    }

    public String publicUrl(String bucket, String path) {
        return url + "/storage/v1/object/public/" + bucket + "/" + path;
    }

    /** Deletes one file; the path is the part after the bucket, as in uploadJpeg. */
    public void deleteObject(String bucket, String path) {
        // One file per call: Android's HttpURLConnection refuses a body on DELETE, which the batch call needs.
        send("DELETE", "/storage/v1/object/" + bucket + "/" + path, accessToken(), null);
    }

    /** A token valid for at least another minute; refreshed when needed. */
    synchronized String accessToken() {
        if (!hasSession()) throw new Failure(401, "session_missing", EXPIRED);
        long now = System.currentTimeMillis() / 1000;
        if (prefs.getLong(KEY_EXPIRES, 0) - 60 > now) return prefs.getString(KEY_ACCESS, "");
        try {
            saveSession(send("POST", "/auth/v1/token?grant_type=refresh_token", null,
                    object("refresh_token", prefs.getString(KEY_REFRESH, ""))));
        } catch (Failure failure) {
            if (failure.status == 0 || failure.status >= 500) throw failure;
            clearSession(); // The refresh token was revoked or has expired.
            throw new Failure(401, "session_expired", EXPIRED);
        }
        return prefs.getString(KEY_ACCESS, "");
    }

    private void saveSession(Object response) {
        JSONObject session = (JSONObject) response;
        long now = System.currentTimeMillis() / 1000;
        JSONObject user = session.optJSONObject("user");
        prefs.edit()
                .putString(KEY_ACCESS, session.optString(KEY_ACCESS))
                .putString(KEY_REFRESH, session.optString(KEY_REFRESH))
                .putLong(KEY_EXPIRES, session.optLong(KEY_EXPIRES, now + session.optLong("expires_in", 3600)))
                .putString(KEY_USER, user == null ? "" : user.optString("id"))
                .apply();
    }

    private Object send(String method, String path, String token, Object body) {
        HttpURLConnection connection = null;
        try {
            connection = (HttpURLConnection) new URL(url + path).openConnection();
            connection.setConnectTimeout(15_000);
            connection.setReadTimeout(30_000);
            // Android's HttpURLConnection (OkHttp inside) accepts PATCH, unlike the plain JDK one.
            connection.setRequestMethod(method);
            connection.setRequestProperty("apikey", key);
            if (token != null) connection.setRequestProperty("Authorization", "Bearer " + token);
            connection.setRequestProperty("Accept", "application/json");
            // POST on a table is an upsert, so saving an existing row updates it.
            if (path.startsWith("/rest/")) connection.setRequestProperty("Prefer", "POST".equals(method)
                    ? "return=representation,resolution=merge-duplicates" : "return=representation");
            if (body != null) {
                boolean image = body instanceof byte[]; // only uploadJpeg sends raw bytes
                byte[] bytes = image ? (byte[]) body : body.toString().getBytes(StandardCharsets.UTF_8);
                connection.setDoOutput(true);
                connection.setRequestProperty("Content-Type", image ? "image/jpeg" : "application/json; charset=utf-8");
                connection.setFixedLengthStreamingMode(bytes.length);
                try (OutputStream out = connection.getOutputStream()) { out.write(bytes); }
            }
            int status = connection.getResponseCode();
            String text = read(status >= 400 ? connection.getErrorStream() : connection.getInputStream());
            Object json = text.trim().isEmpty() ? null : new JSONTokener(text).nextValue();
            if (status >= 400) throw failure(status, json, path.startsWith("/functions/"));
            return json;
        } catch (IOException e) {
            throw new Failure(0, "network", NETWORK);
        } catch (JSONException e) {
            throw new Failure(0, "bad_response", SERVER);
        } finally {
            if (connection != null) connection.disconnect();
        }
    }

    /** Auth: {"error_code","msg"}; REST: {"code","message"}; our Edge Functions: {"error"}. */
    private static Failure failure(int status, Object json, boolean ourFunction) {
        JSONObject error = json instanceof JSONObject ? (JSONObject) json : new JSONObject();
        String code = error.optString("error_code", error.optString("code", ""));
        if (ourFunction && error.has("error") && !error.isNull("error")) {
            return new Failure(status, code, error.optString("error"));
        }
        switch (code) {
            case "email_not_confirmed":
                return new Failure(status, code, "Email này chưa được xác nhận. Mở thư xác nhận rồi đăng nhập lại.");
            case "email_address_invalid":
                return new Failure(status, code, "Email không hợp lệ.");
            case "provider_disabled":
                return new Failure(status, code, "Máy chủ chưa bật đăng nhập bằng Google.");
            case "otp_expired":
                return new Failure(status, code, "Mã sai hoặc đã hết hạn. Gửi lại mã rồi thử lại.");
            case "same_password":
                return new Failure(status, code, "Mật khẩu mới phải khác mật khẩu cũ.");
            case "weak_password":
                return new Failure(status, code, "Mật khẩu quá yếu, hãy dùng mật khẩu dài hơn.");
            case "23505": // Postgres unique_violation
                return new Failure(status, code, "Đã có mục trùng tên hoặc trùng mã.");
            case "23503": // Postgres foreign_key_violation
                return new Failure(status, code, "Không xoá được vì đơn hàng hoặc món khác đang dùng mục này.");
            case "42501": // Postgres insufficient_privilege, here a row-level security refusal
                return new Failure(status, code, "Bạn không có quyền sửa dữ liệu này.");
            default:
                break;
        }
        if (status == 403) return new Failure(status, code, "Bạn không có quyền sửa dữ liệu này.");
        if (status == 413) return new Failure(status, code, "Ảnh quá lớn, hãy chọn ảnh khác.");
        if (status == 429) {
            return new Failure(status, code, "Bạn thao tác quá nhiều lần. Vui lòng đợi vài phút rồi thử lại.");
        }
        if (status == 401) return new Failure(status, code, EXPIRED);
        return new Failure(status, code, status >= 500 ? SERVER : "Yêu cầu không hợp lệ (" + status + ").");
    }

    private static String read(InputStream in) throws IOException {
        if (in == null) return "";
        try (InputStream stream = in; ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[8192];
            for (int n; (n = stream.read(buffer)) != -1; ) out.write(buffer, 0, n);
            return out.toString("UTF-8");
        }
    }

    /** {"k1": v1, "k2": v2, ...}; a null value is stored as JSON null. */
    public static JSONObject object(Object... keysAndValues) {
        JSONObject result = new JSONObject();
        try {
            for (int i = 0; i < keysAndValues.length; i += 2) {
                Object value = keysAndValues[i + 1];
                result.put((String) keysAndValues[i], value == null ? JSONObject.NULL : value);
            }
        } catch (JSONException e) {
            throw new IllegalArgumentException(e);
        }
        return result;
    }
}
