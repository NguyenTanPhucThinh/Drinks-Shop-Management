package com.uitdrinkapp.app.data.repository;

import android.content.Context;
import android.content.SharedPreferences;
import com.uitdrinkapp.app.data.local.AppImageStorage;
import com.uitdrinkapp.app.data.mock.HomeMockData;
import com.uitdrinkapp.app.data.model.Banner;
import com.uitdrinkapp.app.domain.BannerPolicy;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** SharedPreferences-backed BannerRepository preserving seller edits across restarts. */
public final class LocalBannerRepository implements BannerRepository {
    private static final String PREFS = "khang_banner_store_v1";
    private static final String KEY_BANNERS = "banners";

    private final Context appContext;
    private final SharedPreferences preferences;

    public LocalBannerRepository(Context context) {
        this.appContext = context.getApplicationContext();
        this.preferences = appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    @Override
    public synchronized List<Banner> getAllBanners(String shopId) {
        return BannerPolicy.filterForShop(readAllInternal(), shopId, false);
    }

    @Override
    public synchronized List<Banner> getActiveBanners(String shopId) {
        return BannerPolicy.filterForShop(readAllInternal(), shopId, true);
    }

    @Override
    public synchronized Banner getBannerById(String id) {
        if (id == null || id.trim().isEmpty()) {
            return null;
        }
        String targetId = id.trim();
        for (Banner item : readAllInternal()) {
            if (targetId.equals(item.getId())) {
                return item;
            }
        }
        return null;
    }

    @Override
    public synchronized Banner saveBanner(Banner banner) {
        if (banner == null || !BannerPolicy.isTitleValid(banner.getTitle())) {
            throw new IllegalArgumentException("Banner title is required");
        }
        List<Banner> all = new ArrayList<>(readAllInternal());
        String resolvedId = banner.getId().isEmpty()
                ? "banner_" + UUID.randomUUID() : banner.getId();
        Banner normalized = new Banner(
                resolvedId,
                BannerPolicy.normalizeShopId(banner.getShopId()),
                banner.getImageKey(),
                banner.getTitle(),
                banner.getSubtitle(),
                banner.isActive(),
                banner.getSortOrder());

        String oldImageToCleanup = null;
        boolean replaced = false;
        for (int i = 0; i < all.size(); i++) {
            Banner existing = all.get(i);
            if (resolvedId.equals(existing.getId())) {
                if (!existing.getImageKey().equals(normalized.getImageKey())) {
                    oldImageToCleanup = existing.getImageKey();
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
        cleanupUnusedImage(oldImageToCleanup, all);
        return normalized;
    }

    @Override
    public synchronized boolean setActive(String id, boolean active) {
        if (id == null || id.trim().isEmpty()) {
            return false;
        }
        String targetId = id.trim();
        List<Banner> all = new ArrayList<>(readAllInternal());
        boolean changed = false;
        for (int i = 0; i < all.size(); i++) {
            Banner existing = all.get(i);
            if (targetId.equals(existing.getId())) {
                if (existing.isActive() != active) {
                    all.set(i, existing.withActive(active));
                    persistAll(all);
                }
                changed = true;
                break;
            }
        }
        return changed;
    }

    @Override
    public synchronized boolean deleteBanner(String id) {
        if (id == null || id.trim().isEmpty()) {
            return false;
        }
        String targetId = id.trim();
        List<Banner> all = new ArrayList<>(readAllInternal());
        String removedImage = null;
        boolean changed = false;
        for (int i = all.size() - 1; i >= 0; i--) {
            if (targetId.equals(all.get(i).getId())) {
                removedImage = all.get(i).getImageKey();
                all.remove(i);
                changed = true;
            }
        }
        if (changed) {
            persistAll(all);
            cleanupUnusedImage(removedImage, all);
        }
        return changed;
    }

    private List<Banner> readAllInternal() {
        if (!preferences.contains(KEY_BANNERS)) {
            return new ArrayList<>(HomeMockData.BANNERS);
        }
        String raw = preferences.getString(KEY_BANNERS, "[]");
        JSONArray array;
        try {
            array = new JSONArray(raw);
        } catch (JSONException ex) {
            throw new IllegalStateException("Invalid stored banners", ex);
        }
        List<Banner> result = new ArrayList<>();
        for (int i = 0; i < array.length(); i++) {
            JSONObject row = array.optJSONObject(i);
            if (row != null) {
                result.add(fromJson(row));
            }
        }
        return result;
    }

    private void persistAll(List<Banner> banners) {
        JSONArray array = new JSONArray();
        try {
            for (Banner item : banners) {
                array.put(toJson(item));
            }
        } catch (JSONException ex) {
            throw new IllegalStateException("Cannot serialize banners", ex);
        }
        if (!preferences.edit().putString(KEY_BANNERS, array.toString()).commit()) {
            throw new IllegalStateException("Cannot persist banners");
        }
    }

    private void cleanupUnusedImage(String imageKey, List<Banner> remaining) {
        if (imageKey == null || imageKey.isEmpty()) {
            return;
        }
        for (Banner item : remaining) {
            if (imageKey.equals(item.getImageKey())) {
                return;
            }
        }
        AppImageStorage.deleteInternalFileIfManaged(appContext, imageKey);
    }

    private static JSONObject toJson(Banner item) throws JSONException {
        JSONObject row = new JSONObject();
        row.put("id", item.getId());
        row.put("shopId", item.getShopId());
        row.put("imageKey", item.getImageKey());
        row.put("title", item.getTitle());
        row.put("subtitle", item.getSubtitle());
        row.put("active", item.isActive());
        row.put("sortOrder", item.getSortOrder());
        return row;
    }

    private static Banner fromJson(JSONObject row) {
        return new Banner(
                row.optString("id"),
                row.optString("shopId", Banner.DEFAULT_SHOP_ID),
                row.optString("imageKey"),
                row.optString("title"),
                row.optString("subtitle"),
                row.optBoolean("active", true),
                row.optInt("sortOrder", 0));
    }
}
