package com.uitdrinkapp.app.ui.seller.orders;

import com.uitdrinkapp.app.utils.Background;

import android.app.AlertDialog;
import android.content.Context;
import android.widget.Toast;
import com.uitdrinkapp.app.R;
import com.uitdrinkapp.app.data.model.Order;
import com.uitdrinkapp.app.data.model.PaymentStatus;
import com.uitdrinkapp.app.data.repository.OrderRepository;
import com.uitdrinkapp.app.data.repository.RepositoryProvider;
import com.uitdrinkapp.app.domain.OrderTransitions;
import com.uitdrinkapp.app.ui.customer.order.OrderUiFormat;

/** Asks the seller to confirm the amount before the payment status changes. */
public final class PaymentConfirmDialog {
    private PaymentConfirmDialog() { }

    public static int label(PaymentStatus next) {
        return next == PaymentStatus.REFUNDED
                ? R.string.payment_mark_refunded : R.string.payment_mark_paid;
    }

    /** Runs afterwards whether or not the change was accepted, so the screen can redraw. */
    public static void show(Context context, String orderId, Runnable afterwards) {
        OrderRepository orders = RepositoryProvider.get(context).orders();
        String shopId = RepositoryProvider.get(context).sellerShopId();
        Order order = orders.getShopOrder(shopId, orderId);
        PaymentStatus next = order == null ? null : OrderTransitions.nextPayment(order);
        if (next == null) {
            Toast.makeText(context, R.string.thien_seller_orders_invalid, Toast.LENGTH_SHORT).show();
            afterwards.run();
            return;
        }
        new AlertDialog.Builder(context)
                .setTitle(label(next))
                .setMessage(context.getString(next == PaymentStatus.REFUNDED
                                ? R.string.payment_confirm_refunded : R.string.payment_confirm_paid,
                        order.orderId, OrderUiFormat.money(order.totalAmount())))
                .setNegativeButton(R.string.thien_seller_orders_close, null)
                .setPositiveButton(R.string.thien_seller_orders_confirm_yes, (dialog, which) -> {
                    Background.run(() -> orders.updatePaymentStatus(shopId, orderId, next), (changed, error) -> {
                        if (error != null) Toast.makeText(context, Background.messageOf(error), Toast.LENGTH_SHORT).show();
                        else Toast.makeText(context, changed ? R.string.payment_updated
                                : R.string.thien_seller_orders_invalid, Toast.LENGTH_SHORT).show();
                        afterwards.run();
                    });
                }).show();
    }
}
