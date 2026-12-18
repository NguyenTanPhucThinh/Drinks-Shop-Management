package com.uitdrinkapp.app.data.repository;

import android.content.Context;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import com.uitdrinkapp.app.data.model.Shop;
import com.uitdrinkapp.app.data.model.User;
import java.util.UUID;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;

/** Buyers see the shop's own phone and email, never sample ones. Uses an isolated store. */
@RunWith(AndroidJUnit4.class)
public final class ShopContactTest {
    private static final User OWNER = new User("seller-demo", "Chủ quán",
            "owner@shop.test", "0987654321", User.Role.SELLER);
    private Context context;
    private String testPrefs;

    @Before public void setUp() {
        context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        testPrefs = "shop_test_" + UUID.randomUUID();
    }

    @After public void tearDown() {
        context.getSharedPreferences(testPrefs, Context.MODE_PRIVATE).edit().clear().commit();
    }

    private FakeShopRepository repository() {
        return new FakeShopRepository(context, testPrefs, id -> id.equals(OWNER.id) ? OWNER : null);
    }

    @Test public void contactComesFromTheOwnerAccountUntilTheShopIsSaved() {
        Shop shop = repository().findById("abc");
        assertEquals("0987654321", shop.getPhone());
        assertEquals("owner@shop.test", shop.getEmail());
    }

    @Test public void savedContactSurvivesANewRepository() {
        repository().updateShopInfo("abc", "Quán", "Địa chỉ", "07:00 - 22:00",
                " 0123456789 ", " hello@shop.test ");
        Shop shop = repository().findById("abc");
        assertEquals("0123456789", shop.getPhone());
        assertEquals("hello@shop.test", shop.getEmail());
    }

    @Test public void aRegisteredSellerGetsOneEmptyShopWithItsOwnCode() {
        Shop shop = repository().createShop("seller-new", "Quán của Lan");
        assertEquals(shop.getId(), repository().createShop("seller-new", "Tên khác").getId());
        assertEquals(shop.getId(), repository().findByCode(shop.getCode()).getId());
        assertEquals("Quán của Lan", repository().findByOwner("seller-new").getName());
        assertNotEquals(shop.getCode(), repository().createShop("seller-other", "Quán khác").getCode());
        assertEquals("abc", repository().createShop(OWNER.id, "Tên khác").getId());
    }

    @Test public void eachShopKeepsItsOwnDetails() {
        FakeShopRepository shops = repository();
        shops.updateShopInfo("xyz", "Quán hai", "Địa chỉ hai", "08:00 - 20:00", "0900000002", "");
        assertEquals("Quán hai", shops.findByOwner("seller-demo-2").getName());
        assertEquals("Quán hai", shops.findByCode("TS-0456").getName());
        assertEquals("Quán Trà Sữa ABC", shops.findByOwner(OWNER.id).getName());
        assertEquals("0987654321", shops.findById("abc").getPhone());
        assertNull(shops.findByOwner("buyer-demo"));
    }
}
