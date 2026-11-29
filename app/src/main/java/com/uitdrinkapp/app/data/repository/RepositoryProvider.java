package com.uitdrinkapp.app.data.repository;

import android.content.Context;

public final class RepositoryProvider {
    private static RepositoryProvider instance;

    private final ProductRepository products;
    private final VoucherRepository vouchers;
    private final BannerRepository banners;
    private final PaymentQrRepository paymentQrs;
    private final HomeRepository home;
    private final ShopRepository shops;
    private final NotificationRepository notifications = new FakeNotificationRepository();
    private final ShopSessionRepository sessions;
    private final AuthRepository auth;

    private RepositoryProvider(Context context) {
        products = new LocalProductRepository(context);
        vouchers = new FakeVoucherRepository(context);
        banners = new LocalBannerRepository(context);
        paymentQrs = new LocalPaymentQrRepository(context);
        home = new FakeHomeRepository(banners);
        shops = new FakeShopRepository(context);
        sessions = new PreferencesShopSessionRepository(context, shops);
        auth = new LocalAuthRepository(context);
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
}
