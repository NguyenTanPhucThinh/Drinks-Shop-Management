package com.uitdrinkapp.app.data.repository;

import android.content.Context;
import com.uitdrinkapp.app.data.local.AppImageStorage;
import android.content.SharedPreferences;
import com.uitdrinkapp.app.data.mock.ShopMockData;
import com.uitdrinkapp.app.data.model.User;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import java.util.UUID;

public final class LocalAuthRepository implements AuthRepository {
    private static final String PREFS = "vy_auth_store_v3";
    private static final String KEY_USERS = "users";
    private static final String KEY_CURRENT = "current_id";
    /** Used while an email had only one account. */
    private static final String KEY_OLD_CURRENT = "current_email";
    private static final String SECOND_SELLER_EMAIL = "seller2@uit.edu.vn";
    private final SharedPreferences prefs;
    private final Runnable onLogout;
    private final Context context;

    /** @param onLogout drops device state that must not reach the next account */
    public LocalAuthRepository(Context context, Runnable onLogout) {
        this(context, PREFS, onLogout);
    }

    LocalAuthRepository(Context context, String prefsName, Runnable onLogout) {
        this.onLogout = onLogout;
        this.context = context.getApplicationContext();
        prefs = context.getSharedPreferences(prefsName, Context.MODE_PRIVATE);
        if (!prefs.contains(KEY_USERS)) {
            JSONArray seed = new JSONArray();
            seed.put(toJson("buyer-demo", "Khách Demo", "demo@uit.edu.vn", "0900000000", "123456", User.Role.BUYER));
            seed.put(toJson(ShopMockData.SHOP.getOwnerId(), "Chủ quán Demo", "seller@uit.edu.vn", "0911111111", "123456", User.Role.SELLER));
            prefs.edit().putString(KEY_USERS, seed.toString()).apply();
        }
        // Added apart from the seed so that devices seeded earlier get the second shop's owner too.
        JSONArray all = users();
        if (all.length() > 0 && find(all, SECOND_SELLER_EMAIL, User.Role.SELLER) == null) {
            all.put(toJson(ShopMockData.SECOND_SHOP.getOwnerId(), "Chủ quán Demo 2", SECOND_SELLER_EMAIL,
                    "0922222222", "123456", User.Role.SELLER));
            prefs.edit().putString(KEY_USERS, all.toString()).apply();
        }
        String oldCurrent = prefs.getString(KEY_OLD_CURRENT, null);
        if (oldCurrent != null) {
            JSONObject value = find(all, oldCurrent, User.Role.BUYER);
            if (value == null) value = find(all, oldCurrent, User.Role.SELLER);
            prefs.edit().remove(KEY_OLD_CURRENT)
                    .putString(KEY_CURRENT, value == null ? "" : value.optString("id")).apply();
        }
    }

    private static JSONObject find(JSONArray all, String email, User.Role role) {
        for (int i = 0; i < all.length(); i++) {
            JSONObject value = all.optJSONObject(i);
            if (value != null && value.optString("email").equalsIgnoreCase(email.trim())
                    && roleOf(value.optString("role")) == role) return value;
        }
        return null;
    }

    private static JSONObject findId(JSONArray all, String id) {
        for (int i = 0; i < all.length(); i++) {
            JSONObject value = all.optJSONObject(i);
            if (value != null && value.optString("id").equals(id)) return value;
        }
        return null;
    }

    private JSONArray users() {
        try { return new JSONArray(prefs.getString(KEY_USERS, "[]")); }
        catch (JSONException e) { return new JSONArray(); }
    }

    private static JSONObject toJson(String id, String fullName, String email, String phone,
                                     String password, User.Role role) {
        JSONObject value = new JSONObject();
        try {
            value.put("id", id);
            value.put("fullName", fullName);
            value.put("email", email);
            value.put("phone", phone);
            value.put("password", password);
            value.put("role", role.name());
        } catch (JSONException ignored) { }
        return value;
    }

    private static User toUser(JSONObject value) {
        return new User(value.optString("id"), value.optString("fullName"),
                value.optString("email"), value.optString("phone"), roleOf(value.optString("role")),
                value.optString("avatarUrl", ""));
    }

    private static User.Role roleOf(String name) {
        try { return User.Role.valueOf(name); }
        catch (IllegalArgumentException ignored) { return User.Role.BUYER; }
    }

    @Override public User login(String email, String password, User.Role role) {
        if (email == null || password == null) return null;
        JSONObject value = find(users(), email, role);
        if (value == null || !value.optString("password").equals(password)) return null;
        prefs.edit().putString(KEY_CURRENT, value.optString("id")).apply();
        return toUser(value);
    }

    @Override public boolean register(String fullName, String email, String phone, String password, User.Role role) {
        if (email == null || password == null || role == null) return false;
        if (fullName == null) fullName = email;
        if (phone == null) phone = "";
        JSONArray all = users();
        if (find(all, email, role) != null) return false;
        String id = (role == User.Role.SELLER ? "seller-" : "buyer-") + UUID.randomUUID();
        all.put(toJson(id, fullName.trim(), email.trim(), phone.trim(), password, role));
        prefs.edit().putString(KEY_USERS, all.toString()).putString(KEY_CURRENT, id).apply();
        return true;
    }

    @Override public boolean isLoggedIn() { return getCurrentUser() != null; }

    @Override public User getCurrentUser() { return findById(prefs.getString(KEY_CURRENT, "")); }

    @Override public User findById(String id) {
        JSONObject value = id.isEmpty() ? null : findId(users(), id);
        return value == null ? null : toUser(value);
    }

    @Override public User updateProfile(String fullName, String phone) {
        JSONArray all = users();
        JSONObject value = findId(all, prefs.getString(KEY_CURRENT, ""));
        if (value == null) return null;
        try {
            value.put("fullName", fullName.trim());
            value.put("phone", phone.trim());
        } catch (JSONException ignored) { }
        prefs.edit().putString(KEY_USERS, all.toString()).apply();
        return toUser(value);
    }

    @Override public User updateAvatar(String image) {
        JSONArray all = users();
        JSONObject value = findId(all, prefs.getString(KEY_CURRENT, ""));
        if (value == null) return null;
        String old = value.optString("avatarUrl", "");
        try { value.put("avatarUrl", image); } catch (JSONException ignored) { }
        prefs.edit().putString(KEY_USERS, all.toString()).apply();
        if (!old.equals(image)) AppImageStorage.deleteInternalFileIfManaged(context, old);
        return toUser(value);
    }

    @Override public void logout() {
        prefs.edit().remove(KEY_CURRENT).apply();
        onLogout.run();
    }
}
