package com.uitdrinkapp.app.data.model;

/** Set by hand by the seller; separate from the order status. UNKNOWN is an order saved before this existed. */
public enum PaymentStatus {
    UNKNOWN, UNPAID, PAID, REFUNDED
}
