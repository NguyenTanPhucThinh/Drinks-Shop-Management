package com.uitdrinkapp.app.data.repository;

import android.content.Context;
import android.content.SharedPreferences;
import com.uitdrinkapp.app.data.mock.ShopMockData;
import com.uitdrinkapp.app.data.model.Shop;
import com.uitdrinkapp.app.data.model.User;
import java.util.function.Supplier;

public final class FakeShopRepository implements ShopRepository {
    private static final String PREFS = "vy_shop_store";
    private static final String KEY_NAME = "shop_name";
    private static final String KEY_ADDRESS = "shop_address";
    private static final String KEY_HOURS = "shop_hours";
    private static final String KEY_DESCRIPTION = "shop_description";
    private static final String KEY_PHONE = "shop_phone";
    private static final String KEY_EMAIL = "shop_email";
    private final SharedPreferences prefs;

    /** Account whose phone and email stand in until the shop saves its own. */
    private final Supplier<User> owner;

    public FakeShopRepository() {
        this.prefs = null;
        this.owner = () -> null;
    }

    public FakeShopRepository(Context context, Supplier<User> owner) {
        this(context, PREFS, owner);
    }

    FakeShopRepository(Context context, String prefsName, Supplier<User> owner) {
        this.prefs = context.getApplicationContext().getSharedPreferences(prefsName, Context.MODE_PRIVATE);
        this.owner = owner;
    }

    private Shop getShop() {
        String name = prefs != null ? prefs.getString(KEY_NAME, ShopMockData.SHOP.getName()) : ShopMockData.SHOP.getName();
        String address = prefs != null ? prefs.getString(KEY_ADDRESS, "12 Võ Văn Ngân, Thủ Đức, TP.HCM") : "12 Võ Văn Ngân, Thủ Đức, TP.HCM";
        String hours = prefs != null ? prefs.getString(KEY_HOURS, "07:00 - 22:00") : "07:00 - 22:00";
        String description = prefs != null ? prefs.getString(KEY_DESCRIPTION, ShopMockData.SHOP.getDescription()) : ShopMockData.SHOP.getDescription();
        User account = owner.get();
        String ownerPhone = account == null ? "" : account.phone;
        String ownerEmail = account == null ? "" : account.email;
        String phone = prefs != null ? prefs.getString(KEY_PHONE, ownerPhone) : ownerPhone;
        String email = prefs != null ? prefs.getString(KEY_EMAIL, ownerEmail) : ownerEmail;
        return new Shop(ShopMockData.SHOP.getId(), ShopMockData.SHOP.getCode(), name, address, hours,
                description, phone, email);
    }

    @Override
    public Shop findByCode(String code) {
        return ShopMockData.SHOP.getCode().equals(code) ? getShop() : null;
    }

    @Override
    public Shop findById(String id) {
        return ShopMockData.SHOP.getId().equals(id) ? getShop() : null;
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
    public void updateShopInfo(String name, String address, String hours, String phone, String email) {
        if (prefs != null) {
            prefs.edit()
                    .putString(KEY_NAME, name.trim())
                    .putString(KEY_ADDRESS, address.trim())
                    .putString(KEY_HOURS, hours.trim())
                    .putString(KEY_PHONE, phone.trim())
                    .putString(KEY_EMAIL, email.trim())
                    .apply();
        }
    }
}
