package com.uitdrinkapp.app.data.repository;
import android.content.Context;
import android.content.SharedPreferences;
import com.uitdrinkapp.app.data.model.DiningTable;
import com.uitdrinkapp.app.data.model.ShopSession;

public final class PreferencesShopSessionRepository implements ShopSessionRepository {
    private final SharedPreferences preferences;
    private final ShopRepository shops;
    private final TableRepository tables;
    public PreferencesShopSessionRepository(Context context, ShopRepository shops, TableRepository tables) {
        this.preferences = context.getApplicationContext().getSharedPreferences("shop_session", Context.MODE_PRIVATE);
        this.shops = shops;
        this.tables = tables;
    }
    public ShopSession getSession() {
        String id = preferences.getString("shop_id", null);
        if (id == null || shops.findById(id) == null) return null;
        // shortcut: a cleared table that is occupied again looks like the same sitting; fine while one
        // device holds one session, needs TableSession ids once there is a backend.
        DiningTable table = tables.findByNumber(id, preferences.getString("table_number", ""));
        if (table == null || table.status != DiningTable.Status.OCCUPIED) return null;
        return new ShopSession(id, table.number);
    }
    public void saveSession(ShopSession session) {
        preferences.edit().putString("shop_id", session.getShopId())
                .putString("table_number", session.getTableNumber()).apply();
    }
    public void clearSession() { preferences.edit().clear().apply(); }
    public boolean endIfTableCleared() {
        if (!preferences.contains("shop_id") || getSession() != null) return false;
        clearSession();
        return true;
    }
}
