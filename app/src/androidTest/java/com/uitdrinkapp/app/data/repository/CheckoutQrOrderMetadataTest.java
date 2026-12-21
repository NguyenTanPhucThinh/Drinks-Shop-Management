package com.uitdrinkapp.app.data.repository;

import android.content.Context;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import com.uitdrinkapp.app.TestTables;
import com.uitdrinkapp.app.data.model.CartLine;
import com.uitdrinkapp.app.data.model.FulfillmentMethod;
import com.uitdrinkapp.app.data.model.Order;
import com.uitdrinkapp.app.data.model.OrderStatus;
import com.uitdrinkapp.app.data.model.PaymentMethod;
import com.uitdrinkapp.app.data.model.PaymentStatus;
import com.uitdrinkapp.app.data.model.Temperature;
import com.uitdrinkapp.app.data.model.User;
import java.util.Collections;
import java.util.UUID;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;

@RunWith(AndroidJUnit4.class)
public final class CheckoutQrOrderMetadataTest {
    private Context context;
    private String testPrefs;
    private LocalBuyerOrderRepository repo;

    @Before
    public void setUp() {
        context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        assertNotNull("Buyer demo login failed", RepositoryProvider.get(context)
                .auth().login("demo@uit.edu.vn", "123456", User.Role.BUYER));
        TestTables.sitAt(context, "05");
        testPrefs = "khang_qr_checkout_test_" + UUID.randomUUID();
        repo = new LocalBuyerOrderRepository(context, testPrefs);
    }

    @After
    public void tearDown() {
        context.getSharedPreferences(testPrefs, Context.MODE_PRIVATE).edit().clear().commit();
        RepositoryProvider.get(context).auth().logout();
    }

    private CartLine sampleLine() {
        return new CartLine("milk_tea", "Trà sữa truyền thống", 35_000L,
                CartLine.Size.M, CartLine.Level.P50, CartLine.Level.P50,
                Collections.emptyList(), 1, 40_000L,
                Temperature.ICED);
    }

    @Test
    public void placeOrderWithDetailsPreservesEwalletPhoneAndNote() {
        repo.addToCart(sampleLine());
        Order created = repo.placeOrderWithDetails("", "Nguyễn Văn A",
                PaymentMethod.EWALLET, FulfillmentMethod.TAKEAWAY, "0901234567", "Ít đá, giao nhanh");

        Order reloaded = repo.getOrder(created.orderId);
        assertNotNull(reloaded);
        assertEquals(PaymentMethod.EWALLET, reloaded.paymentMethod);
        assertEquals(PaymentStatus.UNPAID, reloaded.paymentStatus);
        assertEquals(OrderStatus.PENDING, reloaded.status);
        assertEquals("0901234567", reloaded.customerPhone);
        assertEquals("Ít đá, giao nhanh", reloaded.note);
        assertEquals(Temperature.ICED, reloaded.items.get(0).temperature);
        assertEquals(FulfillmentMethod.TAKEAWAY, reloaded.fulfillmentMethod);
    }

    @Test
    public void placeOrderWithDetailsHandlesEmptyPhoneAndNoteSafely() {
        repo.addToCart(sampleLine());
        Order created = repo.placeOrderWithDetails("", "Khách",
                PaymentMethod.EWALLET, FulfillmentMethod.AT_COUNTER, "", "");

        Order reloaded = repo.getOrder(created.orderId);
        assertNotNull(reloaded);
        assertEquals(PaymentMethod.EWALLET, reloaded.paymentMethod);
        assertEquals("", reloaded.customerPhone);
        assertEquals("", reloaded.note);
    }
}
