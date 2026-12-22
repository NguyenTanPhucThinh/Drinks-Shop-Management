package com.uitdrinkapp.app.data.repository;

import com.uitdrinkapp.app.data.model.CartLine;
import com.uitdrinkapp.app.data.model.FulfillmentMethod;
import com.uitdrinkapp.app.data.model.Order;
import com.uitdrinkapp.app.data.model.PaymentMethod;
import com.uitdrinkapp.app.data.model.PaymentQrProvider;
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
    /**
     * The total to pay. Throws IllegalStateException, with the reason to show, when the cart
     * cannot be ordered as it is or the chosen voucher gives it no discount.
     */
    long checkOrder(String voucherCode);
    Order placeOrder(String voucherCode);
    /** Places an order with the authenticated Buyer and selected Checkout payment method. */
    Order placeOrder(String voucherCode, String customerName, PaymentMethod paymentMethod);
    /** The whole order has one pickup method. */
    Order placeOrderWithDetails(String voucherCode, String customerName, PaymentMethod paymentMethod,
                                FulfillmentMethod fulfillmentMethod, String customerPhone, String note);
    /** Same, after the buyer was shown a QR for {@code shownTotal}: refused when the total is no longer that. */
    Order placeOrderWithDetails(String voucherCode, String customerName, PaymentMethod paymentMethod,
                                FulfillmentMethod fulfillmentMethod, String customerPhone, String note,
                                Long shownTotal);
    /** Same, naming the wallet whose QR was shown (EWALLET only); orders on the device do not keep it. */
    default Order placeOrderWithDetails(String voucherCode, String customerName, PaymentMethod paymentMethod,
                                        FulfillmentMethod fulfillmentMethod, String customerPhone, String note,
                                        Long shownTotal, PaymentQrProvider provider) {
        return placeOrderWithDetails(voucherCode, customerName, paymentMethod, fulfillmentMethod,
                customerPhone, note, shownTotal);
    }
    boolean cancelOrder(String orderId);
    void submitReview(Review review);
}
