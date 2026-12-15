package com.uitdrinkapp.app.data.repository;

import android.content.Context;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import com.uitdrinkapp.app.TestTables;
import com.uitdrinkapp.app.data.model.CartLine;
import com.uitdrinkapp.app.data.model.Notification;
import com.uitdrinkapp.app.data.model.Order;
import com.uitdrinkapp.app.data.model.OrderStatus;
import com.uitdrinkapp.app.data.model.Review;
import com.uitdrinkapp.app.data.model.User;
import java.util.Collections;
import java.util.UUID;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;

/** Order events reach the other side's bell and survive a restart. Uses an isolated store. */
@RunWith(AndroidJUnit4.class)
public final class OrderNotificationTest {
    private static final Notification.RecipientType BUYER = Notification.RecipientType.BUYER;
    private static final Notification.RecipientType SELLER = Notification.RecipientType.SELLER;
    private static final String SELLER_ID = "seller-demo";
    private Context context;
    private String testPrefs;
    private LocalBuyerOrderRepository orders;
    private String buyerId;

    @Before public void setUp() {
        context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        User buyer = RepositoryProvider.get(context).auth().login("demo@uit.edu.vn", "123456");
        assertNotNull("Buyer demo login failed", buyer);
        buyerId = buyer.id;
        TestTables.sitAt(context, "05");
        testPrefs = "notification_test_" + UUID.randomUUID();
        orders = new LocalBuyerOrderRepository(context, testPrefs);
    }

    @After public void tearDown() {
        context.getSharedPreferences(testPrefs, Context.MODE_PRIVATE).edit().clear().commit();
        RepositoryProvider.get(context).auth().logout();
    }

    private Order place() {
        orders.addToCart(new CartLine("coffee-03", "Cà phê muối", 39_000L, CartLine.Size.S,
                CartLine.Level.P50, CartLine.Level.P50, Collections.emptyList(), 1));
        return orders.placeOrder("");
    }

    @Test public void eachSideHearsOnlyAboutTheOtherSide() {
        Order order = place();
        assertEquals(1, orders.notifications.getNotifications(SELLER, SELLER_ID).size());
        assertEquals(0, orders.notifications.getNotifications(BUYER, buyerId).size());

        assertTrue(orders.updateStatus(order.shopId, order.orderId, OrderStatus.PREPARING));
        assertTrue(orders.updateStatus(order.shopId, order.orderId, OrderStatus.COMPLETED));
        assertEquals(2, orders.notifications.getNotifications(BUYER, buyerId).size());
        assertEquals(1, orders.notifications.getNotifications(SELLER, SELLER_ID).size());

        orders.submitReview(new Review(order.orderId, "coffee-03", "Cà phê muối", "Khách", 5,
                Collections.emptyList(), "Ngon", Collections.emptyList()));
        assertEquals(2, orders.notifications.getNotifications(SELLER, SELLER_ID).size());

        Order second = place();
        assertTrue(orders.cancelOrder(second.orderId));
        assertEquals(4, orders.notifications.getNotifications(SELLER, SELLER_ID).size());
        assertEquals(2, orders.notifications.getNotifications(BUYER, buyerId).size());
    }

    @Test public void noticesAndReadStateSurviveANewRepository() {
        place();
        orders.notifications.markAllAsRead(SELLER, SELLER_ID);
        place();
        NotificationRepository reloaded =
                new LocalBuyerOrderRepository(context, testPrefs).notifications;
        assertEquals(2, reloaded.getNotifications(SELLER, SELLER_ID).size());
        assertEquals(1, reloaded.getUnreadCount(SELLER, SELLER_ID));
    }
}
