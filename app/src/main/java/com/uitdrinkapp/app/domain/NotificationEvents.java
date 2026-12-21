package com.uitdrinkapp.app.domain;

import com.uitdrinkapp.app.data.model.Notification;
import com.uitdrinkapp.app.data.model.Order;
import com.uitdrinkapp.app.data.model.OrderItem;
import com.uitdrinkapp.app.data.model.OrderStatus;
import com.uitdrinkapp.app.data.model.PaymentStatus;
import com.uitdrinkapp.app.data.model.Review;
import com.uitdrinkapp.app.data.model.SellerVoucher;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * What the bell shows: only things the other side did, plus vouchers worth knowing about.
 * Each id is stable per event and recipient, so storing the same event twice is harmless.
 */
public final class NotificationEvents {
    private static final long EXPIRING_WINDOW_MILLIS = 3 * 86_400_000L;

    private NotificationEvents() { }

    public static Notification orderPlaced(Order order, String sellerId, long now) {
        int drinks = 0;
        for (OrderItem item : order.items) drinks += item.quantity;
        String table = order.tableNumber.isEmpty() ? "" : "Bàn " + order.tableNumber + " · ";
        String body = table + String.format(new Locale("vi", "VN"), "%d món · %,dđ",
                drinks, order.totalAmount());
        return toSeller("order-" + order.orderId + "-placed", sellerId, Notification.Category.ORDER,
                Notification.Type.ORDER_CREATED, "Có đơn mới #" + order.orderId, body, now,
                order.orderId);
    }

    public static Notification orderCancelledByBuyer(Order order, String sellerId, long now) {
        return toSeller("order-" + order.orderId + "-buyer-cancelled", sellerId,
                Notification.Category.ORDER, Notification.Type.ORDER_STATUS_CHANGED,
                "Khách đã hủy đơn #" + order.orderId,
                order.paymentStatus != PaymentStatus.PAID ? "Đơn bị hủy khi đang chờ xác nhận"
                        : String.format(new Locale("vi", "VN"),
                                "Đơn đã trả tiền, hãy hoàn lại %,dđ cho khách", order.totalAmount()), now,
                order.orderId);
    }

    public static Notification reviewReceived(Review review, String sellerId) {
        String body = !review.comment.trim().isEmpty() ? review.comment.trim() : "Đơn #" + review.orderId;
        // Opens the order, which is where the seller reads the full review.
        return toSeller("review-" + review.orderId, sellerId, Notification.Category.SYSTEM,
                Notification.Type.REVIEW_RECEIVED, "Khách đánh giá " + review.rating + " sao", body,
                review.createdAt, review.orderId);
    }

    /** Returns null when the buyer has nothing to be told about. */
    public static Notification orderStatusChanged(String orderId, OrderStatus status, String buyerId,
                                                  long now) {
        String title;
        switch (status) {
            case ACCEPTED: title = "Đơn #" + orderId + " đã được tiếp nhận"; break;
            case PREPARING: title = "Đơn #" + orderId + " đang được pha chế"; break;
            case READY: title = "Đơn #" + orderId + " đã sẵn sàng"; break;
            case COMPLETED: title = "Đơn #" + orderId + " đã hoàn thành"; break;
            case REJECTED: title = "Đơn #" + orderId + " đã bị từ chối"; break;
            case CANCELLED: title = "Quán đã hủy đơn #" + orderId; break;
            default: return null;
        }
        return new Notification("order-" + orderId + "-" + status.name() + "-" + buyerId,
                Notification.RecipientType.BUYER, buyerId, Notification.Category.ORDER,
                Notification.Type.ORDER_STATUS_CHANGED, title, "Chạm để xem đơn hàng", now, false,
                Notification.ReferenceType.ORDER, orderId, null);
    }

    /** Buyers hear about usable vouchers; the seller about usable ones ending within three days. */
    public static List<Notification> vouchers(List<SellerVoucher> all,
            Notification.RecipientType recipientType, String recipientId, long now) {
        boolean seller = recipientType == Notification.RecipientType.SELLER;
        List<Notification> result = new ArrayList<>();
        for (SellerVoucher v : all) {
            if (!v.active) continue;
            long start = dayMillis(v.startDate, false);
            long end = dayMillis(v.expiryDate, true);
            if (start > now || (end >= 0 && end < now)) continue;
            if (seller && (end < 0 || end - now > EXPIRING_WINDOW_MILLIS)) continue;
            // A new expiry date is a new warning for the seller.
            String id = "voucher-" + v.id + (seller ? "-expiring-" + v.expiryDate : "-new")
                    + "-" + recipientId;
            result.add(new Notification(id, recipientType, recipientId,
                    Notification.Category.SYSTEM,
                    seller ? Notification.Type.VOUCHER_EXPIRING : Notification.Type.VOUCHER_AVAILABLE,
                    seller ? "Voucher " + v.code + " sắp hết hạn" : "Voucher mới: " + v.code,
                    seller ? "Hạn dùng: " + v.expiryDate : v.description(), now, false,
                    Notification.ReferenceType.VOUCHER, v.id, null));
        }
        return result;
    }

    private static Notification toSeller(String id, String sellerId, Notification.Category category,
            Notification.Type type, String title, String body, long now, String orderId) {
        return new Notification(id, Notification.RecipientType.SELLER, sellerId, category, type,
                title, body, now, false, Notification.ReferenceType.ORDER, orderId, null);
    }

    /** Start or end of a dd/MM/yyyy day; -1 when blank or unreadable (no limit). */
    private static long dayMillis(String date, boolean endOfDay) {
        if (date == null || date.isEmpty()) return -1L;
        SimpleDateFormat format = new SimpleDateFormat("dd/MM/yyyy", Locale.getDefault());
        format.setLenient(false);
        try {
            Date parsed = format.parse(date);
            if (parsed == null) return -1L;
            Calendar day = Calendar.getInstance();
            day.setTime(parsed);
            if (endOfDay) {
                day.set(Calendar.HOUR_OF_DAY, 23);
                day.set(Calendar.MINUTE, 59);
                day.set(Calendar.SECOND, 59);
            }
            return day.getTimeInMillis();
        } catch (ParseException ignored) { return -1L; }
    }
}
