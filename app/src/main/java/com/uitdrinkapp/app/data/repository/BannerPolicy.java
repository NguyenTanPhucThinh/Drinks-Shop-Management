package com.uitdrinkapp.app.data.repository;

import com.uitdrinkapp.app.data.model.Banner;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/** Pure Java sorting, filtering, and validation helpers for Banner management. */
public final class BannerPolicy {
    private static final Comparator<Banner> ORDER_COMPARATOR = (left, right) -> {
        int orderCmp = Integer.compare(left.getSortOrder(), right.getSortOrder());
        if (orderCmp != 0) {
            return orderCmp;
        }
        return left.getId().compareTo(right.getId());
    };

    private BannerPolicy() { }

    public static String normalizeShopId(String shopId) {
        if (shopId == null) {
            return Banner.DEFAULT_SHOP_ID;
        }
        String trimmed = shopId.trim();
        return trimmed.isEmpty() ? Banner.DEFAULT_SHOP_ID : trimmed;
    }

    public static boolean isTitleValid(String title) {
        return title != null && !title.trim().isEmpty();
    }

    public static List<Banner> sortByOrder(List<Banner> banners) {
        List<Banner> sorted = new ArrayList<>();
        if (banners != null) {
            for (Banner item : banners) {
                if (item != null) {
                    sorted.add(item);
                }
            }
        }
        sorted.sort(ORDER_COMPARATOR);
        return Collections.unmodifiableList(sorted);
    }

    public static List<Banner> filterForShop(List<Banner> banners, String shopId, boolean activeOnly) {
        String targetShopId = normalizeShopId(shopId);
        List<Banner> filtered = new ArrayList<>();
        if (banners != null) {
            for (Banner item : banners) {
                if (item == null) {
                    continue;
                }
                if (!targetShopId.equals(item.getShopId())) {
                    continue;
                }
                if (activeOnly && !item.isActive()) {
                    continue;
                }
                filtered.add(item);
            }
        }
        return sortByOrder(filtered);
    }

    public static int nextSortOrder(List<Banner> shopBanners) {
        if (shopBanners == null || shopBanners.isEmpty()) {
            return 0;
        }
        int max = -1;
        for (Banner item : shopBanners) {
            if (item != null && item.getSortOrder() > max) {
                max = item.getSortOrder();
            }
        }
        return max + 1;
    }
}
