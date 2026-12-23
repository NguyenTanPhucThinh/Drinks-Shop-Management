package com.uitdrinkapp.app.data.repository;

import android.content.Context;

import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;

import com.uitdrinkapp.app.data.local.AppImageStorage;
import com.uitdrinkapp.app.data.model.CartLine;
import com.uitdrinkapp.app.data.model.FulfillmentMethod;
import com.uitdrinkapp.app.data.model.Order;
import com.uitdrinkapp.app.data.model.OrderItem;
import com.uitdrinkapp.app.data.model.OrderStatus;
import com.uitdrinkapp.app.data.model.PaymentMethod;
import com.uitdrinkapp.app.data.model.PaymentQrProvider;
import com.uitdrinkapp.app.data.model.PaymentStatus;
import com.uitdrinkapp.app.data.model.Review;
import com.uitdrinkapp.app.data.model.Temperature;
import com.uitdrinkapp.app.data.model.User;
import com.uitdrinkapp.app.data.remote.SupabaseClient;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * Orders and payments on Supabase, kept in memory and reloaded by resync() whenever Realtime reports a
 * change (see SupabaseRealtime). Reads never wait for the network; writes block: call them through
 * utils.Background. Every write goes through an Edge Function (place-order, update-order, cancel-my-order),
 * which checks the same rules as OrderTransitions.
 *
 * Reviews load with their orders and are sent through submit-review. The cart and the checks before the
 * payment QR stay on the device: those calls go to LocalBuyerOrderRepository. Orders and reviews saved on
 * the device are not shown.
 */
final class SupabaseOrders implements BuyerOrderRepository {
    private static final String QUERY = "/rest/v1/Order?select=*,"
            + "OrderItem(*,OrderItemTopping(name,price,position)),Payment(status),"
            + "Review(*,ReviewTag(tag),ReviewImage(imageUrl,position))&order=createdAt.desc";
    private static final String REVIEW_BUCKET = "reviews";

    private final Context context;
    private final SupabaseClient client;
    private final Supplier<User> currentUser;
    private final MutableLiveData<Boolean> changes = new MutableLiveData<>(true);
    /** Everything this login may see: its buyer orders and, for a seller, the shop's orders. */
    private volatile List<Order> orders = Collections.emptyList();
    /** Reviews of those orders, by order id. */
    private volatile Map<String, Review> reviews = Collections.emptyMap();
    /** The last order request sent and its order id (see orderIdFor). */
    private String pendingRequest;
    private String pendingOrderId;

    SupabaseOrders(Context context, SupabaseClient client, Supplier<User> currentUser) {
        this.context = context.getApplicationContext();
        this.client = client;
        this.currentUser = currentUser;
    }

    /** Created on first use: its constructor reads RepositoryProvider, which is still being built here. */
    private LocalBuyerOrderRepository device() { return LocalBuyerOrderRepository.getInstance(context); }

    /**
     * Sending the same cart again (the answer to the last try was lost) reuses its order id, so the server
     * returns that order instead of making a second one. A changed cart gets a new id.
     * shortcut: kept in memory only, so a retry after the app was killed can still duplicate; store it with
     * the cart if that happens.
     */
    private synchronized String orderIdFor(String request) {
        if (!request.equals(pendingRequest)) {
            pendingRequest = request;
            pendingOrderId = "DH" + UUID.randomUUID().toString().replace("-", "").substring(0, 8).toUpperCase(Locale.ROOT);
        }
        return pendingOrderId;
    }

    /** Reloads every order this account sees. Blocks. */
    void resync() {
        if (currentUser.get() == null) return;
        JSONArray rows;
        try {
            rows = (JSONArray) client.rest("GET", QUERY, null);
        } catch (RuntimeException e) {
            if (!loaded) { loaded = true; changes.postValue(true); } // offline: show an empty list, not a skeleton forever
            throw e;
        }
        List<Order> result = new ArrayList<>();
        Map<String, Review> byOrder = new HashMap<>();
        for (int i = 0; i < rows.length(); i++) {
            Order order = order(rows.optJSONObject(i));
            result.add(order);
            Review review = review(rows.optJSONObject(i), order);
            if (review != null) byOrder.put(order.orderId, review);
        }
        orders = Collections.unmodifiableList(result);
        reviews = Collections.unmodifiableMap(byOrder);
        loaded = true;
        changes.postValue(true);
    }

    /** False until the first load from the server ends (even if it failed); screens show a skeleton meanwhile. */
    @Override public boolean isLoaded() { return loaded; }
    private volatile boolean loaded;

    /** Signed out: nothing of this account stays in memory. */
    void clear() {
        loaded = false;
        orders = Collections.emptyList();
        reviews = Collections.emptyMap();
        changes.postValue(true);
    }

    private static Order order(JSONObject row) {
        List<OrderItem> items = new ArrayList<>();
        JSONArray lines = row.optJSONArray("OrderItem");
        for (int i = 0; lines != null && i < lines.length(); i++) items.add(item(lines.optJSONObject(i)));
        // One payment per order: PostgREST gives an object, but accept a list too.
        JSONObject payment = row.optJSONObject("Payment");
        JSONArray payments = row.optJSONArray("Payment");
        if (payment == null && payments != null && payments.length() > 0) payment = payments.optJSONObject(0);
        return new Order(row.optString("orderId"), row.optLong("createdAt"), row.optString("tableNumber"), items,
                row.optLong("subtotal"), row.optLong("discount"), row.optString("voucherCode"),
                parse(OrderStatus.class, row.optString("status"), OrderStatus.PENDING),
                row.optString("customerName"), PaymentMethod.fromStorage(row.optString("paymentMethod")), false,
                row.optString("customerPhone"), row.optString("note"), row.optString("customerId"),
                row.optString("shopId"), parse(FulfillmentMethod.class, row.optString("fulfillmentMethod"), null),
                payment == null ? PaymentStatus.UNKNOWN
                        : parse(PaymentStatus.class, payment.optString("status"), PaymentStatus.UNKNOWN));
    }

    /** At most one review per order: PostgREST gives an object (orderId is unique), but accept a list too. */
    private static Review review(JSONObject row, Order order) {
        JSONObject value = row.optJSONObject("Review");
        JSONArray list = row.optJSONArray("Review");
        if (value == null && list != null && list.length() > 0) value = list.optJSONObject(0);
        if (value == null) return null;
        JSONArray tags = new JSONArray();
        JSONArray tagRows = value.optJSONArray("ReviewTag");
        for (int i = 0; tagRows != null && i < tagRows.length(); i++) tags.put(tagRows.optJSONObject(i).optString("tag"));
        List<JSONObject> images = new ArrayList<>();
        JSONArray imageRows = value.optJSONArray("ReviewImage");
        for (int i = 0; imageRows != null && i < imageRows.length(); i++) images.add(imageRows.optJSONObject(i));
        images.sort((a, b) -> Integer.compare(a.optInt("position"), b.optInt("position")));
        JSONArray urls = new JSONArray();
        for (JSONObject image : images) urls.put(image.optString("imageUrl"));
        try {
            return Review.fromJson(new JSONObject().put("reviewId", value.optString("reviewId"))
                    .put("orderId", order.orderId).put("customerName", order.customerName)
                    .put("rating", value.optInt("rating")).put("comment", value.optString("comment"))
                    .put("createdAt", value.optLong("createdAt")).put("tags", tags).put("imageUris", urls));
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
    }

    private static OrderItem item(JSONObject row) {
        JSONArray rows = row.optJSONArray("OrderItemTopping");
        List<JSONObject> sorted = new ArrayList<>();
        for (int i = 0; rows != null && i < rows.length(); i++) sorted.add(rows.optJSONObject(i));
        sorted.sort((a, b) -> Integer.compare(a.optInt("position"), b.optInt("position")));
        List<OrderItem.Topping> toppings = new ArrayList<>();
        for (JSONObject t : sorted) toppings.add(new OrderItem.Topping(t.optString("name"), t.optLong("price")));
        return new OrderItem(row.optString("lineId"), row.isNull("productId") ? "" : row.optString("productId"),
                row.optString("productName"), row.optLong("basePrice"), row.optString("size"),
                row.optInt("sugarPercent"), row.optInt("icePercent"), toppings, row.optInt("quantity"),
                row.optLong("unitPrice"), parse(Temperature.class, row.optString("temperature"), null));
    }

    private static <E extends Enum<E>> E parse(Class<E> type, String name, E fallback) {
        try {
            return Enum.valueOf(type, name);
        } catch (IllegalArgumentException | NullPointerException e) {
            return fallback;
        }
    }

    private String me() {
        User user = currentUser.get();
        return user == null ? "" : user.id;
    }

    private Order find(String orderId) {
        for (Order order : orders) if (order.orderId.equals(orderId)) return order;
        return null;
    }

    @Override public LiveData<Boolean> changes() { return changes; }

    // ---------------------------------------------------------------- reading

    @Override public List<Order> getMyOrders() {
        String me = me();
        List<Order> mine = new ArrayList<>();
        // The same login's seller profile also sees these rows, so keep only the signed-in profile's.
        for (Order order : orders) if (!me.isEmpty() && order.customerId.equals(me)) mine.add(order);
        return mine;
    }

    @Override public Order getMyOrder(String orderId) {
        Order order = find(orderId);
        return order != null && order.customerId.equals(me()) ? order : null;
    }

    @Override public List<Order> getShopOrders(String shopId) {
        List<Order> result = new ArrayList<>();
        for (Order order : orders) if (order.shopId.equals(shopId)) result.add(order);
        return result;
    }

    @Override public Order getShopOrder(String shopId, String orderId) {
        Order order = find(orderId);
        return order != null && order.shopId.equals(shopId) ? order : null;
    }

    // ---------------------------------------------------------------- writing (blocks)

    @Override public Order placeOrder(String voucherCode) {
        return placeOrder(voucherCode, "Khách", PaymentMethod.UNSPECIFIED);
    }

    @Override public Order placeOrder(String voucherCode, String customerName, PaymentMethod paymentMethod) {
        return placeOrderWithDetails(voucherCode, customerName, paymentMethod, null, "", "");
    }

    @Override public Order placeOrderWithDetails(String voucherCode, String customerName, PaymentMethod paymentMethod,
            FulfillmentMethod fulfillmentMethod, String customerPhone, String note) {
        return placeOrderWithDetails(voucherCode, customerName, paymentMethod, fulfillmentMethod, customerPhone,
                note, null, null);
    }

    @Override public Order placeOrderWithDetails(String voucherCode, String customerName, PaymentMethod paymentMethod,
            FulfillmentMethod fulfillmentMethod, String customerPhone, String note, Long shownTotal) {
        return placeOrderWithDetails(voucherCode, customerName, paymentMethod, fulfillmentMethod, customerPhone,
                note, shownTotal, null);
    }

    /**
     * The server prices the cart again and takes the buyer's name, phone and table from the account and
     * the sitting, so customerName and customerPhone are not sent. A refusal throws with the reason to show.
     */
    @Override public Order placeOrderWithDetails(String voucherCode, String customerName, PaymentMethod paymentMethod,
            FulfillmentMethod fulfillmentMethod, String customerPhone, String note, Long shownTotal,
            PaymentQrProvider provider) {
        JSONArray lines = new JSONArray();
        try {
            for (CartLine line : device().getCart()) {
                JSONArray toppings = new JSONArray();
                for (CartLine.Topping t : line.toppings)
                    toppings.put(new JSONObject().put("name", t.name).put("price", t.price));
                lines.put(new JSONObject().put("productId", line.productId).put("size", line.size.name())
                        .put("temperature", line.temperature == null ? "" : line.temperature.name())
                        .put("sugarPercent", line.sugar.percent).put("icePercent", line.ice.percent)
                        .put("quantity", line.quantity).put("sizePrice", line.sizePrice).put("toppings", toppings));
            }
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
        JSONObject request = SupabaseClient.object("lines", lines,
                "voucherCode", voucherCode == null ? "" : voucherCode,
                "paymentMethod", paymentMethod == null ? "" : paymentMethod.name(),
                "provider", provider == null ? null : provider.name(),
                "fulfillmentMethod", fulfillmentMethod == null ? "" : fulfillmentMethod.name(),
                "note", note == null ? "" : note, "shownTotal", shownTotal);
        JSONObject placed;
        try {
            request.put("orderId", orderIdFor(request.toString()));
            placed = (JSONObject) client.function("place-order", request);
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        } catch (SupabaseClient.Failure failure) {
            if (failure.status == 400) throw new IllegalStateException(failure.getMessage(), failure);
            throw failure;
        }
        device().clearCart();
        synchronized (this) { pendingRequest = null; }
        String orderId = placed.optString("orderId");
        resync();
        Order order = find(orderId);
        if (order == null) throw new IllegalStateException("Đơn #" + orderId + " đã gửi nhưng chưa tải được, vui lòng xem Lịch sử");
        return order;
    }

    /** False when the order cannot be cancelled any more (the shop took it). */
    @Override public boolean cancelOrder(String orderId) {
        if (getMyOrder(orderId) == null) return false;
        return call("cancel-my-order", SupabaseClient.object("orderId", orderId));
    }

    @Override public boolean updateStatus(String shopId, String orderId, OrderStatus nextStatus) {
        if (getShopOrder(shopId, orderId) == null || nextStatus == null) return false;
        return call("update-order", SupabaseClient.object("orderId", orderId, "status", nextStatus.name()));
    }

    @Override public boolean updatePaymentStatus(String shopId, String orderId, PaymentStatus nextStatus) {
        if (getShopOrder(shopId, orderId) == null || nextStatus == null) return false;
        return call("update-order", SupabaseClient.object("orderId", orderId, "paymentStatus", nextStatus.name()));
    }

    /** A refusal (the order moved on meanwhile) is false; no network still throws. */
    private boolean call(String function, JSONObject body) {
        try {
            client.function(function, body);
        } catch (SupabaseClient.Failure failure) {
            if (failure.status != 400) throw failure;
            resync();
            return false;
        }
        resync();
        return true;
    }

    // ---------------------------------------------------------------- on the device

    @Override public List<CartLine> getCart() { return device().getCart(); }
    @Override public void clearCart() { device().clearCart(); }
    @Override public void addToCart(CartLine line) { device().addToCart(line); }
    @Override public void updateQuantity(String lineId, int quantity) { device().updateQuantity(lineId, quantity); }
    @Override public void removeFromCart(String lineId) { device().removeFromCart(lineId); }
    @Override public long getSubtotal() { return device().getSubtotal(); }
    @Override public long calculateDiscount(String voucherCode, long subtotal) {
        return device().calculateDiscount(voucherCode, subtotal);
    }
    @Override public long checkOrder(String voucherCode) { return device().checkOrder(voucherCode); }

    // ---------------------------------------------------------------- reviews

    @Override public boolean hasReview(String orderId) { return reviews.containsKey(orderId); }
    @Override public Review getReview(String orderId) { return reviews.get(orderId); }

    /**
     * Blocks. Photos still on the device are shrunk and uploaded to the buyer's folder of the "reviews"
     * bucket, then submit-review saves the review and tells the shop. On a refusal or a failure the photos
     * just uploaded are removed again; once sent, the copies on the device are deleted.
     */
    @Override public void submitReview(Review review) {
        if (getMyOrder(review.orderId) == null) throw new IllegalStateException("Chỉ có thể đánh giá đơn đã hoàn thành");
        List<String> uploaded = new ArrayList<>();
        JSONArray urls = new JSONArray();
        try {
            for (String image : review.imageUris) {
                if (image.startsWith("content://") || image.startsWith("file://")) {
                    String url = client.uploadJpeg(REVIEW_BUCKET, me() + "/" + UUID.randomUUID() + ".jpg",
                            SupabaseCatalog.jpeg(context, image));
                    uploaded.add(url);
                    urls.put(url);
                } else {
                    urls.put(image);
                }
            }
            client.function("submit-review", SupabaseClient.object("orderId", review.orderId,
                    "rating", review.rating, "comment", review.comment,
                    "tags", new JSONArray(review.tags), "imageUrls", urls));
        } catch (RuntimeException e) {
            for (String url : uploaded) dropUpload(url);
            if (e instanceof SupabaseClient.Failure && ((SupabaseClient.Failure) e).status == 400)
                throw new IllegalStateException(e.getMessage(), e);
            throw e;
        }
        for (String image : review.imageUris) AppImageStorage.deleteInternalFileIfManaged(context, image);
        resync();
    }

    /** Best effort: a photo that stays behind only takes space in the bucket. */
    private void dropUpload(String url) {
        String prefix = client.publicUrl(REVIEW_BUCKET, "");
        if (!url.startsWith(prefix)) return;
        try {
            client.deleteObject(REVIEW_BUCKET, url.substring(prefix.length()));
        } catch (SupabaseClient.Failure ignored) {
            // shortcut: a photo whose delete failed stays in the bucket; clean the bucket by hand if it grows.
        }
    }
}
