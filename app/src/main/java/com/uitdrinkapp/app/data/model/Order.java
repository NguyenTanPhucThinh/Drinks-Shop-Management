package com.uitdrinkapp.app.data.model;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public final class Order {
    public final String orderId;
    public final long createdAt;
    public final String tableNumber;
    /** Shop that received the order. */
    public final String shopId;
    /** Account that placed the order; empty for old orders whose buyer was never recorded. */
    public final String customerId;
    public final String customerName;
    public final String customerPhone;
    public final String note;
    public final PaymentMethod paymentMethod;
    /** How the whole order is picked up; null for old orders, which kept it on each item. */
    public final FulfillmentMethod fulfillmentMethod;
    public final List<OrderItem> items;
    public final long subtotal;
    public final long discount;
    public final String voucherCode;
    public OrderStatus status;
    public PaymentStatus paymentStatus;

    public Order(String orderId, long createdAt, String tableNumber, List<OrderItem> items,
                 long subtotal, long discount, String voucherCode, OrderStatus status) {
        this(orderId, createdAt, tableNumber, items, subtotal, discount, voucherCode, status,
                "Khách", PaymentMethod.UNSPECIFIED);
    }

    public Order(String orderId, long createdAt, String tableNumber, List<OrderItem> items,
                 long subtotal, long discount, String voucherCode, OrderStatus status,
                 String customerName) {
        this(orderId, createdAt, tableNumber, items, subtotal, discount, voucherCode, status,
                customerName, PaymentMethod.UNSPECIFIED);
    }

    public Order(String orderId, long createdAt, String tableNumber, List<OrderItem> items,
                 long subtotal, long discount, String voucherCode, OrderStatus status,
                 String customerName, PaymentMethod paymentMethod) {
        this(orderId, createdAt, tableNumber, items, subtotal, discount, voucherCode, status,
                customerName, paymentMethod, "", "");
    }

    public Order(String orderId, long createdAt, String tableNumber, List<OrderItem> items,
                 long subtotal, long discount, String voucherCode, OrderStatus status,
                 String customerName, PaymentMethod paymentMethod,
                 String customerPhone, String note) {
        this(orderId, createdAt, tableNumber, items, subtotal, discount, voucherCode, status,
                customerName, paymentMethod, customerPhone, note, "", "", null, PaymentStatus.UNKNOWN);
    }

    public Order(String orderId, long createdAt, String tableNumber, List<OrderItem> items,
                 long subtotal, long discount, String voucherCode, OrderStatus status,
                 String customerName, PaymentMethod paymentMethod,
                 String customerPhone, String note, String customerId, String shopId,
                 FulfillmentMethod fulfillmentMethod, PaymentStatus paymentStatus) {
        this.orderId = orderId == null ? "" : orderId;
        this.createdAt = createdAt;
        this.tableNumber = tableNumber == null ? "" : tableNumber;
        this.shopId = shopId == null ? "" : shopId;
        this.customerId = customerId == null ? "" : customerId;
        this.customerName = customerName == null || customerName.trim().isEmpty()
                ? "Khách" : customerName;
        this.customerPhone = customerPhone == null ? "" : customerPhone.trim();
        this.note = note == null ? "" : note.trim();
        this.paymentMethod = paymentMethod == null ? PaymentMethod.UNSPECIFIED : paymentMethod;
        this.fulfillmentMethod = fulfillmentMethod;
        List<OrderItem> safeItems = new ArrayList<>();
        if (items != null) for (OrderItem item : items) if (item != null) safeItems.add(item.copy());
        this.items = Collections.unmodifiableList(safeItems);
        this.subtotal = Math.max(0L, subtotal);
        this.discount = Math.max(0L, discount);
        this.voucherCode = voucherCode == null ? "" : voucherCode;
        this.status = status == null ? OrderStatus.PENDING : status;
        this.paymentStatus = paymentStatus == null ? PaymentStatus.UNKNOWN : paymentStatus;
    }

    public long totalAmount() { return Math.max(0L, subtotal - discount); }

    public JSONObject toJson() throws JSONException {
        JSONObject value = new JSONObject();
        value.put("orderId", orderId);
        value.put("createdAt", createdAt);
        value.put("tableNumber", tableNumber);
        value.put("shopId", shopId);
        value.put("customerId", customerId);
        value.put("customerName", customerName);
        value.put("customerPhone", customerPhone);
        value.put("note", note);
        value.put("paymentMethod", paymentMethod.name());
        if (fulfillmentMethod != null) value.put("fulfillmentMethod", fulfillmentMethod.name());
        value.put("subtotal", subtotal);
        value.put("discount", discount);
        value.put("voucherCode", voucherCode);
        value.put("status", status.name());
        value.put("paymentStatus", paymentStatus.name());
        JSONArray itemValues = new JSONArray();
        for (OrderItem item : items) itemValues.put(item.toJson());
        value.put("items", itemValues);
        return value;
    }

    public static Order fromJson(JSONObject value) {
        List<OrderItem> items = new ArrayList<>();
        JSONArray itemValues = value.optJSONArray("items");
        if (itemValues != null) {
            for (int i = 0; i < itemValues.length(); i++) {
                JSONObject item = itemValues.optJSONObject(i);
                if (item != null) items.add(OrderItem.fromJson(item));
            }
        }
        OrderStatus status;
        String stored = value.optString("status");
        // Orders saved before DELIVERING was merged into PREPARING.
        if ("DELIVERING".equals(stored)) stored = "PREPARING";
        try { status = OrderStatus.valueOf(stored); }
        catch (IllegalArgumentException ignored) { status = OrderStatus.PENDING; }
        return new Order(value.optString("orderId"), value.optLong("createdAt"),
                value.optString("tableNumber"), items, value.optLong("subtotal"),
                value.optLong("discount"), value.optString("voucherCode"), status,
                value.optString("customerName", "Khách"),
                PaymentMethod.fromStorage(value.optString("paymentMethod", "UNSPECIFIED")), value.optString("customerPhone", ""),
                value.optString("note", ""), value.optString("customerId", ""),
                value.optString("shopId", ""),
                OrderItem.readEnum(FulfillmentMethod.class, value.optString("fulfillmentMethod")),
                OrderItem.readEnum(PaymentStatus.class, value.optString("paymentStatus")));
    }


    public Order withCustomerName(String name) {
        return new Order(orderId, createdAt, tableNumber, items, subtotal, discount,
                voucherCode, status, name, paymentMethod, customerPhone, note, customerId, shopId,
                fulfillmentMethod, paymentStatus);
    }

    public Order withCustomerId(String id) {
        return new Order(orderId, createdAt, tableNumber, items, subtotal, discount,
                voucherCode, status, customerName, paymentMethod, customerPhone, note, id, shopId,
                fulfillmentMethod, paymentStatus);
    }

    public Order withShopId(String id) {
        return new Order(orderId, createdAt, tableNumber, items, subtotal, discount,
                voucherCode, status, customerName, paymentMethod, customerPhone, note, customerId, id,
                fulfillmentMethod, paymentStatus);
    }

    public Order withCreatedAt(long timestamp) {
        return new Order(orderId, timestamp, tableNumber, items, subtotal, discount,
                voucherCode, status, customerName, paymentMethod, customerPhone, note, customerId, shopId,
                fulfillmentMethod, paymentStatus);
    }

}
