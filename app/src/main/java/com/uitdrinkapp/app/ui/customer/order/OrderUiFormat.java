package com.uitdrinkapp.app.ui.customer.order;

import android.content.Context;
import com.uitdrinkapp.app.R;
import com.uitdrinkapp.app.data.model.OrderStatus;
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
    /** The joined shop, or the default one when no shop has been joined. */
    static String shopName(Context context) {
        RepositoryProvider repos = RepositoryProvider.get(context);
        ShopSession session = repos.sessions().getSession();
        Shop shop = session == null ? repos.shops().findByCode(repos.shops().getDemoCode())
                : repos.shops().findById(session.getShopId());
        return shop == null ? "" : shop.getName();
    }
    /** Puts "Bàn X" before or after the other text; left out when the table is unknown. */
    static String withTable(Context context, String tableNumber, String other, boolean tableFirst) {
        if (tableNumber == null || tableNumber.trim().isEmpty()) return other;
        String table = context.getString(R.string.thien_table, tableNumber.trim());
        return tableFirst ? table + " · " + other : other + " · " + table;
    }
    public static String status(Context context, OrderStatus status) {
        switch (status) {
            case PENDING: return context.getString(R.string.thien_status_pending);
            case ACCEPTED: return context.getString(R.string.thien_status_accepted);
            case PREPARING: return context.getString(R.string.thien_status_preparing);
            case READY: return context.getString(R.string.thien_status_ready);
            case DELIVERING: return context.getString(R.string.thien_status_delivering);
            case COMPLETED: return context.getString(R.string.thien_status_completed);
            case REJECTED: return context.getString(R.string.thien_status_rejected);
            case CANCELLED:
            default: return context.getString(R.string.thien_status_cancelled);
        }
    }
}
