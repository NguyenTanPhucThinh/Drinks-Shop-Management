package com.uitdrinkapp.app.domain;

import com.uitdrinkapp.app.data.model.OrderStatus;

/** Seller flow PENDING, PREPARING, COMPLETED; ACCEPTED/READY only keep older orders moving. */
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
