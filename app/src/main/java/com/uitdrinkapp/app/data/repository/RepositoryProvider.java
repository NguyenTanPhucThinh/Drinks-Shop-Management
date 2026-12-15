package com.uitdrinkapp.app.data.repository;

import android.content.Context;
import com.uitdrinkapp.app.data.model.Notification;
import com.uitdrinkapp.app.data.model.SellerVoucher;
import com.uitdrinkapp.app.data.model.Shop;
import com.uitdrinkapp.app.data.model.ShopSession;
import com.uitdrinkapp.app.data.model.User;
import java.util.List;

public final class RepositoryProvider {
    private static RepositoryProvider instance;

    private final Context context;
    private final ProductRepository products;
    private final VoucherRepository vouchers;
    private final BannerRepository banners;
    private final PaymentQrRepository paymentQrs;
    private final HomeRepository home;
    private final ShopRepository shops;
    private final TableRepository tables;
    private final NotificationRepository notifications;
    private final ShopSessionRepository sessions;
    private final AuthRepository auth;

    private RepositoryProvider(Context context) {
        this.context = context;
        products = new LocalProductRepository(context);
        vouchers = new FakeVoucherRepository(context);
        banners = new LocalBannerRepository(context);
        paymentQrs = new LocalPaymentQrRepository(context);
        home = new FakeHomeRepository();
        auth = new LocalAuthRepository(context, () -> sessions().clearSession());
        shops = new FakeShopRepository(context, auth::findById);
        tables = new LocalTableRepository(context);
        sessions = new PreferencesShopSessionRepository(context, shops, tables);
        notifications = new FakeNotificationRepository(context, "notification_store_v1",
                this::vouchersFor);
    }

    /** Vouchers the recipient may hear about: the seller's own, or those of the shop the buyer is at. */
    private List<SellerVoucher> vouchersFor(Notification.RecipientType recipientType, String recipientId) {
        String shopId;
        if (recipientType == Notification.RecipientType.SELLER) {
            Shop shop = shops.findByOwner(recipientId);
            shopId = shop == null ? "" : shop.getId();
        } else {
            ShopSession session = sessions.getSession();
            shopId = session == null ? "" : session.getShopId();
        }
        return sellerVouchers().getAll(shopId);
    }

    /** The signed-in seller's shop; empty when the account owns none. */
    public String sellerShopId() {
        User user = auth.getCurrentUser();
        Shop shop = user == null ? null : shops.findByOwner(user.id);
        return shop == null ? "" : shop.getId();
    }

    public static synchronized RepositoryProvider get(Context context) {
        if (instance == null) {
            instance = new RepositoryProvider(context.getApplicationContext());
        }
        return instance;
    }

    public ProductRepository products() { return products; }
    public VoucherRepository vouchers() { return vouchers; }
    public BannerRepository banners() { return banners; }
    public PaymentQrRepository paymentQrs() { return paymentQrs; }
    public HomeRepository home() { return home; }
    public ShopRepository shops() { return shops; }
    public TableRepository tables() { return tables; }
    public NotificationRepository notifications() { return notifications; }
    public ShopSessionRepository sessions() { return sessions; }
    public AuthRepository auth() { return auth; }
    /** Buyer cart and orders; sellers read the same instance as its OrderRepository supertype. */
    // Lazy: this repository calls get() in its constructor, so creating it above would recurse.
    public BuyerOrderRepository orders() { return LocalBuyerOrderRepository.getInstance(context); }
    public SellerVoucherRepository sellerVouchers() { return LocalSellerVoucherRepository.getInstance(context); }
}
