package com.uitdrinkapp.app.data.repository;

import android.content.Context;
import android.content.SharedPreferences;
import com.uitdrinkapp.app.data.mock.ShopMockData;
import com.uitdrinkapp.app.data.model.Shop;
import com.uitdrinkapp.app.data.model.User;
import java.util.function.Function;

public final class FakeShopRepository implements ShopRepository {
    private static final String PREFS = "vy_shop_store";
    private static final String KEY_NAME = "shop_name";
    private static final String KEY_ADDRESS = "shop_address";
    private static final String KEY_HOURS = "shop_hours";
    private static final String KEY_DESCRIPTION = "shop_description";
    private static final String KEY_PHONE = "shop_phone";
    private static final String KEY_EMAIL = "shop_email";
    private final SharedPreferences prefs;

    /** Finds the owner, whose phone and email stand in until the shop saves its own. */
    private final Function<String, User> owners;

    public FakeShopRepository() {
        this.prefs = null;
        this.owners = id -> null;
    }

    public FakeShopRepository(Context context, Function<String, User> owners) {
        this(context, PREFS, owners);
    }

    FakeShopRepository(Context context, String prefsName, Function<String, User> owners) {
        this.prefs = context.getApplicationContext().getSharedPreferences(prefsName, Context.MODE_PRIVATE);
        this.owners = owners;
    }

    /** The shop with what its owner has saved over the starting details. */
    private Shop withSavedInfo(Shop shop) {
        User owner = owners.apply(shop.getOwnerId());
        return new Shop(shop.getId(), shop.getOwnerId(), shop.getCode(),
                saved(shop, KEY_NAME, shop.getName()),
                saved(shop, KEY_ADDRESS, shop.getAddress()),
                saved(shop, KEY_HOURS, shop.getHours()),
                saved(shop, KEY_DESCRIPTION, shop.getDescription()),
                saved(shop, KEY_PHONE, owner == null ? "" : owner.phone),
                saved(shop, KEY_EMAIL, owner == null ? "" : owner.email));
    }

    private String saved(Shop shop, String name, String fallback) {
        return prefs == null ? fallback : prefs.getString(key(shop.getId(), name), fallback);
    }

    /** The first shop keeps the keys it was saved under when it was the only one. */
    private static String key(String shopId, String name) {
        return ShopMockData.SHOP.getId().equals(shopId) ? name : shopId + "_" + name;
    }

    @Override
    public Shop findByCode(String code) {
        for (Shop shop : ShopMockData.SHOPS) if (shop.getCode().equals(code)) return withSavedInfo(shop);
        return null;
    }

    @Override
    public Shop findById(String id) {
        for (Shop shop : ShopMockData.SHOPS) if (shop.getId().equals(id)) return withSavedInfo(shop);
        return null;
    }

    @Override
    public Shop findByOwner(String ownerId) {
        for (Shop shop : ShopMockData.SHOPS) if (shop.getOwnerId().equals(ownerId)) return withSavedInfo(shop);
        return null;
    }

    @Override
    public String getDemoCode() {
        return ShopMockData.DEMO_SHOP_CODE;
    }

    @Override
    public String getDemoTable() {
        return ShopMockData.DEMO_TABLE;
    }

    @Override
    public void updateShopInfo(String shopId, String name, String address, String hours, String phone, String email) {
        if (prefs != null) {
            prefs.edit()
                    .putString(key(shopId, KEY_NAME), name.trim())
                    .putString(key(shopId, KEY_ADDRESS), address.trim())
                    .putString(key(shopId, KEY_HOURS), hours.trim())
                    .putString(key(shopId, KEY_PHONE), phone.trim())
                    .putString(key(shopId, KEY_EMAIL), email.trim())
                    .apply();
        }
    }
}
