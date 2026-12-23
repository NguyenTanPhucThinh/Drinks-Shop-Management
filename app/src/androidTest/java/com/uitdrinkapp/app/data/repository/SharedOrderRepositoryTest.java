package com.uitdrinkapp.app.data.repository;

import android.content.SharedPreferences;
import android.content.Context;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import com.uitdrinkapp.app.data.model.CartLine;
import com.uitdrinkapp.app.data.model.Order;
import com.uitdrinkapp.app.data.model.OrderStatus;
import com.uitdrinkapp.app.data.model.PaymentMethod;
import com.uitdrinkapp.app.data.model.PaymentStatus;
import com.uitdrinkapp.app.data.model.Review;
import com.uitdrinkapp.app.data.model.ShopSession;
import com.uitdrinkapp.app.data.model.DiningTable;
import com.uitdrinkapp.app.TestTables;
import com.uitdrinkapp.app.data.model.User;
import com.uitdrinkapp.app.domain.OrderStatistics;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import java.util.Arrays;
import java.util.Collections;
import java.util.UUID;
import static org.junit.Assert.*;

/** Isolated instrumentation tests; never wipe the production SharedPreferences. */
@RunWith(AndroidJUnit4.class)
public final class SharedOrderRepositoryTest {
    private Context context;
    private String testPrefs;
    private LocalBuyerOrderRepository buyer;

    @Before public void setup() {
        context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        signIn("demo@uit.edu.vn");
        TestTables.sitAt(context, "05");
        testPrefs = "task02_test_" + UUID.randomUUID();
        buyer = new LocalBuyerOrderRepository(context, testPrefs);
    }

    @After public void cleanup() {
        context.getSharedPreferences(testPrefs, Context.MODE_PRIVATE).edit().clear().commit();
        RepositoryProvider.get(context).auth().logout();
    }

    private String signIn(String email) {
        User user = RepositoryProvider.get(context).auth().login(email, "123456",
                email.startsWith("seller") ? User.Role.SELLER : User.Role.BUYER);
        assertNotNull("Demo login failed: " + email, user);
        return user.id;
    }

    private CartLine drink() {
        return new CartLine("coffee-03", "Cà phê muối", 39_000L,
                CartLine.Size.S, CartLine.Level.P50, CartLine.Level.P50,
                Collections.emptyList(), 1);
    }

    @Test public void aCartLineStopsAt99EvenWhenTheSameDrinkIsAddedAgain() {
        CartLine many = new CartLine("coffee-03", "Cà phê muối", 39_000L,
                CartLine.Size.S, CartLine.Level.P50, CartLine.Level.P50,
                Collections.emptyList(), 60);
        buyer.addToCart(many);
        buyer.addToCart(many);
        assertEquals(1, buyer.getCart().size());
        assertEquals(99, buyer.getCart().get(0).quantity);
    }

    @Test public void providerReturnsSameInstance() {
        assertSame(LocalBuyerOrderRepository.getInstance(context),
                RepositoryProvider.get(context).orders());
    }

    @Test public void sellerReadsBuyerOrderAndCanCancelDuringPreparation() {
        buyer.addToCart(drink());
        Order order = buyer.placeOrder("");
        OrderRepository seller = buyer;
        assertNotNull(seller.getShopOrder(order.shopId, order.orderId));
        assertEquals(PaymentMethod.UNSPECIFIED, order.paymentMethod);
        assertTrue(seller.updateStatus(order.shopId, order.orderId, OrderStatus.PREPARING));
        assertFalse(buyer.cancelOrder(order.orderId));
        assertTrue(seller.updateStatus(order.shopId, order.orderId, OrderStatus.CANCELLED));
        assertEquals(OrderStatus.CANCELLED, buyer.getOrder(order.orderId).status);
        assertFalse(seller.updateStatus(order.shopId, order.orderId, OrderStatus.COMPLETED));
    }

    @Test public void checkoutMetadataIsPersistedForSellerOrderReads() {
        buyer.addToCart(drink());
        Order placed = buyer.placeOrder("", "Buyer Đã Đăng Ký", PaymentMethod.EWALLET);

        Order sellerView = buyer.getOrder(placed.orderId);
        assertNotNull(sellerView);
        assertEquals("Buyer Đã Đăng Ký", sellerView.customerName);
        assertEquals(PaymentMethod.EWALLET, sellerView.paymentMethod);
    }

    @Test public void unpaidOrderIsPreparedButCompletedOnlyAfterPayment() {
        for (PaymentMethod method : new PaymentMethod[] {PaymentMethod.CASH, PaymentMethod.EWALLET}) {
            buyer.addToCart(drink());
            Order order = buyer.placeOrder("", "An", method);
            assertTrue(buyer.updateStatus("abc", order.orderId, OrderStatus.PREPARING));
            assertFalse(buyer.updateStatus("abc", order.orderId, OrderStatus.COMPLETED));
            assertFalse(buyer.updatePaymentStatus("abc", order.orderId, PaymentStatus.REFUNDED));
            assertTrue(buyer.updatePaymentStatus("abc", order.orderId, PaymentStatus.PAID));

            Order paid = new LocalBuyerOrderRepository(context, testPrefs).getOrder(order.orderId);
            assertEquals(PaymentStatus.PAID, paid.paymentStatus);
            assertEquals("Payment never moves the order", OrderStatus.PREPARING, paid.status);
            assertTrue(buyer.updateStatus("abc", order.orderId, OrderStatus.COMPLETED));
        }
    }

    @Test public void cancelledOrderKeepsItsPaymentUntilTheSellerRefundsIt() {
        buyer.addToCart(drink());
        Order paid = buyer.placeOrder("", "An", PaymentMethod.CASH);
        assertTrue(buyer.updatePaymentStatus("abc", paid.orderId, PaymentStatus.PAID));
        assertFalse(buyer.updatePaymentStatus("abc", paid.orderId, PaymentStatus.REFUNDED));
        assertTrue(buyer.updateStatus("abc", paid.orderId, OrderStatus.CANCELLED));
        assertEquals(PaymentStatus.PAID, buyer.getOrder(paid.orderId).paymentStatus);
        assertTrue(buyer.updatePaymentStatus("abc", paid.orderId, PaymentStatus.REFUNDED));

        // The buyer may have transferred the money just before cancelling.
        buyer.addToCart(drink());
        Order wallet = buyer.placeOrder("", "An", PaymentMethod.EWALLET);
        assertTrue(buyer.cancelOrder(wallet.orderId));
        assertEquals(PaymentStatus.UNPAID, buyer.getOrder(wallet.orderId).paymentStatus);
        assertTrue(buyer.updatePaymentStatus("abc", wallet.orderId, PaymentStatus.PAID));
        assertTrue(buyer.updatePaymentStatus("abc", wallet.orderId, PaymentStatus.REFUNDED));
        assertEquals(OrderStatus.CANCELLED, buyer.getOrder(wallet.orderId).status);
    }

    @Test public void orderSavedBeforePaymentStatusStillFinishes() throws Exception {
        JSONObject old = new Order("OLDPAY", 1L, "07", Collections.emptyList(), 0L, 0L, "",
                OrderStatus.PREPARING, "An", PaymentMethod.EWALLET).toJson();
        old.remove("paymentStatus");
        context.getSharedPreferences(testPrefs, Context.MODE_PRIVATE).edit()
                .putString("orders", new JSONArray().put(old).toString()).commit();
        assertEquals(PaymentStatus.UNKNOWN, buyer.getOrder("OLDPAY").paymentStatus);
        assertFalse(buyer.updatePaymentStatus("abc", "OLDPAY", PaymentStatus.PAID));
        assertTrue(buyer.updateStatus("abc", "OLDPAY", OrderStatus.COMPLETED));
    }

    @Test public void copiesOfAnOrderKeepItsPayment() {
        Order order = new Order("COPY", 1L, "07", Collections.emptyList(), 0L, 0L, "", OrderStatus.PENDING);
        order.paymentStatus = PaymentStatus.PAID;
        for (Order copy : Arrays.asList(order.withCustomerName("B"), order.withCustomerId("b"),
                order.withShopId("xyz"), order.withCreatedAt(2L)))
            assertEquals(PaymentStatus.PAID, copy.paymentStatus);
    }

    @Test public void completedOrderIsCountedAndCanBeReviewed() {
        buyer.addToCart(drink());
        Order order = buyer.placeOrder("");
        assertTrue(buyer.updateStatus(order.shopId, order.orderId, OrderStatus.PREPARING));
        assertTrue(buyer.updateStatus(order.shopId, order.orderId, OrderStatus.COMPLETED));
        Review review = new Review(order.orderId, "Khách",
                5, Collections.singletonList("Ngon"), "Ổn",
                Arrays.asList("file:///reviews/a.jpg", "file:///reviews/b.jpg"));
        buyer.submitReview(review);
        assertTrue(((OrderRepository) buyer).hasReview(order.orderId));
        Review seen = ((OrderRepository) buyer).getReview(order.orderId);
        assertEquals(5, seen.rating);
        assertEquals("The seller reads every photo of the review", review.imageUris, seen.imageUris);
        OrderStatistics stats = ((OrderRepository) buyer).getStatistics(order.shopId);
        assertTrue(stats.completedRevenue >= 39_000L);
        assertTrue(stats.completedCount >= 1);
    }

    @Test public void legacyWithoutMetadataIsReadable() throws Exception {
        Order order = new Order("LEGACY", System.currentTimeMillis(), "07",
                Collections.emptyList(), 0L, 0L, "", OrderStatus.COMPLETED);
        JSONObject object = order.toJson();
        object.remove("customerName"); object.remove("paymentMethod");
        object.remove("paymentStatus");
        JSONArray saved = new JSONArray(); saved.put(object);
        context.getSharedPreferences(testPrefs, Context.MODE_PRIVATE).edit()
                .putString("orders", saved.toString()).commit();
        Order restored = buyer.getOrder("LEGACY");
        assertNotNull(restored);
        assertEquals(PaymentMethod.UNSPECIFIED, restored.paymentMethod);
        assertEquals(PaymentStatus.UNKNOWN, restored.paymentStatus);
        assertFalse(buyer.hasReview(null));
    }

    @Test public void oldMockOrdersAreDroppedButRealDemoFlaggedOrdersStay() throws Exception {
        JSONObject mock = new Order("TS1021", 1L, "", Collections.emptyList(), 0L, 0L, "", OrderStatus.COMPLETED).toJson();
        JSONObject real = new Order("REAL1", 1L, "07", Collections.emptyList(), 0L, 0L, "", OrderStatus.COMPLETED).toJson();
        mock.put("isDemo", true); real.put("isDemo", true);
        context.getSharedPreferences(testPrefs, Context.MODE_PRIVATE).edit()
                .putString("orders", new JSONArray().put(mock).put(real).toString()).commit();
        assertNull(buyer.getOrder("TS1021"));
        assertNotNull(buyer.getOrder("REAL1"));
    }

    @Test public void signedOutUserCannotPlaceAnOrder() {
        RepositoryProvider.get(context).auth().logout();
        buyer.addToCart(drink());
        assertThrows(IllegalStateException.class, () -> buyer.placeOrder(""));
        assertTrue(buyer.getOrders().isEmpty());
        assertTrue(buyer.getMyOrders().isEmpty());
        assertEquals(1, buyer.getCart().size());
    }

    @Test public void orderWithoutATableIsRefusedAndKeepsTheCart() {
        buyer.addToCart(drink());
        RepositoryProvider.get(context).sessions().saveSession(new ShopSession("abc", " "));
        assertThrows(IllegalStateException.class, () -> buyer.placeOrder(""));
        TestTables.sitAt(context, "05");
        TestTables.setStatus(context, "05", DiningTable.Status.AVAILABLE); // The seller clears the table.
        assertThrows(IllegalStateException.class, () -> buyer.placeOrder(""));
        RepositoryProvider.get(context).sessions().clearSession();
        assertThrows(IllegalStateException.class, () -> buyer.placeOrder(""));
        assertTrue(buyer.getOrders().isEmpty());
        assertEquals(1, buyer.getCart().size());

        TestTables.sitAt(context, "05");
        assertEquals("05", buyer.placeOrder("").tableNumber);
    }

    @Test public void anotherAccountSeesNeitherTheOrderNorTheCart() {
        buyer.addToCart(drink());
        Order order = buyer.placeOrder("");
        buyer.addToCart(drink());

        // The other seeded account; only its id matters here.
        signIn("seller@uit.edu.vn");
        assertTrue(buyer.getCart().isEmpty());
        assertTrue(buyer.getMyOrders().isEmpty());
        assertNull(buyer.getMyOrder(order.orderId));
        assertFalse(buyer.cancelOrder(order.orderId));
        assertNotNull("The shop still reads the order", buyer.getShopOrder("abc", order.orderId));

        signIn("demo@uit.edu.vn");
        assertEquals(1, buyer.getCart().size());
        assertEquals(1, buyer.getMyOrders().size());
        assertTrue(buyer.cancelOrder(order.orderId));
    }

    @Test public void onlyTheBuyerCanReviewTheOrder() {
        buyer.addToCart(drink());
        Order order = buyer.placeOrder("");
        assertTrue(buyer.updateStatus(order.shopId, order.orderId, OrderStatus.PREPARING));
        assertTrue(buyer.updateStatus(order.shopId, order.orderId, OrderStatus.COMPLETED));
        Review review = new Review(order.orderId, "Khách",
                5, Collections.emptyList(), "", Collections.emptyList());
        signIn("seller@uit.edu.vn");
        assertThrows(IllegalStateException.class, () -> buyer.submitReview(review));
        assertFalse(buyer.hasReview(order.orderId));
    }

    @Test public void oldOrdersTakeTheirBuyerFromTheSeparateMap() throws Exception {
        String buyerId = signIn("demo@uit.edu.vn");
        JSONArray saved = new JSONArray();
        for (String id : new String[] {"KNOWN", "UNKNOWN"}) {
            JSONObject old = new Order(id, 1L, "07", Collections.emptyList(), 0L, 0L, "",
                    OrderStatus.PENDING).toJson();
            old.remove("customerId");
            saved.put(old);
        }
        context.getSharedPreferences(testPrefs, Context.MODE_PRIVATE).edit()
                .putString("orders", saved.toString())
                .putString("order_buyers", new JSONObject().put("KNOWN", buyerId).toString()).commit();
        assertEquals(2, buyer.getOrders().size());
        assertEquals(1, buyer.getMyOrders().size());
        assertNotNull(buyer.getMyOrder("KNOWN"));
        assertNull(buyer.getMyOrder("UNKNOWN"));
    }

    @Test public void eachShopReadsOnlyItsOwnOrders() throws Exception {
        buyer.addToCart(drink());
        Order placed = buyer.placeOrder("");
        assertEquals("abc", placed.shopId);
        JSONObject old = new Order("OLD", 1L, "07", Collections.emptyList(), 0L, 0L, "",
                OrderStatus.PENDING).toJson();
        old.remove("shopId"); // Saved before orders carried their shop.
        JSONArray saved = new JSONArray().put(placed.toJson()).put(old)
                .put(placed.withShopId("other-shop").toJson().put("orderId", "OTHER"));
        context.getSharedPreferences(testPrefs, Context.MODE_PRIVATE).edit()
                .putString("orders", saved.toString()).commit();
        assertEquals(2, buyer.getShopOrders("abc").size());
        assertEquals("abc", buyer.getOrder("OLD").shopId);
        assertEquals(1, buyer.getShopOrders("other-shop").size());
        assertEquals("OTHER", buyer.getShopOrders("other-shop").get(0).orderId);
        // A status change rewrites the whole list; every order must keep its shop.
        assertTrue(buyer.updateStatus(placed.shopId, placed.orderId, OrderStatus.PREPARING));
        assertEquals("other-shop", buyer.getOrder("OTHER").shopId);
        assertEquals("abc", buyer.getOrder(placed.orderId).shopId);
        assertEquals(2, buyer.getMyOrders().size());
    }

    @Test public void unreadableOrdersAreKeptApartBeforeBeingReplaced() {
        SharedPreferences prefs = context.getSharedPreferences(testPrefs, Context.MODE_PRIVATE);
        prefs.edit().putString("orders", "[{broken").commit();
        assertTrue(buyer.getOrders().isEmpty());
        assertTrue(buyer.getOrders().isEmpty()); // Reading again makes no second copy.
        assertEquals("[{broken", prefs.getString("orders_corrupt", null));
        assertFalse(prefs.contains("orders_corrupt_2"));
        buyer.addToCart(drink());
        buyer.placeOrder("");
        assertEquals(1, buyer.getOrders().size());

        prefs.edit().putString("orders", "[{other").commit();
        assertTrue(buyer.getOrders().isEmpty());
        assertEquals("[{broken", prefs.getString("orders_corrupt", null));
        assertEquals("[{other", prefs.getString("orders_corrupt_2", null));
    }

    @Test public void newStoreHasNoOrders() {
        assertTrue(buyer.getOrders().isEmpty());
        assertTrue(new LocalBuyerOrderRepository(context, testPrefs).getOrders().isEmpty());
    }
}
