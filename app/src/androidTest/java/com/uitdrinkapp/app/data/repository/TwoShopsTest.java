package com.uitdrinkapp.app.data.repository;

import com.uitdrinkapp.app.data.model.Size;
import com.uitdrinkapp.app.data.model.SugarLevel;
import com.uitdrinkapp.app.data.model.SellerVoucher;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;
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
import com.uitdrinkapp.app.data.model.PaymentMethod;
import com.uitdrinkapp.app.data.model.PaymentStatus;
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
    private CartLine drink(String productId) {
        long price = repositories.products().getProductForSeller(productId).getPriceFor(Size.S);
        return new CartLine(productId, "Trà", price, CartLine.Size.S, CartLine.Level.P50,
                CartLine.Level.P50, Collections.emptyList(), 1, price,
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

    @Test public void onlyTheShopThatGotTheOrderCanConfirmItsPayment() {
        TestTables.sitAt(context, SECOND.getCode(), "05");
        orders.addToCart(new CartLine("second_drink", "Trà", 20_000L, CartLine.Size.S, CartLine.Level.P50,
                CartLine.Level.P50, Collections.emptyList(), 1, 20_000L, Temperature.ICED));
        Order order = orders.placeOrder("", "An", PaymentMethod.CASH);
        assertFalse(orders.updatePaymentStatus(FIRST.getId(), order.orderId, PaymentStatus.PAID));
        assertFalse(orders.updatePaymentStatus("", order.orderId, PaymentStatus.PAID));
        assertEquals(PaymentStatus.UNPAID, orders.getShopOrder(SECOND.getId(), order.orderId).paymentStatus);
        assertTrue(orders.updatePaymentStatus(SECOND.getId(), order.orderId, PaymentStatus.PAID));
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

    private static CartLine secondDrink(CartLine.Size size, long sizePrice, CartLine.Level sugar,
            Temperature temperature, CartLine.Topping... toppings) {
        return new CartLine("second_drink", "Trà", 20_000L, size, sugar, CartLine.Level.P50,
                Arrays.asList(toppings), 1, sizePrice, temperature);
    }

    private void saveSecondDrink(long priceS, long priceM, List<Temperature> temperatures, List<SugarLevel> sugars) {
        Map<Size, Long> prices = new EnumMap<>(Size.class);
        prices.put(Size.S, priceS); prices.put(Size.M, priceM); prices.put(Size.L, 30_000L);
        repositories.products().saveProduct(new Product("second_drink", "Trà quán hai", priceS, "", "",
                "second_tea", prices, temperatures, sugars, true));
    }

    private void refusedWith(String reason, CartLine line) {
        IllegalStateException atCheckout = assertThrows(IllegalStateException.class, () -> orders.checkOrder(""));
        assertTrue(atCheckout.getMessage(), atCheckout.getMessage().contains(reason));
        assertThrows(IllegalStateException.class, () -> orders.placeOrder(""));
        assertThrows(IllegalStateException.class, () -> orders.addToCart(line));
        assertTrue(orders.getOrders().isEmpty());
        assertEquals("A refused order keeps the cart", 1, orders.getCart().size());
        assertEquals("The cart is never repriced", line.unitPrice(), orders.getCart().get(0).unitPrice());
    }

    @Test public void choicesTheDrinkNoLongerOffersAreRefused() {
        TestTables.sitAt(context, SECOND.getCode(), "05");
        CartLine line = secondDrink(CartLine.Size.S, 20_000L, CartLine.Level.P30, Temperature.HOT);
        orders.addToCart(line);
        orders.checkOrder("");
        saveSecondDrink(20_000L, 25_000L, Collections.singletonList(Temperature.ICED), null);
        refusedWith("Trà", line);
        saveSecondDrink(20_000L, 25_000L, null, Collections.singletonList(SugarLevel.P50));
        refusedWith("Trà", line);
        saveSecondDrink(20_000L, 25_000L, null, null);
        assertNotNull(orders.placeOrder(""));
    }

    @Test public void renamedOrDeletedToppingIsRefused() {
        TestTables.sitAt(context, SECOND.getCode(), "05");
        ProductRepository products = repositories.products();
        products.saveTopping(new Topping("jelly", "Thạch", 5_000L, true, SECOND.getId()));
        CartLine line = secondDrink(CartLine.Size.S, 20_000L, CartLine.Level.P50, Temperature.ICED,
                new CartLine.Topping("Thạch", 5_000L));
        orders.addToCart(line);
        products.saveTopping(new Topping("jelly", "Thạch dừa", 5_000L, true, SECOND.getId()));
        refusedWith("Thạch", line);
        products.deleteTopping("jelly");
        products.saveTopping(new Topping("first_jelly", "Thạch", 5_000L, true, FIRST.getId()));
        refusedWith("Thạch", line); // Only the other shop has it.
    }

    @Test public void changedPriceStopsTheCartButNotOrdersAlreadyPlaced() {
        TestTables.sitAt(context, SECOND.getCode(), "05");
        ProductRepository products = repositories.products();
        products.saveTopping(new Topping("jelly", "Thạch", 5_000L, true, SECOND.getId()));
        CartLine line = secondDrink(CartLine.Size.M, 25_000L, CartLine.Level.P50, Temperature.ICED,
                new CartLine.Topping("Thạch", 5_000L));
        orders.addToCart(line);
        Order placed = orders.placeOrder("");
        orders.clearCart();
        orders.updateStatus(SECOND.getId(), placed.orderId, OrderStatus.CANCELLED);

        LocalBuyerOrderRepository placedStore = orders;
        orders = new LocalBuyerOrderRepository(context, testPrefs + "_new");
        try {
            orders.addToCart(line);
            saveSecondDrink(22_000L, 25_000L, null, null);
            orders.checkOrder(""); // Another size changed, not the chosen one.
            saveSecondDrink(22_000L, 27_000L, null, null);
            refusedWith("Giá món Trà", line);
            saveSecondDrink(22_000L, 25_000L, null, null);
            products.saveTopping(new Topping("jelly", "Thạch", 6_000L, true, SECOND.getId()));
            refusedWith("Giá món Trà", line);
        } finally {
            context.getSharedPreferences(testPrefs + "_new", Context.MODE_PRIVATE).edit().clear().commit();
            orders = placedStore;
        }
        assertEquals(30_000L, orders.getOrder(placed.orderId).totalAmount());
        assertEquals(30_000L, orders.getOrder(placed.orderId).items.get(0).unitPrice());
    }

    private SellerVoucher saveVoucher(Shop shop, String id, String code) {
        return repositories.sellerVouchers().save(shop.getId(), id, code, "Giảm tiền", "5000",
                "", "", "", "", "", true);
    }

    private static final String CONTACT_SHOP = "liên hệ quán";

    private Order orderAfterQr(String code, long shownTotal) {
        return orders.placeOrderWithDetails(code, "An", PaymentMethod.EWALLET, null, "", "", shownTotal);
    }

    /** Refused before the QR, when paying cash and after the QR; the cart stays as it was. */
    private void voucherRefused(String reason) {
        IllegalStateException beforeQr = assertThrows(IllegalStateException.class, () -> orders.checkOrder("SALE"));
        assertTrue(beforeQr.getMessage(), beforeQr.getMessage().contains(reason));
        assertFalse(beforeQr.getMessage().contains(CONTACT_SHOP));
        IllegalStateException cash = assertThrows(IllegalStateException.class, () -> orders.placeOrder("SALE"));
        assertEquals(beforeQr.getMessage(), cash.getMessage());
        IllegalStateException afterQr = assertThrows(IllegalStateException.class, () -> orderAfterQr("SALE", 15_000L));
        assertTrue(afterQr.getMessage(), afterQr.getMessage().contains(reason));
        assertTrue(afterQr.getMessage(), afterQr.getMessage().contains(CONTACT_SHOP));
        assertTrue(orders.getOrders().isEmpty());
        assertEquals("A refused order keeps the cart", 1, orders.getCart().size());
    }

    private void saveSale(String id, String value, String minimum, String expiry, boolean active) {
        repositories.sellerVouchers().save(SECOND.getId(), id, "SALE", "Giảm tiền", value, minimum,
                "", "", expiry, "", active);
    }

    @Test public void voucherThatStoppedApplyingRefusesTheOrder() {
        TestTables.sitAt(context, SECOND.getCode(), "05");
        orders.addToCart(drink("second_drink"));
        String id = saveVoucher(SECOND, "", "SALE").id;
        assertEquals(15_000L, orders.checkOrder("SALE"));

        saveSale(id, "5000", "", "01/01/2020", true);
        voucherRefused("hết hạn");
        saveSale(id, "5000", "", "", false);
        voucherRefused("tắt");
        saveSale(id, "5000", "20001", "", true);
        voucherRefused("đơn từ 20.001đ");
        repositories.sellerVouchers().delete(id);
        voucherRefused("không có voucher");
        saveVoucher(FIRST, "", "SALE");
        voucherRefused("không có voucher"); // Only the other shop has it.

        Order placed = orders.placeOrder(""); // The buyer dropped the voucher.
        assertEquals("", placed.voucherCode);
        assertEquals(20_000L, placed.totalAmount());
    }

    @Test public void orderIsRefusedWhenTheTotalIsNotTheOneOnTheQr() {
        TestTables.sitAt(context, SECOND.getCode(), "05");
        orders.addToCart(drink("second_drink"));
        String id = saveVoucher(SECOND, "", "SALE").id;
        long shown = orders.checkOrder("SALE");
        saveSale(id, "3000", "", "", true);
        IllegalStateException changed = assertThrows(IllegalStateException.class, () -> orderAfterQr("SALE", shown));
        assertTrue(changed.getMessage(), changed.getMessage().contains("15.000đ"));
        assertTrue(changed.getMessage(), changed.getMessage().contains("17.000đ"));
        assertTrue(changed.getMessage(), changed.getMessage().contains(CONTACT_SHOP));
        assertTrue(orders.getOrders().isEmpty());
        assertEquals(1, orders.getCart().size());

        Order placed = orderAfterQr("SALE", orders.checkOrder("SALE"));
        assertEquals("SALE", placed.voucherCode);
        assertEquals(3_000L, placed.discount);
        assertEquals(17_000L, placed.totalAmount());
    }

    @Test public void voucherCodeIsUniqueWithinAShop() {
        SellerVoucher sale = saveVoucher(FIRST, "", " SALE ");
        assertEquals("SALE", sale.code);
        assertThrows(IllegalArgumentException.class, () -> saveVoucher(FIRST, "", "sale"));
        assertEquals(1, repositories.sellerVouchers().getAll(FIRST.getId()).size());
        saveVoucher(SECOND, "", "SALE"); // Another shop may use the same code.
        saveVoucher(FIRST, sale.id, "sale"); // Editing without changing the code.
        SellerVoucher other = saveVoucher(FIRST, "", "OTHER");
        assertThrows(IllegalArgumentException.class, () -> saveVoucher(FIRST, other.id, "Sale"));
        assertEquals("OTHER", repositories.sellerVouchers().getById(other.id).code);
    }

    @Test public void duplicateVouchersSavedEarlierStayAndCanBeEdited() throws Exception {
        JSONArray saved = new JSONArray();
        for (String id : new String[] {"a", "b"}) saved.put(new JSONObject().put("id", id)
                .put("shopId", FIRST.getId()).put("code", "SALE").put("type", "Giảm tiền").put("value", "5000"));
        context.getSharedPreferences("seller_voucher_store_v2", Context.MODE_PRIVATE).edit()
                .putString("vouchers", saved.toString()).commit();
        saveVoucher(FIRST, "b", "SALE");
        assertEquals(2, repositories.sellerVouchers().getAll(FIRST.getId()).size());
        saveVoucher(FIRST, "b", "SALE2");
        assertThrows(IllegalArgumentException.class, () -> saveVoucher(FIRST, "b", "SALE"));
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
