package com.uitdrinkapp.app.ui.customer.order;

import android.content.Context;
import com.uitdrinkapp.app.R;
import com.uitdrinkapp.app.data.model.FulfillmentMethod;
import com.uitdrinkapp.app.data.model.Order;
import com.uitdrinkapp.app.data.model.OrderItem;
import com.uitdrinkapp.app.data.model.OrderStatus;
import com.uitdrinkapp.app.data.model.PaymentMethod;
import com.uitdrinkapp.app.data.model.PaymentStatus;
import com.uitdrinkapp.app.data.model.Shop;
import com.uitdrinkapp.app.data.model.ShopSession;
import com.uitdrinkapp.app.data.repository.RepositoryProvider;
import java.text.NumberFormat;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

public final class OrderUiFormat {
    private static final Locale VI = new Locale("vi", "VN");
    private OrderUiFormat() { }
    public static String money(long value) {
        return NumberFormat.getCurrencyInstance(VI).format(value);
    }
    public static String date(long time) {
        return new SimpleDateFormat("dd/MM/yyyy HH:mm", VI).format(new Date(time));
    }
    /** The joined shop, or empty when no shop has been joined. */
    static String shopName(Context context) {
        ShopSession session = RepositoryProvider.get(context).sessions().getSession();
        return session == null ? "" : shopName(context, session.getShopId());
    }
    static String shopName(Context context, String shopId) {
        Shop shop = RepositoryProvider.get(context).shops().findById(shopId);
        return shop == null ? "" : shop.getName();
    }
    /** Puts "Bàn X" before or after the other text; left out when the table is unknown. */
    static String withTable(Context context, String tableNumber, String other, boolean tableFirst) {
        if (tableNumber == null || tableNumber.trim().isEmpty()) return other;
        String table = context.getString(R.string.thien_table, tableNumber.trim());
        if (other.isEmpty()) return table;
        return tableFirst ? table + " · " + other : other + " · " + table;
    }
    /** Orders placed before the method moved to the order are summed up from their items. */
    public static String fulfillment(Context context, Order order) {
        if (order.fulfillmentMethod != null) return fulfillment(context, order.fulfillmentMethod);
        boolean counter = false, takeaway = false, unknown = false;
        for (OrderItem item : order.items) {
            if (item.fulfillmentMethod == FulfillmentMethod.AT_COUNTER) counter = true;
            else if (item.fulfillmentMethod == FulfillmentMethod.TAKEAWAY) takeaway = true;
            else unknown = true;
        }
        if (counter && takeaway) return context.getString(R.string.gd07_mixed);
        if (unknown && (counter || takeaway)) return context.getString(R.string.gd07_partial_unknown);
        return fulfillment(context, counter ? FulfillmentMethod.AT_COUNTER
                : takeaway ? FulfillmentMethod.TAKEAWAY : null);
    }
    public static String fulfillment(Context context, FulfillmentMethod method) {
        return context.getString(method == FulfillmentMethod.AT_COUNTER ? R.string.detail_counter
                : method == FulfillmentMethod.TAKEAWAY ? R.string.detail_takeaway : R.string.task03_buyer_unknown);
    }
    /** "Ví điện tử · Đã trả"; only the status when the method was never recorded. */
    public static String payment(Context context, Order order) {
        // Money taken for a cancelled order is still owed back until the seller marks it refunded.
        String status = order.status == OrderStatus.CANCELLED && order.paymentStatus == PaymentStatus.PAID
                ? context.getString(R.string.payment_status_not_refunded)
                : paymentStatus(context, order.paymentStatus);
        String method = paymentMethod(context, order.paymentMethod);
        return method.isEmpty() ? status
                : context.getString(R.string.payment_method_and_status, method, status);
    }
    /** Empty when the method was never recorded. */
    public static String paymentMethod(Context context, PaymentMethod method) {
        switch (method) {
            case CASH: return context.getString(R.string.thien_seller_detail_payment_cash);
            case TRANSFER: return context.getString(R.string.thien_seller_detail_payment_transfer);
            case EWALLET: return context.getString(R.string.thien_seller_detail_payment_wallet);
            default: return "";
        }
    }
    private static String paymentStatus(Context context, PaymentStatus status) {
        switch (status) {
            case UNPAID: return context.getString(R.string.payment_status_unpaid);
            case PAID: return context.getString(R.string.payment_status_paid);
            case REFUNDED: return context.getString(R.string.payment_status_refunded);
            default: return context.getString(R.string.payment_status_unknown);
        }
    }
    public static String status(Context context, OrderStatus status) {
        switch (status) {
            case PENDING: return context.getString(R.string.thien_status_pending);
            case ACCEPTED: return context.getString(R.string.thien_status_accepted);
            case PREPARING: return context.getString(R.string.thien_status_preparing);
            case READY: return context.getString(R.string.thien_status_ready);
            case COMPLETED: return context.getString(R.string.thien_status_completed);
            case REJECTED: return context.getString(R.string.thien_status_rejected);
            case CANCELLED:
            default: return context.getString(R.string.thien_status_cancelled);
        }
    }
}
