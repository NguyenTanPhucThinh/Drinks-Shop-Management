package com.uitdrinkapp.app.data.repository;

import android.content.Context;
import android.content.SharedPreferences;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import com.uitdrinkapp.app.TestTables;
import com.uitdrinkapp.app.data.mock.ShopMockData;
import com.uitdrinkapp.app.data.model.CartLine;
import com.uitdrinkapp.app.data.model.Category;
import com.uitdrinkapp.app.data.model.Notification;
import com.uitdrinkapp.app.data.model.Order;
import com.uitdrinkapp.app.data.model.OrderStatus;
import com.uitdrinkapp.app.data.model.Product;
import com.uitdrinkapp.app.data.model.Review;
import com.uitdrinkapp.app.data.model.Shop;
import com.uitdrinkapp.app.data.model.Temperature;
import com.uitdrinkapp.app.data.model.Topping;
import com.uitdrinkapp.app.data.model.User;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;

/** The demo shop and the second shop side by side. Menus, tables and vouchers on the device are put back. */
@RunWith(AndroidJUnit4.class)
public final class TwoShopsTest {
    private static final Shop FIRST = ShopMockData.SHOP;
    private static final Shop SECOND = ShopMockData.SECOND_SHOP;
    /** Store name to the only keys it uses. */
    private static final Map<String, String[]> STORES = new LinkedHashMap<>();
    static {
        STORES.put("seller_product_catalog_v1", new String[] {"products", "toppings", "categories"});
        STORES.put("dining_table_store_v1", new String[] {"tables"});
        STORES.put("seller_voucher_store_v2", new String[] {"vouchers"});
    }
    private final Map<String, String> onDevice = new LinkedHashMap<>();
    private Context context;
    private RepositoryProvider repositories;
    private String testPrefs;
    private LocalBuyerOrderRepository orders;

    @Before public void setUp() {
        context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        repositories = RepositoryProvider.get(context);
        for (Map.Entry<String, String[]> store : STORES.entrySet()) {
            SharedPreferences prefs = context.getSharedPreferences(store.getKey(), Context.MODE_PRIVATE);
            for (String key : store.getValue()) onDevice.put(store.getKey() + key, prefs.getString(key, null));
            prefs.edit().clear().commit();
        }
        signIn("demo@uit.edu.vn");
        testPrefs = "two_shops_test_" + UUID.randomUUID();
        orders = new LocalBuyerOrderRepository(context, testPrefs);
        repositories.products().saveCategory(new Category("second_tea", "Trà", SECOND.getId()));
        repositories.products().saveProduct(
                new Product("second_drink", "Trà quán hai", 20_000L, "", "", "second_tea"));
    }

    @After public void tearDown() {
        repositories.auth().logout();
        for (Map.Entry<String, String[]> store : STORES.entrySet()) {
            SharedPreferences.Editor edit = context.getSharedPreferences(store.getKey(), Context.MODE_PRIVATE).edit();
            for (String key : store.getValue()) edit.putString(key, onDevice.get(store.getKey() + key));
            edit.commit();
        }
        context.getSharedPreferences(testPrefs, Context.MODE_PRIVATE).edit().clear().commit();
    }

    private void signIn(String email) {
        assertNotNull("Demo login failed: " + email, repositories.auth().login(email, "123456",
                email.startsWith("seller") ? User.Role.SELLER : User.Role.BUYER));
    }

    /** Built like the product screen does, with the size price the repository checks against the menu. */
    private static CartLine drink(String productId) {
        return new CartLine(productId, "Trà", 20_000L, CartLine.Size.S, CartLine.Level.P50,
                CartLine.Level.P50, Collections.emptyList(), 1, 20_000L,
                Temperature.ICED);
    }

    private Order orderAtSecondShop() {
        orders.addToCart(drink("second_drink"));
        return orders.placeOrder("");
    }

    @Test public void sellerWorksForTheShopTheAccountOwns() {
        assertEquals("", repositories.sellerShopId()); // Signed in as a customer.
        signIn("seller@uit.edu.vn");
        assertEquals(FIRST.getId(), repositories.sellerShopId());
        signIn("seller2@uit.edu.vn");
        assertEquals(SECOND.getId(), repositories.sellerShopId());
    }

    @Test public void drinksOfAnotherShopCannotBeAddedOrOrdered() {
        TestTables.sitAt(context, FIRST.getCode(), "05");
        orders.addToCart(drink("milk_tea"));

        TestTables.sitAt(context, SECOND.getCode(), "05");
        assertThrows(IllegalStateException.class, () -> orders.addToCart(drink("milk_tea")));
        orders.addToCart(drink("second_drink"));
        assertThrows(IllegalStateException.class, () -> orders.placeOrder(""));
        assertTrue(orders.getOrders().isEmpty());
        assertEquals("A refused order keeps the cart", 2, orders.getCart().size());

        orders.removeFromCart(orders.getCart().get(0).lineId);
        Order placed = orders.placeOrder("");
        assertEquals(SECOND.getId(), placed.shopId);
        assertEquals("second_drink", placed.items.get(0).productId);
    }

    @Test public void toppingSwitchedOffCannotBeAddedOrOrdered() {
        TestTables.sitAt(context, SECOND.getCode(), "05");
        CartLine withJelly = new CartLine("second_drink", "Trà", 20_000L, CartLine.Size.S, CartLine.Level.P50,
                CartLine.Level.P50, Collections.singletonList(new CartLine.Topping("Thạch", 5_000L)), 1, 20_000L,
                Temperature.ICED);
        repositories.products().saveTopping(new Topping("first_jelly", "Thạch", 5_000L, false, FIRST.getId()));
        repositories.products().saveTopping(new Topping("jelly", "Thạch", 5_000L, true, SECOND.getId()));
        orders.addToCart(withJelly); // Only the other shop has run out.

        repositories.products().saveTopping(new Topping("jelly", "Thạch", 5_000L, false, SECOND.getId()));
        assertTrue(repositories.products().getToppings(SECOND.getId()).isEmpty());
        assertThrows(IllegalStateException.class, () -> orders.addToCart(withJelly));
        assertThrows(IllegalStateException.class, () -> orders.placeOrder(""));
        assertEquals("A refused order keeps the cart", 1, orders.getCart().size());

        repositories.products().saveTopping(new Topping("jelly", "Thạch", 5_000L, true, SECOND.getId()));
        assertNotNull(orders.placeOrder(""));
    }

    @Test public void onlyTheShopThatGotTheOrderCanOpenAndChangeIt() {
        TestTables.sitAt(context, SECOND.getCode(), "05");
        Order order = orderAtSecondShop();
        assertNull(orders.getShopOrder(FIRST.getId(), order.orderId));
        assertFalse(orders.updateStatus(FIRST.getId(), order.orderId, OrderStatus.PREPARING));
        assertFalse(orders.updateStatus("", order.orderId, OrderStatus.PREPARING));
        assertEquals(OrderStatus.PENDING, orders.getShopOrder(SECOND.getId(), order.orderId).status);
        assertTrue(orders.updateStatus(SECOND.getId(), order.orderId, OrderStatus.PREPARING));
    }

    @Test public void onlyTheOwnerOfTheShopIsNotified() {
        TestTables.sitAt(context, SECOND.getCode(), "05");
        assertTrue(orders.cancelOrder(orderAtSecondShop().orderId));
        Order done = orderAtSecondShop();
        assertTrue(orders.updateStatus(SECOND.getId(), done.orderId, OrderStatus.PREPARING));
        assertTrue(orders.updateStatus(SECOND.getId(), done.orderId, OrderStatus.COMPLETED));
        orders.submitReview(new Review(done.orderId, "Khách", 5,
                Collections.emptyList(), "", Collections.emptyList()));
        // Two orders, one cancellation and one review.
        assertEquals(4, orders.notifications.getNotifications(
                Notification.RecipientType.SELLER, SECOND.getOwnerId()).size());
        assertEquals(0, orders.notifications.getNotifications(
                Notification.RecipientType.SELLER, FIRST.getOwnerId()).size());
    }

    @Test public void vouchersWorkOnlyAtTheirShop() {
        SellerVoucherRepository vouchers = repositories.sellerVouchers();
        vouchers.save(FIRST.getId(), "", "SALE", "Giảm tiền", "5000", "", "", "", "", "", true);
        assertEquals(1, vouchers.getActive(FIRST.getId()).size());
        assertTrue(vouchers.getAll(SECOND.getId()).isEmpty());
        TestTables.sitAt(context, SECOND.getCode(), "05");
        assertEquals(0L, orders.calculateDiscount("SALE", 50_000L));
        TestTables.sitAt(context, FIRST.getCode(), "05");
        assertEquals(5_000L, orders.calculateDiscount("SALE", 50_000L));
    }
}
