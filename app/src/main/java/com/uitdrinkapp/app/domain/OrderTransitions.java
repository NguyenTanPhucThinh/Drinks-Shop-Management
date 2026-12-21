package com.uitdrinkapp.app.domain;

import com.uitdrinkapp.app.data.model.Order;
import com.uitdrinkapp.app.data.model.OrderStatus;
import com.uitdrinkapp.app.data.model.PaymentMethod;
import com.uitdrinkapp.app.data.model.PaymentStatus;

/**
 * Seller flow PENDING, PREPARING, COMPLETED; ACCEPTED/READY only keep older orders moving.
 * Payment moves on its own: UNPAID, PAID, then REFUNDED for a cancelled order.
 */
public final class OrderTransitions {
    private OrderTransitions() { }

    public static boolean canBuyerCancel(OrderStatus current) {
        return current == OrderStatus.PENDING;
    }

    /** Nobody has started making it yet. */
    public static boolean isWaiting(OrderStatus status) {
        return status == OrderStatus.PENDING || status == OrderStatus.ACCEPTED;
    }

    public static boolean isUnfinished(OrderStatus status) {
        return isWaiting(status) || status == OrderStatus.PREPARING || status == OrderStatus.READY;
    }

    public static boolean isCancelled(OrderStatus status) {
        return status == OrderStatus.CANCELLED || status == OrderStatus.REJECTED;
    }

    /** A new order waits for the money; one without a known method is never guessed. */
    public static PaymentStatus initialPayment(PaymentMethod method) {
        return method == null || method == PaymentMethod.UNSPECIFIED
                ? PaymentStatus.UNKNOWN : PaymentStatus.UNPAID;
    }

    /** The buyer may have paid already: by wallet or transfer before the seller looked, or confirmed. */
    public static boolean mayHavePaid(Order order) {
        return order.paymentStatus == PaymentStatus.PAID
                || order.paymentMethod == PaymentMethod.EWALLET
                || order.paymentMethod == PaymentMethod.TRANSFER;
    }

    /** The only payment step the seller can take now, or null. */
    public static PaymentStatus nextPayment(Order order) {
        boolean cancelled = isCancelled(order.status);
        if (order.paymentStatus == PaymentStatus.UNPAID
                && (isUnfinished(order.status) || cancelled && mayHavePaid(order)))
            return PaymentStatus.PAID;
        return order.paymentStatus == PaymentStatus.PAID && cancelled ? PaymentStatus.REFUNDED : null;
    }

    /** The status rule below, plus: an unpaid order cannot be completed. */
    public static boolean canSellerTransition(Order order, OrderStatus next) {
        return canSellerTransition(order.status, next)
                && (next != OrderStatus.COMPLETED || order.paymentStatus != PaymentStatus.UNPAID);
    }

    public static boolean canSellerTransition(OrderStatus current, OrderStatus next) {
        if (current == null || next == null || current == next) return false;
        switch (current) {
            case PENDING:
                return next == OrderStatus.PREPARING || next == OrderStatus.CANCELLED
                        || next == OrderStatus.ACCEPTED || next == OrderStatus.REJECTED;
            case PREPARING:
                // Seller may cancel while preparing.
                return next == OrderStatus.COMPLETED || next == OrderStatus.CANCELLED;
            case ACCEPTED:
                return next == OrderStatus.PREPARING;
            case READY:
                return next == OrderStatus.COMPLETED;
            default:
                return false;
        }
    }
}
