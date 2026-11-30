package com.uitdrinkapp.app.data.model;

/** Promotional banner displayed on the buyer Home screen and managed by the seller. */
public final class Banner {
    public static final String DEFAULT_SHOP_ID = "abc";

    private final String id;
    private final String shopId;
    private final String imageKey;
    private final String title;
    private final String subtitle;
    private final boolean active;
    private final int sortOrder;

    public Banner(String imageKey, String title, String subtitle) {
        this(defaultId(imageKey), DEFAULT_SHOP_ID, imageKey, title, subtitle, true, 0);
    }

    public Banner(String id, String shopId, String imageKey, String title, String subtitle,
                  boolean active, int sortOrder) {
        this.id = trimOrEmpty(id);
        String normalizedShopId = trimOrEmpty(shopId);
        this.shopId = normalizedShopId.isEmpty() ? DEFAULT_SHOP_ID : normalizedShopId;
        this.imageKey = trimOrEmpty(imageKey);
        this.title = trimOrEmpty(title);
        this.subtitle = trimOrEmpty(subtitle);
        this.active = active;
        this.sortOrder = Math.max(0, sortOrder);
    }

    private static String defaultId(String imageKey) {
        String clean = trimOrEmpty(imageKey);
        return clean.isEmpty() ? "banner_legacy" : "banner_" + clean;
    }

    private static String trimOrEmpty(String value) {
        return value == null ? "" : value.trim();
    }

    public String getId() { return id; }
    public String getShopId() { return shopId; }
    public String getImageKey() { return imageKey; }
    public String getTitle() { return title; }
    public String getSubtitle() { return subtitle; }
    public boolean isActive() { return active; }
    public int getSortOrder() { return sortOrder; }

    public Banner withActive(boolean active) {
        return new Banner(id, shopId, imageKey, title, subtitle, active, sortOrder);
    }

    public Banner withSortOrder(int sortOrder) {
        return new Banner(id, shopId, imageKey, title, subtitle, active, sortOrder);
    }
}
