package com.uitdrinkapp.app.domain;

import com.uitdrinkapp.app.data.model.SellerVoucher;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** Domain policy encapsulating all business rules for seller and buyer vouchers (expiration, discounts). */
public final class VoucherPolicy {
    private VoucherPolicy() {}

    public static boolean isExpired(String expiryDate) {
        if (expiryDate == null || expiryDate.isEmpty()) return false;
        SimpleDateFormat format = new SimpleDateFormat("dd/MM/yyyy", Locale.getDefault());
        format.setLenient(false);
        try {
            Date end = format.parse(expiryDate);
            if (end == null) return false;
            Calendar endDay = Calendar.getInstance();
            endDay.setTime(end);
            endDay.set(Calendar.HOUR_OF_DAY, 23);
            endDay.set(Calendar.MINUTE, 59);
            endDay.set(Calendar.SECOND, 59);
            return endDay.getTimeInMillis() < System.currentTimeMillis();
        } catch (ParseException ignored) { return false; }
    }

    /** False until the start day; an empty or unreadable date puts no limit on it. */
    public static boolean hasStarted(String startDate) {
        if (startDate == null || startDate.trim().isEmpty()) return true;
        SimpleDateFormat format = new SimpleDateFormat("dd/MM/yyyy", Locale.getDefault());
        format.setLenient(false);
        try {
            Date start = format.parse(startDate.trim());
            return start == null || start.getTime() <= System.currentTimeMillis();
        } catch (ParseException ignored) { return true; }
    }

    /** Two codes are the same voucher code when this matches. */
    public static String normalizeCode(String code) {
        return code == null ? "" : code.trim().toUpperCase(Locale.ROOT);
    }

    /**
     * Why the code gives this order nothing, or null when it applies or no code was chosen.
     * Takes every voucher of the shop, the stopped ones included, to tell the cases apart.
     */
    public static String refusalReason(List<SellerVoucher> shopVouchers, String code, long subtotal) {
        String normalized = normalizeCode(code);
        if (normalized.isEmpty()) return null;
        String reason = null;
        for (SellerVoucher v : shopVouchers) {
            if (!normalizeCode(v.code).equals(normalized)) continue;
            String stopped = isExpired(v.expiryDate) ? "đã hết hạn" : !v.active ? "đã bị quán tắt"
                    : !hasStarted(v.startDate) ? "chưa tới ngày áp dụng" : null;
            if (stopped == null) {
                if (subtotal < minimumOrder(v))
                    return String.format(new Locale("vi", "VN"),
                            "Voucher %s chỉ áp dụng cho đơn từ %,dđ", normalized, minimumOrder(v));
                return calculateDiscount(Collections.singletonList(v), code, subtotal) > 0L ? null
                        : "Voucher " + normalized + " không giảm được tiền cho đơn này";
            }
            // Codes saved twice long ago: a later one may still be running.
            if (reason == null) reason = "Voucher " + normalized + " " + stopped;
        }
        return reason == null ? "Quán này không có voucher " + normalized : reason;
    }

    private static long minimumOrder(SellerVoucher v) {
        try { return Long.parseLong(v.minimumOrder); } catch (NumberFormatException ignored) { return 0L; }
    }

    public static long calculateDiscount(List<SellerVoucher> activeVouchers, String code, long subtotal) {
        String normalized = normalizeCode(code);
        if (normalized.isEmpty()) return 0L;
        if (activeVouchers != null) {
            for (SellerVoucher v : activeVouchers) {
                if (normalizeCode(v.code).equals(normalized)) {
                    if (!hasStarted(v.startDate)) return 0L;
                    if (subtotal < minimumOrder(v)) return 0L;

                    long discount = 0L;
                    if ("Giảm tiền".equals(v.type)) {
                        try { discount = Long.parseLong(v.value); } catch (Exception ignored) {}
                    } else if ("Giảm %".equals(v.type)) {
                        try {
                            double percent = Double.parseDouble(v.value);
                            discount = (long) Math.floor(subtotal * percent / 100.0);
                            if (!v.maximumDiscount.isEmpty()) {
                                long maxDisc = Long.parseLong(v.maximumDiscount);
                                discount = Math.min(discount, maxDisc);
                            }
                        } catch (Exception ignored) {}
                    } else if ("Tặng topping".equals(v.type)) {
                        discount = 5_000L;
                    }
                    return Math.min(subtotal, discount);
                }
            }
        }
        return 0L;
    }
}
