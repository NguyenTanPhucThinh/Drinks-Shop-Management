package com.uitdrinkapp.app.data.repository;

import android.content.Context;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import com.uitdrinkapp.app.data.mock.ShopMockData;
import com.uitdrinkapp.app.data.model.Banner;
import com.uitdrinkapp.app.data.model.PaymentQrProvider;
import com.uitdrinkapp.app.data.model.ShopPaymentQR;
import java.util.List;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

@RunWith(AndroidJUnit4.class)
public final class LocalBannerAndPaymentQrRepositoryTest {
    private Context context;
    private String shopId;

    @Before
    public void setUp() {
        context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        shopId = ShopMockData.SHOP.getId();
        context.getSharedPreferences("khang_banner_store_v1", Context.MODE_PRIVATE)
                .edit().clear().commit();
        context.getSharedPreferences("khang_payment_qr_store_v1", Context.MODE_PRIVATE)
                .edit().clear().commit();
    }

    @Test
    public void bannerCrudAndTogglePersistAcrossInstancesAndAllowEmptyState() {
        LocalBannerRepository first = new LocalBannerRepository(context);
        List<Banner> seeded = first.getAllBanners(shopId);
        assertEquals(2, seeded.size());
        assertEquals(2, first.getActiveBanners(shopId).size());

        Banner added = first.saveBanner(new Banner("", shopId, "home_matcha",
                "Trà sữa Matcha mới", "Thử ngay", true, 2));
        assertFalse(added.getId().isEmpty());
        assertTrue(first.setActive(added.getId(), false));

        LocalBannerRepository second = new LocalBannerRepository(context);
        assertEquals(3, second.getAllBanners(shopId).size());
        assertEquals(2, second.getActiveBanners(shopId).size());

        for (Banner item : second.getAllBanners(shopId)) {
            assertTrue(second.deleteBanner(item.getId()));
        }

        LocalBannerRepository third = new LocalBannerRepository(context);
        assertTrue(third.getAllBanners(shopId).isEmpty());
        assertTrue(third.getActiveBanners(shopId).isEmpty());
    }

    @Test
    public void paymentQrSeparatesMomoAndZaloPayPerShop() {
        LocalPaymentQrRepository first = new LocalPaymentQrRepository(context);
        assertNull(first.getPaymentQr(shopId, PaymentQrProvider.MOMO));
        assertNull(first.getPaymentQr(shopId, PaymentQrProvider.ZALOPAY));

        first.savePaymentQr(new ShopPaymentQR(shopId, PaymentQrProvider.MOMO,
                "home_banner_tea", 1000L));
        first.savePaymentQr(new ShopPaymentQR(shopId, PaymentQrProvider.ZALOPAY,
                "home_banner_peach", 2000L));

        LocalPaymentQrRepository second = new LocalPaymentQrRepository(context);
        ShopPaymentQR momo = second.getPaymentQr(shopId, PaymentQrProvider.MOMO);
        ShopPaymentQR zalo = second.getPaymentQr(shopId, PaymentQrProvider.ZALOPAY);
        assertNotNull(momo);
        assertNotNull(zalo);
        assertEquals("home_banner_tea", momo.getImageUrl());
        assertEquals("home_banner_peach", zalo.getImageUrl());
        assertEquals(2, second.getAllForShop(shopId).size());

        assertTrue(second.deletePaymentQr(shopId, PaymentQrProvider.MOMO));
        LocalPaymentQrRepository third = new LocalPaymentQrRepository(context);
        assertNull(third.getPaymentQr(shopId, PaymentQrProvider.MOMO));
        assertNotNull(third.getPaymentQr(shopId, PaymentQrProvider.ZALOPAY));
    }
}
