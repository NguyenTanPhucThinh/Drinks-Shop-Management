package com.uitdrinkapp.app.data.repository;

import android.content.Context;

public final class RepositoryProvider {
    private static RepositoryProvider instance;

    private final Context context;
    private final ProductRepository products;
    private final VoucherRepository vouchers;
    private final BannerRepository banners;
    private final PaymentQrRepository paymentQrs;
    private final HomeRepository home;
    private final ShopRepository shops;
    private final NotificationRepository notifications;
    private final ShopSessionRepository sessions;
    private final AuthRepository auth;

    private RepositoryProvider(Context context) {
        this.context = context;
        products = new LocalProductRepository(context);
        vouchers = new FakeVoucherRepository(context);
        banners = new LocalBannerRepository(context);
        paymentQrs = new LocalPaymentQrRepository(context);
        home = new FakeHomeRepository(banners);
        auth = new LocalAuthRepository(context);
        shops = new FakeShopRepository(context,
                () -> auth().findById(FakeNotificationRepository.DEMO_SELLER_ID));
        sessions = new PreferencesShopSessionRepository(context, shops);
        notifications = new FakeNotificationRepository(context, "notification_store_v1",
                () -> sellerVouchers().getAll());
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
    public NotificationRepository notifications() { return notifications; }
    public ShopSessionRepository sessions() { return sessions; }
    public AuthRepository auth() { return auth; }
    /** Buyer cart and orders; sellers read the same instance as its OrderRepository supertype. */
    // Lazy: this repository calls get() in its constructor, so creating it above would recurse.
    public BuyerOrderRepository orders() { return LocalBuyerOrderRepository.getInstance(context); }
    public SellerVoucherRepository sellerVouchers() { return LocalSellerVoucherRepository.getInstance(context); }
}
