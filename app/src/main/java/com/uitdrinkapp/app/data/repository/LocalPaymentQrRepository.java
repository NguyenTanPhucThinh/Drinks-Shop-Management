package com.uitdrinkapp.app.data.repository;

import android.content.Context;
import android.content.SharedPreferences;
import com.uitdrinkapp.app.data.local.AppImageStorage;
import com.uitdrinkapp.app.data.model.PaymentQrProvider;
import com.uitdrinkapp.app.data.model.ShopPaymentQR;
import com.uitdrinkapp.app.domain.BannerPolicy;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** SharedPreferences-backed ShopPaymentQR repository keyed by (shopId, provider). */
public final class LocalPaymentQrRepository implements PaymentQrRepository {
    private static final String PREFS = "khang_payment_qr_store_v1";
    private static final String KEY_PAYMENT_QRS = "payment_qrs";

    private final Context appContext;
    private final SharedPreferences preferences;

    public LocalPaymentQrRepository(Context context) {
        this.appContext = context.getApplicationContext();
        this.preferences = appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    @Override
    public synchronized ShopPaymentQR getPaymentQr(String shopId, PaymentQrProvider provider) {
        if (provider == null) {
            return null;
        }
        String compositeKey = ShopPaymentQR.storageKey(shopId, provider);
        for (ShopPaymentQR item : readAllInternal()) {
            if (compositeKey.equals(ShopPaymentQR.storageKey(item.getShopId(), item.getProvider()))) {
                return item;
            }
        }
        return null;
    }

    @Override
    public synchronized List<ShopPaymentQR> getAllForShop(String shopId) {
        String normalizedShopId = BannerPolicy.normalizeShopId(shopId);
        List<ShopPaymentQR> result = new ArrayList<>();
        for (ShopPaymentQR item : readAllInternal()) {
            if (normalizedShopId.equals(item.getShopId())) {
                result.add(item);
            }
        }
        return Collections.unmodifiableList(result);
    }

    @Override
    public synchronized ShopPaymentQR savePaymentQr(ShopPaymentQR qr) {
        if (qr == null || qr.getImageUrl().isEmpty()) {
            throw new IllegalArgumentException("ShopPaymentQR and imageUrl are required");
        }
        long timestamp = qr.getUpdatedAt() > 0L ? qr.getUpdatedAt() : System.currentTimeMillis();
        ShopPaymentQR normalized = new ShopPaymentQR(
                BannerPolicy.normalizeShopId(qr.getShopId()),
                qr.getProvider(),
                qr.getImageUrl(),
                timestamp);
        String targetKey = ShopPaymentQR.storageKey(normalized.getShopId(), normalized.getProvider());
        List<ShopPaymentQR> all = new ArrayList<>(readAllInternal());

        String oldImageToCleanup = null;
        boolean replaced = false;
        for (int i = 0; i < all.size(); i++) {
            ShopPaymentQR existing = all.get(i);
            if (targetKey.equals(ShopPaymentQR.storageKey(existing.getShopId(), existing.getProvider()))) {
                if (!existing.getImageUrl().equals(normalized.getImageUrl())) {
                    oldImageToCleanup = existing.getImageUrl();
                }
                all.set(i, normalized);
                replaced = true;
                break;
            }
        }
        if (!replaced) {
            all.add(normalized);
        }
        persistAll(all);
        if (oldImageToCleanup != null) {
            AppImageStorage.deleteInternalFileIfManaged(appContext, oldImageToCleanup);
        }
        return normalized;
    }

    @Override
    public synchronized boolean deletePaymentQr(String shopId, PaymentQrProvider provider) {
        if (provider == null) {
            return false;
        }
        String targetKey = ShopPaymentQR.storageKey(shopId, provider);
        List<ShopPaymentQR> all = new ArrayList<>(readAllInternal());
        String removedImage = null;
        boolean changed = false;
        for (int i = all.size() - 1; i >= 0; i--) {
            ShopPaymentQR item = all.get(i);
            if (targetKey.equals(ShopPaymentQR.storageKey(item.getShopId(), item.getProvider()))) {
                removedImage = item.getImageUrl();
                all.remove(i);
                changed = true;
            }
        }
        if (changed) {
            persistAll(all);
            if (removedImage != null) {
                AppImageStorage.deleteInternalFileIfManaged(appContext, removedImage);
            }
        }
        return changed;
    }

    private List<ShopPaymentQR> readAllInternal() {
        String raw = preferences.getString(KEY_PAYMENT_QRS, "[]");
        JSONArray array;
        try {
            array = new JSONArray(raw);
        } catch (JSONException ex) {
            throw new IllegalStateException("Invalid stored payment QRs", ex);
        }
        List<ShopPaymentQR> result = new ArrayList<>();
        for (int i = 0; i < array.length(); i++) {
            JSONObject row = array.optJSONObject(i);
            if (row == null) {
                continue;
            }
            PaymentQrProvider provider = PaymentQrProvider.fromStorage(row.optString("provider"));
            String imageUrl = row.optString("imageUrl");
            if (provider == null || imageUrl.trim().isEmpty()) {
                continue;
            }
            result.add(new ShopPaymentQR(
                    row.optString("shopId"),
                    provider,
                    imageUrl,
                    row.optLong("updatedAt", 0L)));
        }
        return result;
    }

    private void persistAll(List<ShopPaymentQR> items) {
        JSONArray array = new JSONArray();
        try {
            for (ShopPaymentQR item : items) {
                JSONObject row = new JSONObject();
                row.put("shopId", item.getShopId());
                row.put("provider", item.getProvider().name());
                row.put("imageUrl", item.getImageUrl());
                row.put("updatedAt", item.getUpdatedAt());
                array.put(row);
            }
        } catch (JSONException ex) {
            throw new IllegalStateException("Cannot serialize payment QRs", ex);
        }
        if (!preferences.edit().putString(KEY_PAYMENT_QRS, array.toString()).commit()) {
            throw new IllegalStateException("Cannot persist payment QRs");
        }
    }
}
