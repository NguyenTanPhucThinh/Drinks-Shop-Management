package com.uitdrinkapp.app.data.repository;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;

import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;

import com.uitdrinkapp.app.data.model.DiningTable;
import com.uitdrinkapp.app.data.model.ShopSession;
import com.uitdrinkapp.app.data.model.User;
import com.uitdrinkapp.app.data.remote.SupabaseClient;
import com.uitdrinkapp.app.domain.JoinShopService;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * Tables and table sessions on Supabase. A seller's tables are kept in memory; a buyer's sitting is kept
 * on the device. resync() reloads them and runs whenever Realtime reports a change (see SupabaseRealtime).
 *
 * The database has no table status: a table is occupied while a TableSession on it is open (leftAt null),
 * paused when it is not active. Customers sit down through the Edge Function join-table and the seller
 * clears a table through clear-table, which closes its open sessions.
 */
final class SupabaseTables implements TableRepository {
    private static final String KEY_SESSION = "session_id";
    private static final String KEY_SHOP = "shop_id";
    private static final String KEY_TABLE = "table_number";
    private static final String KEY_ENDED = "ended";

    private final SupabaseClient client;
    private final ShopRepository shops;
    private final Supplier<User> currentUser;
    private final SharedPreferences prefs;
    private final MutableLiveData<Boolean> changes = new MutableLiveData<>(true);
    /** The signed-in seller's tables, in number order. */
    private volatile List<DiningTable> tables = Collections.emptyList();

    final ShopSessionRepository sessions = new Sessions();

    SupabaseTables(Context context, SupabaseClient client, ShopRepository shops, Supplier<User> currentUser) {
        this.client = client;
        this.shops = shops;
        this.currentUser = currentUser;
        prefs = context.getApplicationContext().getSharedPreferences("supabase_table_session", Context.MODE_PRIVATE);
    }

    /** Reloads what the account sees: a seller's tables, or whether a buyer's sitting is over. Blocks. */
    void resync() {
        User user = currentUser.get();
        if (user == null) return;
        try {
            if (user.role == User.Role.SELLER) loadTables(); else checkSession();
        } finally {
            if (!loaded) { loaded = true; changes.postValue(true); }
        }
    }

    /** False until the first load from the server ends (even if it failed); screens show a skeleton meanwhile. */
    @Override public boolean isLoaded() { return loaded; }
    private volatile boolean loaded;


    /** Signed out: nothing of this account stays in memory. */
    void clear() {
        tables = Collections.emptyList();
        loaded = false;
        sessions.clearSession();
        changes.postValue(true);
    }

    private void loadTables() {
        JSONArray rows = (JSONArray) client.rest("GET",
                "/rest/v1/DiningTable?select=*,TableSession(id)&TableSession.leftAt=is.null", null);
        List<DiningTable> result = new ArrayList<>();
        for (int i = 0; i < rows.length(); i++) {
            JSONObject row = rows.optJSONObject(i);
            JSONArray open = row.optJSONArray("TableSession");
            DiningTable.Status status = open != null && open.length() > 0 ? DiningTable.Status.OCCUPIED
                    : row.optBoolean("active", true) ? DiningTable.Status.AVAILABLE : DiningTable.Status.PAUSED;
            result.add(new DiningTable(row.optString("id"), row.optString("shopId"),
                    row.optString("tableNumber"), row.optString("area"), status));
        }
        result.sort(LocalTableRepository.BY_NUMBER);
        tables = Collections.unmodifiableList(result);
        changes.postValue(true);
    }

    @Override public List<DiningTable> getTables(String shopId) {
        List<DiningTable> result = new ArrayList<>();
        for (DiningTable table : tables) if (table.shopId.equals(shopId)) result.add(table);
        return result;
    }

    @Override public DiningTable findById(String id) {
        for (DiningTable table : tables) if (table.id.equals(id)) return table;
        return null;
    }

    @Override public DiningTable findByNumber(String shopId, String number) {
        for (DiningTable table : tables) if (table.shopId.equals(shopId) && table.hasNumber(number)) return table;
        return null;
    }

    /** Blocks. Saving an occupied table as available clears it: its customers have to scan again. */
    @Override public DiningTable save(DiningTable table) {
        if (table.number.isEmpty()) throw new IllegalArgumentException("Vui lòng nhập số bàn");
        DiningTable old = findById(table.id);
        if (old != null && old.status == DiningTable.Status.OCCUPIED) {
            if (table.status != DiningTable.Status.AVAILABLE)
                throw new IllegalStateException("Bàn đang phục vụ, hãy dọn bàn trước");
            // The seller has already been asked about orders still being made.
            client.function("clear-table", SupabaseClient.object("tableId", table.id, "confirmed", true));
            loadTables();
            return findById(table.id);
        }
        if (table.status == DiningTable.Status.OCCUPIED)
            throw new IllegalStateException("Khách chỉ vào bàn bằng cách quét QR");
        String id = table.id.isEmpty() ? "table_" + UUID.randomUUID() : table.id;
        try {
            client.rest("POST", "/rest/v1/DiningTable", SupabaseClient.object("id", id, "shopId", table.shopId,
                    "tableNumber", table.number, "area", table.area,
                    "active", table.status != DiningTable.Status.PAUSED));
        } catch (SupabaseClient.Failure failure) {
            if ("23505".equals(failure.code)) throw new IllegalArgumentException("Số bàn này đã có trong quán");
            // A customer sat down since the seller opened the form; the database trigger refused it.
            if ("DT001".equals(failure.code)) throw new IllegalStateException("Bàn đang phục vụ, hãy dọn bàn trước");
            throw failure;
        }
        loadTables();
        return findById(id);
    }

    @Override public LiveData<Boolean> changes() { return changes; }

    /** Blocks. Seats the buyer through join-table; the previous sitting of this account ends there. */
    JoinShopService.Result join(String shopCode, String tableNumber) {
        JSONObject sitting;
        try {
            sitting = (JSONObject) client.function("join-table",
                    SupabaseClient.object("shopCode", shopCode, "tableNumber", tableNumber));
        } catch (SupabaseClient.Failure failure) {
            for (JoinShopService.Result result : JoinShopService.Result.values())
                if (result.name().equals(failure.code)) return result;
            throw failure;
        }
        synchronized (this) {
            prefs.edit().putString(KEY_SESSION, sitting.optString("id"))
                    .putString(KEY_SHOP, sitting.optString("shopId"))
                    .putString(KEY_TABLE, sitting.optString("tableNumber"))
                    .remove(KEY_ENDED).apply();
        }
        return JoinShopService.Result.JOINED;
    }

    /** A sitting closed on the server (seller cleared the table, or 2 idle hours) is marked ended; MainActivity then leaves. */
    private void checkSession() {
        String id = prefs.getString(KEY_SESSION, null);
        if (id == null || prefs.getBoolean(KEY_ENDED, false)) return;
        JSONArray rows = (JSONArray) client.rest("GET",
                "/rest/v1/TableSession?select=leftAt&id=eq." + Uri.encode(id), null);
        if (rows.length() > 0 && rows.optJSONObject(0).isNull("leftAt")) return;
        synchronized (this) {
            // join() may have seated the buyer elsewhere while this was loading.
            if (!id.equals(prefs.getString(KEY_SESSION, null))) return;
            prefs.edit().putBoolean(KEY_ENDED, true).apply();
        }
        changes.postValue(true);
    }

    private final class Sessions implements ShopSessionRepository {
        @Override public ShopSession getSession() {
            String shopId = prefs.getString(KEY_SHOP, null);
            if (shopId == null || prefs.getBoolean(KEY_ENDED, false) || shops.findById(shopId) == null) return null;
            return new ShopSession(shopId, prefs.getString(KEY_TABLE, ""));
        }

        /** Only join-table seats a customer on the server. */
        @Override public void saveSession(ShopSession session) {
            throw new UnsupportedOperationException("Khách vào bàn qua join-table");
        }

        @Override public void clearSession() { prefs.edit().clear().apply(); }

        @Override public boolean endIfTableCleared() {
            if (!prefs.getBoolean(KEY_ENDED, false)) return false;
            clearSession();
            return true;
        }
    }
}
