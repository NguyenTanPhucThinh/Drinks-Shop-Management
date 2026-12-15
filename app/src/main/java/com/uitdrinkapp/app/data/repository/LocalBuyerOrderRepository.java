package com.uitdrinkapp.app.data.repository;

import android.content.Context;
import android.content.SharedPreferences;
import com.uitdrinkapp.app.data.mock.ShopMockData;
import com.uitdrinkapp.app.data.model.CartLine;
import com.uitdrinkapp.app.data.model.Order;
import com.uitdrinkapp.app.data.model.OrderItem;
import com.uitdrinkapp.app.data.model.OrderStatus;
import com.uitdrinkapp.app.data.model.PaymentMethod;
import com.uitdrinkapp.app.data.model.Review;
import com.uitdrinkapp.app.data.model.Shop;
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
import java.util.function.Function;

/** Fake Repository có lưu SharedPreferences để cả 5 màn hình nhìn cùng dữ liệu sau khi điều hướng. */
public final class LocalBuyerOrderRepository implements BuyerOrderRepository {
    private static final String PREFS = "thien_demo_order_store_v1";
    private static final String KEY_CART_PREFIX = "cart_";
    private static final String KEY_ORDERS = "orders";
    private static final String KEY_REVIEWS = "reviews";
    /** Read only: buyers of orders saved before Order.customerId existed. */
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
                new FakeNotificationRepository(context, prefsName,
                        (recipientType, recipientId) -> Collections.emptyList()));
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
        save(cartKey(), a);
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

    private String currentUserId() {
        User user = RepositoryProvider.get(applicationContext).auth().getCurrentUser();
        return user == null ? "" : user.id;
    }
    private String cartKey() { return KEY_CART_PREFIX + currentUserId(); }

    private JSONObject buyers() {
        try { return new JSONObject(prefs.getString(KEY_BUYERS, "{}")); }
        catch (JSONException e) { return new JSONObject(); }
    }
    /** Tells the owner of the shop that received the order. */
    private void notifyOwner(Order order, Function<String, Notification> notice) {
        Shop shop = RepositoryProvider.get(applicationContext).shops().findById(order.shopId);
        if (shop != null) notifications.add(notice.apply(shop.getOwnerId()));
    }
    /** Orders placed before buyers were recorded have nobody to tell. */
    private void notifyBuyer(Order order) {
        if (order.customerId.isEmpty()) return;
        Notification notice = NotificationEvents.orderStatusChanged(order.orderId, order.status,
                order.customerId, System.currentTimeMillis());
        if (notice != null) notifications.add(notice);
    }

    @Override public synchronized List<CartLine> getCart() {
        List<CartLine> lines = new ArrayList<>();
        JSONArray data = load(cartKey());
        for (int i = 0; i < data.length(); i++) {
            JSONObject o = data.optJSONObject(i);
            if (o != null) lines.add(CartLine.fromJson(o));
        }
        return lines;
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
        ProductRepository products = RepositoryProvider.get(applicationContext).products();
        Product product = products.getProductForSeller(line.productId);
        if (product == null || !product.isVisible() || !product.isAvailable()
                || product.getTemperatures().isEmpty() || product.getSugarLevels().isEmpty())
            throw new IllegalStateException("Có món đã hết hàng hoặc bị ẩn. Vui lòng xóa món đó khỏi giỏ.");
        // The cart follows the account, so it can still hold drinks of the shop visited before.
        ShopSession session = sessions.getSession();
        if (session != null && !session.getShopId().equals(products.getShopId(product)))
            throw new IllegalStateException("Giỏ có món của quán khác. Vui lòng xóa món đó khỏi giỏ.");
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
        ShopSession session = sessions.getSession();
        return session == null ? 0L : RepositoryProvider.get(applicationContext).sellerVouchers()
                .calculateDiscount(session.getShopId(), code, subtotal);
    }
    @Override public synchronized Order placeOrder(String voucherCode) {
        return placeOrder(voucherCode, "Khách", PaymentMethod.UNSPECIFIED);
    }

    @Override public synchronized Order placeOrder(String voucherCode, String customerName,
            PaymentMethod paymentMethod) {
        return placeOrderWithDetails(voucherCode, customerName, paymentMethod, "", "");
    }

    @Override public synchronized Order placeOrderWithDetails(String voucherCode, String customerName,
            PaymentMethod paymentMethod, String customerPhone, String note) {
        String customerId = currentUserId();
        if (customerId.isEmpty()) throw new IllegalStateException("Vui lòng đăng nhập để đặt món");
        ShopSession session = sessions.getSession();
        if (session == null)
            throw new IllegalStateException("Vui lòng quét QR bàn trước khi đặt món");
        List<CartLine> cart = getCart();
        if (cart.isEmpty()) throw new IllegalStateException("Giỏ hàng đang trống");
        for (CartLine line : cart) validateCurrentProduct(line);
        long subtotal = getSubtotal();
        long discount = calculateDiscount(voucherCode, subtotal);
        String id = "DH" + UUID.randomUUID().toString().replace("-", "").substring(0, 8).toUpperCase(Locale.ROOT);
        Order order = new Order(id, System.currentTimeMillis(), session.getTableNumber(),
                snapshotOrderItems(cart), subtotal, discount,
                voucherCode == null ? "" : voucherCode, OrderStatus.PENDING,
                customerName, paymentMethod, true, customerPhone, note, customerId,
                session.getShopId());
        List<Order> orders = getOrders();
        orders.add(0, order);
        saveOrders(orders);
        saveCart(Collections.emptyList());
        notifyOwner(order, ownerId -> NotificationEvents.orderPlaced(order, ownerId, order.createdAt));
        return order;
    }
    @Override public synchronized List<Order> getShopOrders(String shopId) {
        List<Order> result = new ArrayList<>();
        for (Order order : getOrders()) if (order.shopId.equals(shopId)) result.add(order);
        return result;
    }
    /** Every order on this device, of any shop and buyer. */
    synchronized List<Order> getOrders() {
        List<Order> orders = new ArrayList<>();
        JSONArray data = load(KEY_ORDERS);
        JSONObject oldBuyers = buyers();
        for (int i = 0; i < data.length(); i++) {
            JSONObject o = data.optJSONObject(i);
            if (o == null) continue;
            Order order = Order.fromJson(o);
            if (order.customerId.isEmpty())
                order = order.withCustomerId(oldBuyers.optString(order.orderId));
            // Orders saved before shopId existed: this was the only shop then.
            if (order.shopId.isEmpty()) order = order.withShopId(ShopMockData.SHOP.getId());
            orders.add(order);
        }
        return orders;
    }
    @Override public synchronized List<Order> getMyOrders() {
        String userId = currentUserId();
        List<Order> mine = new ArrayList<>();
        if (userId.isEmpty()) return mine;
        for (Order order : getOrders()) if (order.customerId.equals(userId)) mine.add(order);
        return mine;
    }
    @Override public synchronized Order getMyOrder(String orderId) {
        for (Order order : getMyOrders()) if (order.orderId.equals(orderId)) return order;
        return null;
    }
    @Override public synchronized Order getShopOrder(String shopId, String orderId) {
        for (Order order : getShopOrders(shopId)) if (order.orderId.equals(orderId)) return order;
        return null;
    }
    /** Any order on this device, whichever shop and buyer it has. */
    synchronized Order getOrder(String orderId) {
        for (Order order : getOrders()) if (order.orderId.equals(orderId)) return order;
        return null;
    }
    @Override public synchronized boolean cancelOrder(String orderId) {
        if (getMyOrder(orderId) == null) return false;
        List<Order> orders = getOrders();
        for (Order order : orders) if (order.orderId.equals(orderId)) {
            if (!OrderTransitions.canBuyerCancel(order.status)) return false;
            order.status = OrderStatus.CANCELLED; saveOrders(orders);
            notifyOwner(order, ownerId -> NotificationEvents.orderCancelledByBuyer(order,
                    ownerId, System.currentTimeMillis()));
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
    @Override public synchronized boolean updateStatus(String shopId, String orderId, OrderStatus nextStatus) {
        if (orderId == null || nextStatus == null) return false;
        List<Order> orders = getOrders();
        for (Order order : orders) {
            if (!order.orderId.equals(orderId) || !order.shopId.equals(shopId)) continue;
            if (order.status == OrderStatus.COMPLETED || order.status == OrderStatus.CANCELLED
                    || order.status == OrderStatus.REJECTED)
                return false;
            boolean allowed = OrderTransitions.canSellerTransition(order.status, nextStatus);
            if (!allowed) return false;
            order.status = nextStatus;
            saveOrders(orders);
            notifyBuyer(order);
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
        Order order = getMyOrder(review.orderId);
        if (order == null || order.status != OrderStatus.COMPLETED)
            throw new IllegalStateException("Chỉ có thể đánh giá đơn đã hoàn thành");
        if (review.rating < 1 || review.rating > 5) throw new IllegalArgumentException("Số sao không hợp lệ");
        if (hasReview(review.orderId)) throw new IllegalStateException("Đơn này đã được đánh giá");
        JSONArray data = load(KEY_REVIEWS);
        try { data.put(review.toJson()); }
        catch (JSONException e) { throw new IllegalStateException("Không thể lưu đánh giá", e); }
        save(KEY_REVIEWS, data);
        notifyOwner(order, ownerId -> NotificationEvents.reviewReceived(review, ownerId));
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
