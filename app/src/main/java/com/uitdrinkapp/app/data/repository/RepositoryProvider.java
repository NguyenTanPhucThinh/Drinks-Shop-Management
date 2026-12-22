package com.uitdrinkapp.app.data.repository;

import android.content.Context;
import com.uitdrinkapp.app.BuildConfig;
import com.uitdrinkapp.app.data.remote.PushMessaging;
import com.uitdrinkapp.app.data.remote.SupabaseClient;
import com.uitdrinkapp.app.data.remote.SupabaseRealtime;
import com.uitdrinkapp.app.domain.JoinShopService;
import com.uitdrinkapp.app.data.model.Notification;
import com.uitdrinkapp.app.data.model.SellerVoucher;
import com.uitdrinkapp.app.data.model.Shop;
import com.uitdrinkapp.app.data.model.ShopSession;
import com.uitdrinkapp.app.data.model.User;
import com.uitdrinkapp.app.ui.common.OrderSystemNotifications;
import com.uitdrinkapp.app.utils.Background;
import java.util.List;

public final class RepositoryProvider {
    private static RepositoryProvider instance;
    private static boolean localOnly;

    /** Instrumented tests call this before any repository exists, so they keep using the data on the device. */
    public static void useLocalData() { localOnly = true; }

    /** Supabase when local.properties gives its URL and key; otherwise everything stays on the device. */
    private static boolean useSupabase() {
        return !localOnly && !BuildConfig.SUPABASE_URL.isEmpty() && !BuildConfig.SUPABASE_PUBLISHABLE_KEY.isEmpty();
    }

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
    private final SellerVoucherRepository sellerVouchers;
    /** These five are null when the app keeps its data on the device. */
    private final SupabaseCatalog catalog;
    private final SupabaseTables remoteTables;
    private final SupabaseOrders remoteOrders;
    private final SupabaseNotifications remoteNotifications;
    private final SupabaseRealtime realtime;

    private RepositoryProvider(Context context) {
        this.context = context;
        vouchers = new FakeVoucherRepository(context);
        home = new FakeHomeRepository();
        // Sign-in, the catalog (shops, menu, banners, payment QR, vouchers), tables, table sessions, orders and
        // order notices are on Supabase; the cart, voucher notices and reviews still live on the device.
        Background.runInline(!useSupabase());
        SupabaseClient client = null;
        if (useSupabase()) {
            client = new SupabaseClient(context,
                    BuildConfig.SUPABASE_URL, BuildConfig.SUPABASE_PUBLISHABLE_KEY);
            catalog = new SupabaseCatalog(context, client);
            auth = new SupabaseAuthRepository(context, client, this::onSupabaseSignIn, this::onSupabaseLogout);
            products = catalog.products;
            banners = catalog.banners;
            paymentQrs = catalog.paymentQrs;
            shops = catalog.shops;
            sellerVouchers = catalog.vouchers;
            remoteTables = new SupabaseTables(context, client, shops, auth::getCurrentUser);
            tables = remoteTables;
            sessions = remoteTables.sessions;
            remoteOrders = new SupabaseOrders(context, client, auth::getCurrentUser);
            PushMessaging.attach(client, auth::getCurrentUser);
            realtime = new SupabaseRealtime(client, this::resyncLiveData,
                    "DiningTable", "TableSession", "Order", "Payment", "Notification");
        } else {
            catalog = null;
            remoteTables = null;
            remoteOrders = null;
            realtime = null;
            auth = new LocalAuthRepository(context, () -> sessions().clearSession());
            products = new LocalProductRepository(context);
            banners = new LocalBannerRepository(context);
            paymentQrs = new LocalPaymentQrRepository(context);
            shops = new FakeShopRepository(context, auth::findById);
            sellerVouchers = LocalSellerVoucherRepository.getInstance(context);
            tables = new LocalTableRepository(context);
            sessions = new PreferencesShopSessionRepository(context, shops, tables);
        }
        NotificationRepository onDevice = new FakeNotificationRepository(context, "notification_store_v1",
                this::vouchersFor);
        if (client != null) {
            Context app = context.getApplicationContext();
            remoteNotifications = new SupabaseNotifications(client, auth::getCurrentUser, onDevice,
                    notice -> OrderSystemNotifications.arrived(app, notice));
            notifications = remoteNotifications;
        } else {
            remoteNotifications = null;
            notifications = onDevice;
        }
        if (catalog != null && auth.isLoggedIn()) {
            // Signed in before the catalog was on Supabase: signing in again loads it.
            if (!catalog.hasSnapshot()) auth.logout();
            else {
                Background.run(() -> { catalog.refresh(); return null; }, (ignored, error) -> { });
                realtime.start();
                PushMessaging.register(auth.getCurrentUser()); // FCM may have changed the token meanwhile
            }
        }
    }

    private void onSupabaseSignIn(User user) {
        catalog.refresh();
        realtime.start(); // as the account now signing in
        PushMessaging.register(user);
    }

    private void onSupabaseLogout() {
        PushMessaging.unregister();
        realtime.stop();
        remoteTables.clear();
        remoteOrders.clear();
        remoteNotifications.clear();
        catalog.clear();
    }

    /** Runs after any Realtime change; each part reloads on its own, so one failing leaves the other loaded. */
    private void resyncLiveData() {
        RuntimeException failure = null;
        try { remoteTables.resync(); } catch (RuntimeException e) { failure = e; }
        try { remoteOrders.resync(); } catch (RuntimeException e) { failure = e; }
        try { remoteNotifications.resync(); } catch (RuntimeException e) { failure = e; }
        if (failure != null) throw failure;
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

    /** True when data is on Supabase, false when it stays on the device. */
    public boolean onSupabase() { return catalog != null; }
    public ShopSessionRepository sessions() { return sessions; }
    public AuthRepository auth() { return auth; }
    /** Buyer cart and orders; sellers read the same instance as its OrderRepository supertype. */
    // Lazy: this repository calls get() in its constructor, so creating it above would recurse.
    public BuyerOrderRepository orders() {
        return remoteOrders != null ? remoteOrders : LocalBuyerOrderRepository.getInstance(context);
    }
    public SellerVoucherRepository sellerVouchers() { return sellerVouchers; }

    /**
     * Downloads the catalog again (eager loading, see SupabaseCatalog). Blocks: call it through
     * utils.Background. Does nothing when the data is on the device.
     */
    public void refreshCatalog() { if (catalog != null) catalog.refresh(); }

    /** Reloads the seller's tables, or checks the buyer's sitting. Blocks; does nothing on device data. */
    public void refreshTables() { if (remoteTables != null) remoteTables.resync(); }

    /** Reloads the orders this account sees. Blocks; does nothing on device data. */
    public void refreshOrders() { if (remoteOrders != null) remoteOrders.resync(); }

    /** Seats the signed-in buyer at a table. Blocks: call it through utils.Background. */
    public JoinShopService.Result joinTable(String shopCode, String tableNumber) {
        if (remoteTables != null) return remoteTables.join(shopCode, tableNumber);
        return new JoinShopService(shops, tables, sessions).join(shopCode, tableNumber);
    }
}
