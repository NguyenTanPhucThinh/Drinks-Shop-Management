package com.uitdrinkapp.app.data.repository;

import android.content.Context;
import android.content.SharedPreferences;
import com.uitdrinkapp.app.data.mock.ShopMockData;
import com.uitdrinkapp.app.data.model.SellerVoucher;
import com.uitdrinkapp.app.domain.VoucherPolicy;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** SharedPreferences-backed implementation of SellerVoucherRepository. */
public final class LocalSellerVoucherRepository implements SellerVoucherRepository {
    private static final String PREFS = "seller_voucher_store_v2";
    private static final String KEY_VOUCHERS = "vouchers";
    private static LocalSellerVoucherRepository instance;
    private final SharedPreferences prefs;

    private LocalSellerVoucherRepository(Context context) {
        prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public static synchronized LocalSellerVoucherRepository getInstance(Context context) {
        if (instance == null) instance = new LocalSellerVoucherRepository(context.getApplicationContext());
        return instance;
    }

    private JSONArray load() {
        try { return new JSONArray(prefs.getString(KEY_VOUCHERS, "[]")); }
        catch (JSONException e) { return new JSONArray(); }
    }

    private void saveAll(List<SellerVoucher> items) {
        JSONArray a = new JSONArray();
        for (SellerVoucher v : items) try { a.put(toJson(v)); } catch (JSONException ignored) {}
        prefs.edit().putString(KEY_VOUCHERS, a.toString()).apply();
    }

    private JSONObject toJson(SellerVoucher v) throws JSONException {
        JSONObject o = new JSONObject();
        o.put("id", v.id);
        o.put("shopId", v.shopId);
        o.put("code", v.code);
        o.put("type", v.type);
        o.put("value", v.value);
        o.put("minimumOrder", v.minimumOrder);
        o.put("maximumDiscount", v.maximumDiscount);
        o.put("startDate", v.startDate);
        o.put("expiryDate", v.expiryDate);
        o.put("terms", v.terms);
        o.put("active", v.active);
        o.put("expired", v.expired);
        return o;
    }

    private SellerVoucher fromJson(JSONObject o) {
        return new SellerVoucher(
                o.optString("id", UUID.randomUUID().toString()),
                // Vouchers saved before shopId existed: this was the only shop then.
                o.optString("shopId", ShopMockData.SHOP.getId()),
                o.optString("code"),
                o.optString("type"),
                o.optString("value"),
                o.optString("minimumOrder"),
                o.optString("maximumDiscount"),
                o.optString("startDate"),
                o.optString("expiryDate"),
                o.optString("terms"),
                o.optBoolean("active", true),
                o.optBoolean("expired", false)
        );
    }

    @Override public synchronized List<SellerVoucher> getAll(String shopId) {
        List<SellerVoucher> list = new ArrayList<>();
        for (SellerVoucher v : readAll()) if (v.shopId.equals(shopId)) list.add(v);
        return list;
    }

    /** Every voucher on this device, of any shop. */
    private List<SellerVoucher> readAll() {
        List<SellerVoucher> list = new ArrayList<>();
        JSONArray arr = load();
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o != null) {
                SellerVoucher v = fromJson(o);
                v.expired = VoucherPolicy.isExpired(v.expiryDate);
                list.add(v);
            }
        }
        return list;
    }

    @Override public synchronized List<SellerVoucher> getActive(String shopId) {
        List<SellerVoucher> list = new ArrayList<>();
        for (SellerVoucher v : getAll(shopId)) {
            if (v.active && !v.expired && VoucherPolicy.hasStarted(v.startDate)) list.add(v);
        }
        return list;
    }

    @Override public synchronized SellerVoucher getById(String id) {
        for (SellerVoucher voucher : readAll()) if (voucher.id.equals(id)) return voucher;
        return null;
    }

    @Override public synchronized SellerVoucher save(String shopId, String id, String code, String type, String value,
            String minimumOrder, String maximumDiscount, String startDate, String expiryDate,
            String terms, boolean active) {
        List<SellerVoucher> list = readAll();
        SellerVoucher current = null;
        for (SellerVoucher v : list) {
            if (v.id.equals(id)) { current = v; break; }
        }
        String normalized = VoucherPolicy.normalizeCode(code);
        // Duplicates saved before this check stay editable as long as they keep their code.
        if (current == null || !VoucherPolicy.normalizeCode(current.code).equals(normalized)) {
            String owner = current == null ? shopId : current.shopId;
            for (SellerVoucher v : list)
                if (v != current && v.shopId.equals(owner)
                        && VoucherPolicy.normalizeCode(v.code).equals(normalized))
                    throw new IllegalArgumentException("The shop already has this voucher code");
        }
        code = code.trim();
        boolean expired = VoucherPolicy.isExpired(expiryDate);
        if (current == null) {
            current = new SellerVoucher(UUID.randomUUID().toString(), shopId, code, type, value,
                    minimumOrder, maximumDiscount, startDate, expiryDate, terms, active, expired);
            list.add(0, current);
        } else {
            current.code = code;
            current.type = type;
            current.value = value;
            current.minimumOrder = minimumOrder;
            current.maximumDiscount = maximumDiscount;
            current.startDate = startDate;
            current.expiryDate = expiryDate;
            current.terms = terms;
            current.active = active;
            current.expired = expired;
        }
        saveAll(list);
        return current;
    }

    @Override public synchronized void delete(String id) {
        List<SellerVoucher> list = readAll();
        list.removeIf(voucher -> voucher.id.equals(id));
        saveAll(list);
    }

    @Override public synchronized void setActive(String id, boolean active) {
        List<SellerVoucher> list = readAll();
        for (SellerVoucher v : list) {
            if (v.id.equals(id)) { v.active = active; break; }
        }
        saveAll(list);
    }

    @Override public synchronized long calculateDiscount(String shopId, String code, long subtotal) {
        return VoucherPolicy.calculateDiscount(getActive(shopId), code, subtotal);
    }
}
