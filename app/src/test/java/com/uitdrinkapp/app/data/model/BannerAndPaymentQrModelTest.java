package com.uitdrinkapp.app.data.model;

import com.uitdrinkapp.app.data.local.AppImageStorage;
import com.uitdrinkapp.app.data.repository.BannerPolicy;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class BannerAndPaymentQrModelTest {
    @Test
    public void legacyBannerConstructorKeepsBackwardCompatibility() {
        Banner banner = new Banner("home_banner_tea", "  Ưu đãi  ", "  Giảm giá  ");
        assertEquals("banner_home_banner_tea", banner.getId());
        assertEquals(Banner.DEFAULT_SHOP_ID, banner.getShopId());
        assertEquals("home_banner_tea", banner.getImageKey());
        assertEquals("Ưu đãi", banner.getTitle());
        assertEquals("Giảm giá", banner.getSubtitle());
        assertTrue(banner.isActive());
        assertEquals(0, banner.getSortOrder());
    }

    @Test
    public void fullBannerSupportsToggleAndSortOrderImmutably() {
        Banner original = new Banner("b1", "", "home_banner_peach", "Title", "Sub", false, -3);
        assertEquals(Banner.DEFAULT_SHOP_ID, original.getShopId());
        assertFalse(original.isActive());
        assertEquals(0, original.getSortOrder());

        Banner activated = original.withActive(true).withSortOrder(4);
        assertFalse(original.isActive());
        assertTrue(activated.isActive());
        assertEquals(4, activated.getSortOrder());
    }

    @Test
    public void bannerPolicyFiltersByShopActiveAndSortsByOrder() {
        Banner b2 = new Banner("b2", "abc", "k2", "Second", "", true, 2);
        Banner b1Hidden = new Banner("b1", "abc", "k1", "First hidden", "", false, 0);
        Banner b0 = new Banner("b0", "abc", "k0", "First active", "", true, 1);
        Banner otherShop = new Banner("b9", "xyz", "k9", "Other", "", true, 0);

        List<Banner> allAbc = BannerPolicy.filterForShop(
                Arrays.asList(b2, b1Hidden, b0, otherShop), "abc", false);
        assertEquals(3, allAbc.size());
        assertEquals("b1", allAbc.get(0).getId());
        assertEquals("b0", allAbc.get(1).getId());
        assertEquals("b2", allAbc.get(2).getId());

        List<Banner> activeAbc = BannerPolicy.filterForShop(
                Arrays.asList(b2, b1Hidden, b0, otherShop), "abc", true);
        assertEquals(2, activeAbc.size());
        assertEquals("b0", activeAbc.get(0).getId());
        assertEquals("b2", activeAbc.get(1).getId());
        assertEquals(3, BannerPolicy.nextSortOrder(allAbc));
        assertEquals(0, BannerPolicy.nextSortOrder(Collections.emptyList()));
    }

    @Test
    public void bannerPolicyValidatesNonEmptyTitle() {
        assertFalse(BannerPolicy.isTitleValid(null));
        assertFalse(BannerPolicy.isTitleValid("   "));
        assertTrue(BannerPolicy.isTitleValid("Ưu đãi trà sữa"));
    }

    @Test
    public void shopPaymentQrAndProviderParsingWorkAsExpected() {
        assertEquals(PaymentQrProvider.MOMO, PaymentQrProvider.fromStorage("momo"));
        assertEquals(PaymentQrProvider.ZALOPAY, PaymentQrProvider.fromStorage(" ZALOPAY "));
        assertNull(PaymentQrProvider.fromStorage("cash"));
        assertNull(PaymentQrProvider.fromStorage(null));

        ShopPaymentQR qr = new ShopPaymentQR("", PaymentQrProvider.MOMO,
                "file:///data/user/0/app/files/payment_qr/qr_momo_1.png", 123456L);
        assertEquals(Banner.DEFAULT_SHOP_ID, qr.getShopId());
        assertEquals("abc:MOMO", ShopPaymentQR.storageKey(qr.getShopId(), qr.getProvider()));
        assertEquals("qr_momo_1.png", AppImageStorage.displayFileName(qr.getImageUrl()));
        assertEquals("home_banner_tea", AppImageStorage.displayFileName("home_banner_tea"));
    }
}
