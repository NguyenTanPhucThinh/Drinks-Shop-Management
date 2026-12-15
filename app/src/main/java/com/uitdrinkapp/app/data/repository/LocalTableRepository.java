package com.uitdrinkapp.app.data.repository;

import android.content.Context;
import android.content.SharedPreferences;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import com.uitdrinkapp.app.data.model.DiningTable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Tables kept in SharedPreferences. */
public final class LocalTableRepository implements TableRepository {
    private static final String PREFS = "dining_table_store_v1";
    private static final String KEY_TABLES = "tables";
    private static final Comparator<DiningTable> BY_NUMBER = Comparator
            .<DiningTable>comparingInt(table -> DiningTable.key(table.number).length())
            .thenComparing(table -> DiningTable.key(table.number));

    private final SharedPreferences preferences;
    private final MutableLiveData<Boolean> changes = new MutableLiveData<>(true);

    public LocalTableRepository(Context context) { this(context, PREFS); }

    LocalTableRepository(Context context, String prefsName) {
        preferences = context.getApplicationContext().getSharedPreferences(prefsName, Context.MODE_PRIVATE);
    }

    @Override public synchronized List<DiningTable> getTables(String shopId) {
        List<DiningTable> result = new ArrayList<>();
        for (DiningTable table : readAll()) if (table.shopId.equals(shopId)) result.add(table);
        result.sort(BY_NUMBER);
        return result;
    }

    @Override public synchronized DiningTable findById(String id) {
        for (DiningTable table : readAll()) if (table.id.equals(id)) return table;
        return null;
    }

    @Override public synchronized DiningTable findByNumber(String shopId, String number) {
        for (DiningTable table : readAll())
            if (table.shopId.equals(shopId) && table.hasNumber(number)) return table;
        return null;
    }

    @Override public synchronized DiningTable save(DiningTable table) {
        if (table.number.isEmpty()) throw new IllegalArgumentException("Table number is required");
        DiningTable sameNumber = findByNumber(table.shopId, table.number);
        if (sameNumber != null && !sameNumber.id.equals(table.id))
            throw new IllegalArgumentException("Table number is already used");
        DiningTable saved = table.id.isEmpty() ? new DiningTable("table_" + UUID.randomUUID(),
                table.shopId, table.number, table.area, table.status) : table;
        List<DiningTable> all = readAll();
        all.removeIf(existing -> existing.id.equals(saved.id));
        all.add(saved);
        writeAll(all);
        changes.postValue(true);
        return saved;
    }

    @Override public LiveData<Boolean> changes() { return changes; }

    private List<DiningTable> readAll() {
        List<DiningTable> result = new ArrayList<>();
        try {
            JSONArray rows = new JSONArray(preferences.getString(KEY_TABLES, "[]"));
            for (int i = 0; i < rows.length(); i++) {
                JSONObject row = rows.getJSONObject(i);
                result.add(new DiningTable(row.getString("id"), row.getString("shopId"),
                        row.getString("number"), row.getString("area"),
                        DiningTable.Status.valueOf(row.getString("status"))));
            }
        } catch (JSONException ex) {
            throw new IllegalStateException("Invalid stored tables", ex);
        }
        return result;
    }

    private void writeAll(List<DiningTable> tables) {
        JSONArray rows = new JSONArray();
        try {
            for (DiningTable table : tables) {
                rows.put(new JSONObject().put("id", table.id).put("shopId", table.shopId)
                        .put("number", table.number).put("area", table.area)
                        .put("status", table.status.name()));
            }
        } catch (JSONException ex) {
            throw new IllegalStateException("Cannot serialize tables", ex);
        }
        if (!preferences.edit().putString(KEY_TABLES, rows.toString()).commit())
            throw new IllegalStateException("Cannot persist tables");
    }
}
