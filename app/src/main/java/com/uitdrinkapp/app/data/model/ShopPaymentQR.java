package com.uitdrinkapp.app.data.model;

/** Persistent shop payment QR configuration keyed by (shopId, provider). */
public final class ShopPaymentQR {
    private final String shopId;
    private final PaymentQrProvider provider;
    private final String imageUrl;
    private final long updatedAt;

    public ShopPaymentQR(String shopId, PaymentQrProvider provider, String imageUrl, long updatedAt) {
        if (provider == null) {
            throw new IllegalArgumentException("PaymentQrProvider is required");
        }
        String cleanShopId = shopId == null ? "" : shopId.trim();
        this.shopId = cleanShopId.isEmpty() ? Banner.DEFAULT_SHOP_ID : cleanShopId;
        this.provider = provider;
        this.imageUrl = imageUrl == null ? "" : imageUrl.trim();
        this.updatedAt = Math.max(0L, updatedAt);
    }

    public static String storageKey(String shopId, PaymentQrProvider provider) {
        if (provider == null) {
            throw new IllegalArgumentException("PaymentQrProvider is required");
        }
        String cleanShopId = shopId == null || shopId.trim().isEmpty()
                ? Banner.DEFAULT_SHOP_ID : shopId.trim();
        return cleanShopId + ":" + provider.name();
    }

    public String getShopId() { return shopId; }
    public PaymentQrProvider getProvider() { return provider; }
    public String getImageUrl() { return imageUrl; }
    public long getUpdatedAt() { return updatedAt; }
}
