package com.uitdrinkapp.app.data.repository;

import android.content.Context;
import android.content.SharedPreferences;
import com.uitdrinkapp.app.data.model.CartLine;
import com.uitdrinkapp.app.data.model.Order;
import com.uitdrinkapp.app.data.model.OrderItem;
import com.uitdrinkapp.app.data.model.OrderStatus;
import com.uitdrinkapp.app.data.model.PaymentMethod;
import com.uitdrinkapp.app.data.model.Temperature;
import com.uitdrinkapp.app.data.model.Review;
import com.uitdrinkapp.app.data.model.ShopSession;
import com.uitdrinkapp.app.data.model.Product;
import com.uitdrinkapp.app.data.model.Notification;
import com.uitdrinkapp.app.data.model.User;
import com.uitdrinkapp.app.domain.NotificationEvents;
import com.uitdrinkapp.app.domain.OrderTransitions;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/** Fake Repository có lưu SharedPreferences để cả 5 màn hình nhìn cùng dữ liệu sau khi điều hướng. */
public final class LocalBuyerOrderRepository implements BuyerOrderRepository {
    private static final String PREFS = "thien_demo_order_store_v1";
    private static final String KEY_CART = "cart";
    private static final String KEY_ORDERS = "orders";
    private static final String KEY_REVIEWS = "reviews";
    private static final String KEY_BUYERS = "order_buyers";
    private static LocalBuyerOrderRepository instance;
    private final SharedPreferences prefs;
    private final ShopSessionRepository sessions;
    private final Context applicationContext;
    final NotificationRepository notifications;

    private LocalBuyerOrderRepository(Context context) {
        this(context, PREFS, RepositoryProvider.get(context).notifications());
    }

    /** Package-private constructor for isolated Android instrumentation tests. */
    LocalBuyerOrderRepository(Context context, String prefsName) {
        // Tests keep their notifications in their own store too.
        this(context, prefsName,
                new FakeNotificationRepository(context, prefsName, Collections::emptyList));
    }
    private LocalBuyerOrderRepository(Context context, String prefsName,
            NotificationRepository notifications) {
        this.notifications = notifications;
        applicationContext = context.getApplicationContext();
        prefs = context.getSharedPreferences(prefsName, Context.MODE_PRIVATE);
        sessions = RepositoryProvider.get(context).sessions();
    }
    public static synchronized LocalBuyerOrderRepository getInstance(Context context) {
        if (instance == null) instance = new LocalBuyerOrderRepository(context.getApplicationContext());
        return instance;
    }

    private JSONArray load(String key) {
        try { return new JSONArray(prefs.getString(key, "[]")); }
        catch (JSONException e) { return new JSONArray(); }
    }
    private void save(String key, JSONArray value) { prefs.edit().putString(key, value.toString()).apply(); }
    private void saveCart(List<CartLine> items) {
        JSONArray a = new JSONArray();
        for (CartLine line : items) try { a.put(line.toJson()); } catch (JSONException ignored) { }
        save(KEY_CART, a);
    }
    private void saveOrders(List<Order> orders) {
        JSONArray a = new JSONArray();
        for (Order order : orders) try { a.put(order.toJson()); } catch (JSONException ignored) { }
        save(KEY_ORDERS, a);
    }

    private static List<OrderItem> snapshotOrderItems(List<CartLine> cart) {
        List<OrderItem> items = new ArrayList<>();
        for (CartLine line : cart) {
            List<OrderItem.Topping> toppings = new ArrayList<>();
            for (CartLine.Topping topping : line.toppings) {
                toppings.add(new OrderItem.Topping(topping.name, topping.price));
            }
            items.add(new OrderItem(line.lineId, line.productId, line.productName, line.basePrice,
                    line.size.name(), line.sugar.percent, line.ice.percent, toppings,
                    line.quantity, line.unitPrice(), line.temperature, line.fulfillmentMethod));
        }
        return items;
    }

    private String currentTableNumber() {
        ShopSession session = sessions.getSession();
        return session == null ? "" : session.getTableNumber();
    }

    private JSONObject buyers() {
        try { return new JSONObject(prefs.getString(KEY_BUYERS, "{}")); }
        catch (JSONException e) { return new JSONObject(); }
    }
    // shortcut: kept beside the orders; move to Order.buyerId when orders move to Firebase.
    private void rememberBuyer(String orderId) {
        User buyer = RepositoryProvider.get(applicationContext).auth().getCurrentUser();
        if (buyer == null) return;
        try {
            prefs.edit().putString(KEY_BUYERS, buyers().put(orderId, buyer.id).toString()).apply();
        } catch (JSONException ignored) { }
    }
    /** Orders placed before buyers were recorded have nobody to tell. */
    private void notifyBuyer(String orderId, OrderStatus status) {
        String buyerId = buyers().optString(orderId);
        if (buyerId.isEmpty()) return;
        Notification notice = NotificationEvents.orderStatusChanged(orderId, status, buyerId,
                System.currentTimeMillis());
        if (notice != null) notifications.add(notice);
    }

    @Override public synchronized List<CartLine> getCart() {
        List<CartLine> lines = new ArrayList<>();
        JSONArray data = load(KEY_CART);
        for (int i = 0; i < data.length(); i++) {
            JSONObject o = data.optJSONObject(i);
            if (o != null) lines.add(CartLine.fromJson(o));
        }
        return lines;
    }
    @Override public List<CartLine> getAvailableProducts() {
        List<CartLine> result = new ArrayList<>();
        for (Product p : RepositoryProvider.get(applicationContext).products().getProducts()) {
            if (!p.isAvailable() || p.getTemperatures().isEmpty()
                    || p.getSugarLevels().isEmpty()) continue;
            CartLine.Level sugar = CartLine.Level.valueOf(p.getSugarLevels().get(0).name());
            CartLine.Level ice = (p.getTemperatures().size() == 1
                    && p.getTemperatures().get(0) == com.uitdrinkapp.app.data.model.Temperature.HOT)
                    ? CartLine.Level.P0 : CartLine.Level.P50;
            result.add(new CartLine(p.getId(), p.getName(), p.getPrice(),
                    CartLine.Size.S, sugar, ice,
                    Collections.emptyList(), 1, p.getPriceS(),
                    ice == CartLine.Level.P0 ? Temperature.HOT : Temperature.ICED,
                    null));
        }
        return result;
    }
    @Override public synchronized void clearCart() { saveCart(Collections.emptyList()); }

    @Override public synchronized void addToCart(CartLine line) {
        validateCurrentProduct(line);
        List<CartLine> cart = getCart();
        for (CartLine existing : cart) {
            if (existing.sameConfiguration(line)) {
                existing.quantity += line.quantity;
                saveCart(cart); return;
            }
        }
        cart.add(line.copy()); saveCart(cart);
    }
    /** A new cart snapshot must still be sellable; legacy imported/demo lines remain readable. */
    private void validateCurrentProduct(CartLine line) {
        if (line == null) throw new IllegalArgumentException("Thiếu sản phẩm");
        if (!line.hasSizePriceSnapshot()) return;
        Product product = RepositoryProvider.get(applicationContext).products()
                .getProductForSeller(line.productId);
        if (product == null || !product.isVisible() || !product.isAvailable()
                || product.getTemperatures().isEmpty() || product.getSugarLevels().isEmpty())
            throw new IllegalStateException("Có món đã hết hàng hoặc bị ẩn. Vui lòng xóa món đó khỏi giỏ.");
    }
    @Override public synchronized void updateQuantity(String lineId, int quantity) {
        List<CartLine> cart = getCart();
        for (int i = 0; i < cart.size(); i++) {
            if (cart.get(i).lineId.equals(lineId)) {
                if (quantity <= 0) cart.remove(i);
                else cart.get(i).quantity = Math.min(99, quantity);
                break;
            }
        }
        saveCart(cart);
    }
    @Override public synchronized void removeFromCart(String lineId) { updateQuantity(lineId, 0); }
    @Override public synchronized long getSubtotal() {
        long amount = 0L;
        for (CartLine line : getCart()) amount += line.totalPrice();
        return amount;
    }
    @Override public long calculateDiscount(String code, long subtotal) {
        return RepositoryProvider.get(applicationContext).sellerVouchers().calculateDiscount(code, subtotal);
    }
    @Override public synchronized Order placeOrder(String voucherCode) {
        return placeOrder(voucherCode, currentTableNumber(), "Khách",
                PaymentMethod.UNSPECIFIED);
    }

    @Override public synchronized Order placeOrder(String voucherCode, String customerName,
            PaymentMethod paymentMethod) {
        return placeOrder(voucherCode, currentTableNumber(), customerName, paymentMethod);
    }

    @Override public synchronized Order placeOrder(String voucherCode, String tableNumber,
            String customerName, PaymentMethod paymentMethod) {
        return placeOrderInternal(voucherCode, tableNumber, customerName, paymentMethod, "", "");
    }

    @Override public synchronized Order placeOrderWithDetails(String voucherCode, String customerName,
            PaymentMethod paymentMethod, String customerPhone, String note) {
        return placeOrderInternal(voucherCode, currentTableNumber(), customerName, paymentMethod,
                customerPhone, note);
    }

    private Order placeOrderInternal(String voucherCode, String tableNumber, String customerName,
            PaymentMethod paymentMethod, String customerPhone, String note) {
        List<CartLine> cart = getCart();
        if (cart.isEmpty()) throw new IllegalStateException("Giỏ hàng đang trống");
        for (CartLine line : cart) validateCurrentProduct(line);
        long subtotal = getSubtotal();
        long discount = calculateDiscount(voucherCode, subtotal);
        String id = "DH" + UUID.randomUUID().toString().replace("-", "").substring(0, 8).toUpperCase(Locale.ROOT);
        Order order = new Order(id, System.currentTimeMillis(), tableNumber,
                snapshotOrderItems(cart), subtotal, discount,
                voucherCode == null ? "" : voucherCode, OrderStatus.PENDING,
                customerName, paymentMethod, true, customerPhone, note);
        List<Order> orders = getOrders();
        orders.add(0, order);
        saveOrders(orders);
        saveCart(Collections.emptyList());
        rememberBuyer(order.orderId);
        notifications.add(NotificationEvents.orderPlaced(order,
                FakeNotificationRepository.DEMO_SELLER_ID, order.createdAt));
        return order;
    }
    @Override public synchronized List<Order> getOrders() {
        List<Order> orders = new ArrayList<>();
        JSONArray data = load(KEY_ORDERS);
        for (int i = 0; i < data.length(); i++) {
            JSONObject o = data.optJSONObject(i);
            if (o != null) orders.add(Order.fromJson(o));
        }
        return orders;
    }
    @Override public synchronized Order getOrder(String orderId) {
        for (Order order : getOrders()) if (order.orderId.equals(orderId)) return order;
        return null;
    }
    @Override public synchronized boolean cancelOrder(String orderId) {
        List<Order> orders = getOrders();
        for (Order order : orders) if (order.orderId.equals(orderId)) {
            if (!OrderTransitions.canBuyerCancel(order.status)) return false;
            order.status = OrderStatus.CANCELLED; saveOrders(orders);
            notifications.add(NotificationEvents.orderCancelledByBuyer(order,
                    FakeNotificationRepository.DEMO_SELLER_ID, System.currentTimeMillis()));
            return true;
        }
        return false;
    }
    @Override public synchronized boolean simulateComplete(String orderId) {
        List<Order> orders = getOrders();
        for (Order order : orders) if (order.orderId.equals(orderId)) {
            if (order.status == OrderStatus.CANCELLED || order.status == OrderStatus.REJECTED
                    || order.status == OrderStatus.COMPLETED) return false;
            order.status = OrderStatus.COMPLETED; saveOrders(orders); return true;
        }
        return false;
    }
    /** Thao tác demo độc lập: không ghi vào đơn của người bán hoặc backend. */
    @Override public synchronized boolean resetDemoOrder(String orderId) {
        if (orderId == null) return false;
        List<Order> orders = getOrders();
        for (Order order : orders) {
            if (!order.orderId.equals(orderId)) continue;
            if (!order.isDemo || order.status == OrderStatus.PENDING) return false;
            order.status = OrderStatus.PENDING;
            saveOrders(orders);
            return true;
        }
        return false;
    }
    @Override public synchronized Review getReview(String orderId) {
        if (orderId == null) return null;
        JSONArray all = load(KEY_REVIEWS);
        for (int i = 0; i < all.length(); i++) {
            JSONObject value = all.optJSONObject(i);
            if (value != null && orderId.equals(value.optString("orderId"))) {
                Review review = Review.fromJson(value);
                if (review.productName.isEmpty()) {
                    Order order = getOrder(orderId);
                    if (order != null && !order.items.isEmpty()) {
                        OrderItem item = order.items.get(0);
                        return review.withProduct(item.productId, item.productName);
                    }
                }
                return review;
            }
        }
        return null;
    }
    @Override public synchronized boolean updateStatus(String orderId, OrderStatus nextStatus) {
        if (orderId == null || nextStatus == null) return false;
        List<Order> orders = getOrders();
        for (Order order : orders) {
            if (!order.orderId.equals(orderId)) continue;
            if (order.status == OrderStatus.COMPLETED || order.status == OrderStatus.CANCELLED
                    || order.status == OrderStatus.REJECTED)
                return false;
            boolean allowed = OrderTransitions.canSellerTransition(order.status, nextStatus);
            if (!allowed) return false;
            order.status = nextStatus;
            saveOrders(orders);
            notifyBuyer(orderId, nextStatus);
            return true;
        }
        return false;
    }
    @Override public synchronized boolean hasReview(String orderId) {
        JSONArray all = load(KEY_REVIEWS);
        for (int i = 0; i < all.length(); i++) {
            JSONObject obj = all.optJSONObject(i);
            if (obj != null && orderId.equals(obj.optString("orderId"))) return true;
        }
        return false;
    }
    @Override public synchronized void submitReview(Review review) {
        Order order = getOrder(review.orderId);
        if (order == null || order.status != OrderStatus.COMPLETED)
            throw new IllegalStateException("Chỉ có thể đánh giá đơn đã hoàn thành");
        if (review.rating < 1 || review.rating > 5) throw new IllegalArgumentException("Số sao không hợp lệ");
        if (hasReview(review.orderId)) throw new IllegalStateException("Đơn này đã được đánh giá");
        JSONArray data = load(KEY_REVIEWS);
        try { data.put(review.toJson()); }
        catch (JSONException e) { throw new IllegalStateException("Không thể lưu đánh giá", e); }
        save(KEY_REVIEWS, data);
        notifications.add(NotificationEvents.reviewReceived(review,
                FakeNotificationRepository.DEMO_SELLER_ID));
        if (order.customerName.isEmpty() && !review.customerName.isEmpty()) {
            List<Order> orders = getOrders();
            for (int i = 0; i < orders.size(); i++) {
                if (orders.get(i).orderId.equals(order.orderId)) {
                    orders.set(i, order.withCustomerName(review.customerName));
                    saveOrders(orders);
                    break;
                }
            }
        }
    }
}
