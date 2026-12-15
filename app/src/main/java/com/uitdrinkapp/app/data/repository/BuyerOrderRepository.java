package com.uitdrinkapp.app.data.repository;

import com.uitdrinkapp.app.data.model.CartLine;
import com.uitdrinkapp.app.data.model.Order;
import com.uitdrinkapp.app.data.model.PaymentMethod;
import com.uitdrinkapp.app.data.model.Review;
import java.util.List;

/** Giỏ hàng và đơn hàng phía người mua. */
public interface BuyerOrderRepository extends OrderRepository {
    /** Orders placed by the signed-in account; empty when signed out. */
    List<Order> getMyOrders();
    /** Null when the order does not exist or belongs to another account. */
    Order getMyOrder(String orderId);
    /** Each account has its own cart. */
    List<CartLine> getCart();
    void clearCart();
    void addToCart(CartLine line);
    void updateQuantity(String lineId, int quantity);
    void removeFromCart(String lineId);
    long getSubtotal();
    long calculateDiscount(String voucherCode, long subtotal);
    Order placeOrder(String voucherCode);
    /** Places an order with the authenticated Buyer and selected Checkout payment method. */
    Order placeOrder(String voucherCode, String customerName, PaymentMethod paymentMethod);
    /** Optional Task 03 metadata; legacy implementations still compile. */
    default Order placeOrderWithDetails(String voucherCode, String customerName,
                                        PaymentMethod paymentMethod, String customerPhone, String note) {
        if ((customerPhone != null && !customerPhone.trim().isEmpty())
                || (note != null && !note.trim().isEmpty())) {
            throw new IllegalStateException("Order metadata is not supported by this repository");
        }
        return placeOrder(voucherCode, customerName, paymentMethod);
    }
    boolean cancelOrder(String orderId);
    boolean simulateComplete(String orderId);
    /** Chỉ repository demo được phép đặt lại trạng thái; remote mặc định không hỗ trợ. */
    default boolean resetDemoOrder(String orderId) { return false; }
    void submitReview(Review review);
}
