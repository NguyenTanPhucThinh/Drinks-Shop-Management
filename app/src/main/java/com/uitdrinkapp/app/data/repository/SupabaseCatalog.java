package com.uitdrinkapp.app.data.repository;

import android.content.Context;
import android.content.SharedPreferences;
import com.uitdrinkapp.app.data.local.AppImageStorage;
import com.uitdrinkapp.app.data.mock.ShopMockData;
import com.uitdrinkapp.app.data.model.Banner;
import com.uitdrinkapp.app.data.model.Category;
import com.uitdrinkapp.app.data.model.PaymentQrProvider;
import com.uitdrinkapp.app.data.model.Product;
import com.uitdrinkapp.app.data.model.SellerVoucher;
import com.uitdrinkapp.app.data.model.Shop;
import com.uitdrinkapp.app.data.model.ShopPaymentQR;
import com.uitdrinkapp.app.data.model.Size;
import com.uitdrinkapp.app.data.model.SugarLevel;
import com.uitdrinkapp.app.data.model.Temperature;
import com.uitdrinkapp.app.data.model.Topping;
import com.uitdrinkapp.app.data.remote.SupabaseClient;
import com.uitdrinkapp.app.domain.BannerPolicy;
import com.uitdrinkapp.app.domain.VoucherPolicy;
import java.net.URLEncoder;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;
import java.util.UUID;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Eager loading of the catalog: refresh() downloads every shop, category, product, topping, banner,
 * payment QR and voucher this account may see in one go, keeps them in memory and on disk, and the
 * repositories below answer reads from that copy at once, so screens read without a background thread.
 * Writes go to the server (call them off the main thread) and then refresh the copy.
 * Buyers see changes made on another device after the next refresh: sign-in, app start, joining a table.
 * Pictures picked on the seller's device are uploaded to the public Storage bucket "catalog" when saved.
 */
public final class SupabaseCatalog {
    private static final String PREFS = "supabase_catalog";
    /** Table name → the REST query that loads all of it. */
    private static final String[][] QUERIES = {
            {"Shop", "Shop?select=*"},
            {"Category", "Category?select=*&order=name"},
            {"Product", "Product?select=*,ProductSize(size,price),ProductTemperature(temperature),"
                    + "ProductSugar(sugarPercent),ProductRating(rating)&order=name"},
            {"Topping", "Topping?select=*&order=name"},
            {"Banner", "Banner?select=*"},
            {"ShopPaymentQR", "ShopPaymentQR?select=*"},
            {"Voucher", "Voucher?select=*"},
    };
    private static final TimeZone VIETNAM = TimeZone.getTimeZone("Asia/Ho_Chi_Minh");

    private final Context context;
    private final SupabaseClient client;
    private final SharedPreferences prefs;
    private volatile Snapshot data;

    public final ShopRepository shops = new Shops();
    public final ProductRepository products = new Products();
    public final BannerRepository banners = new Banners();
    public final PaymentQrRepository paymentQrs = new PaymentQrs();
    public final SellerVoucherRepository vouchers = new Vouchers();

    public SupabaseCatalog(Context context, SupabaseClient client) {
        this.context = context.getApplicationContext();
        this.client = client;
        prefs = this.context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        Map<String, String> saved = new HashMap<>();
        for (String[] query : QUERIES) saved.put(query[0], prefs.getString(query[0], "[]"));
        data = parse(saved);
    }

    /** True once a refresh has finished on this device for the signed-in account. */
    public boolean hasSnapshot() { return prefs.contains(QUERIES[0][0]); }

    /** Downloads everything again. Blocks: call it off the main thread. */
    public void refresh() {
        Map<String, String> raw = new HashMap<>();
        for (String[] query : QUERIES) {
            Object rows = client.rest("GET", "/rest/v1/" + query[1], null);
            raw.put(query[0], rows == null ? "[]" : rows.toString());
        }
        Snapshot fresh = parse(raw);
        SharedPreferences.Editor editor = prefs.edit();
        for (Map.Entry<String, String> entry : raw.entrySet()) editor.putString(entry.getKey(), entry.getValue());
        editor.apply();
        data = fresh;
    }

    /** Another account sees other rows (hidden products, stopped vouchers), so its copy goes away. */
    public void clear() {
        prefs.edit().clear().apply();
        data = parse(Collections.emptyMap());
    }

    private JSONArray write(String method, String path, Object body) {
        Object rows = client.rest(method, "/rest/v1/" + path, body);
        return rows instanceof JSONArray ? (JSONArray) rows : new JSONArray();
    }

    private static String eq(String value) {
        try { return "eq." + URLEncoder.encode(value, "UTF-8"); }
        catch (java.io.UnsupportedEncodingException e) { throw new IllegalStateException(e); }
    }

    // ---------------------------------------------------------------- images (Storage bucket "catalog")

    private static final String BUCKET = "catalog";
    private static final int MAX_SIDE = 1280;

    /**
     * A picture still on this device (content:// or file://) is shrunk, uploaded to the shop's folder
     * and replaced by its public address; built-in image keys and addresses already uploaded are kept.
     */
    private String uploaded(String shopId, String image) {
        if (image == null || !(image.startsWith("content://") || image.startsWith("file://"))) return image;
        if (shopId == null || shopId.isEmpty()) throw new IllegalArgumentException("Không rõ quán của ảnh");
        return client.uploadJpeg(BUCKET, shopId + "/" + UUID.randomUUID() + ".jpg", jpeg(context, image));
    }

    /**
     * Longest side at most MAX_SIDE, transparent parts white (QR codes are often PNG), JPEG quality 85.
     * Also used by SupabaseOrders for review photos.
     */
    static byte[] jpeg(android.content.Context context, String image) {
        android.net.Uri uri = android.net.Uri.parse(image);
        android.content.ContentResolver resolver = context.getContentResolver();
        try {
            android.graphics.BitmapFactory.Options bounds = new android.graphics.BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            try (java.io.InputStream in = resolver.openInputStream(uri)) {
                android.graphics.BitmapFactory.decodeStream(in, null, bounds);
            }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) throw new IllegalArgumentException("Không đọc được ảnh đã chọn");
            android.graphics.BitmapFactory.Options options = new android.graphics.BitmapFactory.Options();
            options.inSampleSize = 1;
            int side = Math.max(bounds.outWidth, bounds.outHeight);
            while (side / (options.inSampleSize * 2) >= MAX_SIDE) options.inSampleSize *= 2;
            android.graphics.Bitmap decoded;
            try (java.io.InputStream in = resolver.openInputStream(uri)) {
                decoded = android.graphics.BitmapFactory.decodeStream(in, null, options);
            }
            if (decoded == null) throw new IllegalArgumentException("Không đọc được ảnh đã chọn");
            float scale = Math.min(1f, (float) MAX_SIDE / Math.max(decoded.getWidth(), decoded.getHeight()));
            int width = Math.max(1, Math.round(decoded.getWidth() * scale));
            int height = Math.max(1, Math.round(decoded.getHeight() * scale));
            android.graphics.Bitmap out = android.graphics.Bitmap.createBitmap(width, height, android.graphics.Bitmap.Config.ARGB_8888);
            android.graphics.Canvas canvas = new android.graphics.Canvas(out);
            canvas.drawColor(android.graphics.Color.WHITE);
            canvas.drawBitmap(decoded, null, new android.graphics.Rect(0, 0, width, height),
                    new android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG));
            decoded.recycle();
            java.io.ByteArrayOutputStream bytes = new java.io.ByteArrayOutputStream();
            out.compress(android.graphics.Bitmap.CompressFormat.JPEG, 85, bytes);
            out.recycle();
            return bytes.toByteArray();
        } catch (java.io.IOException | SecurityException e) {
            throw new IllegalArgumentException("Không đọc được ảnh đã chọn, hãy chọn lại ảnh");
        }
    }

    /** Best effort: a picture no longer used is removed from Storage; a failure leaves it there. */
    private void dropUpload(String image) {
        String prefix = client.publicUrl(BUCKET, "");
        if (image == null || !image.startsWith(prefix)) return;
        try {
            client.deleteObject(BUCKET, image.substring(prefix.length()));
        } catch (SupabaseClient.Failure ignored) {
            // shortcut: a file whose delete failed stays in the bucket; clean the bucket by hand if it grows.
        }
    }

    private static boolean duplicate(SupabaseClient.Failure failure) { return "23505".equals(failure.code); }

    // ---------------------------------------------------------------- snapshot

    private static final class Snapshot {
        final List<Shop> shops = new ArrayList<>();
        final List<Category> categories = new ArrayList<>();
        final List<Product> products = new ArrayList<>();
        final List<Topping> toppings = new ArrayList<>();
        final List<Banner> banners = new ArrayList<>();
        final List<ShopPaymentQR> qrs = new ArrayList<>();
        final List<SellerVoucher> vouchers = new ArrayList<>();
        final Map<String, String> categoryShop = new HashMap<>();
        final Map<String, Long> createdAt = new HashMap<>();
        final Map<String, Double> rating = new HashMap<>();
    }

    private static Snapshot parse(Map<String, String> raw) {
        Snapshot s = new Snapshot();
        for (JSONObject o : rows(raw.get("Shop"))) s.shops.add(new Shop(o.optString("id"), o.optString("ownerId"),
                o.optString("code"), o.optString("name"), o.optString("address"), o.optString("hours"),
                o.optString("description"), o.optString("phone"), o.optString("email"),
                o.isNull("logoUrl") ? "" : o.optString("logoUrl")));
        for (JSONObject o : rows(raw.get("Category"))) {
            s.categories.add(new Category(o.optString("id"), o.optString("name"), o.optString("shopId")));
            s.categoryShop.put(o.optString("id"), o.optString("shopId"));
        }
        for (JSONObject o : rows(raw.get("Product"))) {
            s.products.add(product(o));
            s.createdAt.put(o.optString("id"), o.optLong("createdAt"));
            // One-to-one embeds come back as an object, or null when the product has no rating yet.
            JSONObject rating = o.optJSONObject("ProductRating");
            if (rating != null) s.rating.put(o.optString("id"), rating.optDouble("rating"));
        }
        for (JSONObject o : rows(raw.get("Topping"))) s.toppings.add(new Topping(o.optString("id"),
                o.optString("name"), o.optLong("price"), o.optBoolean("available", true), o.optString("shopId")));
        for (JSONObject o : rows(raw.get("Banner"))) s.banners.add(new Banner(o.optString("id"),
                o.optString("shopId"), o.optString("imageKey"), o.optString("title"), o.optString("subtitle"),
                o.optBoolean("active", true), o.optInt("sortOrder")));
        for (JSONObject o : rows(raw.get("ShopPaymentQR"))) {
            PaymentQrProvider provider = PaymentQrProvider.fromStorage(o.optString("provider"));
            if (provider != null) s.qrs.add(new ShopPaymentQR(o.optString("shopId"), provider,
                    o.optString("imageUrl"), o.optLong("updatedAt")));
        }
        for (JSONObject o : rows(raw.get("Voucher"))) s.vouchers.add(voucher(o));
        return s;
    }

    private static List<JSONObject> rows(String raw) {
        List<JSONObject> result = new ArrayList<>();
        if (raw == null) return result;
        try {
            JSONArray array = new JSONArray(raw);
            for (int i = 0; i < array.length(); i++) {
                JSONObject row = array.optJSONObject(i);
                if (row != null) result.add(row);
            }
        } catch (JSONException ignored) {
            // A damaged copy is only a cache: the next refresh replaces it.
        }
        return result;
    }

    private static Product product(JSONObject o) {
        Map<Size, Long> prices = new EnumMap<>(Size.class);
        for (JSONObject row : embedded(o, "ProductSize")) {
            try { prices.put(Size.valueOf(row.optString("size")), row.optLong("price")); }
            catch (IllegalArgumentException ignored) { /* a size the app does not know */ }
        }
        List<Temperature> temperatures = new ArrayList<>();
        for (Temperature t : Temperature.values())
            for (JSONObject row : embedded(o, "ProductTemperature"))
                if (t.name().equals(row.optString("temperature"))) temperatures.add(t);
        List<SugarLevel> sugars = new ArrayList<>();
        for (SugarLevel level : SugarLevel.values())
            for (JSONObject row : embedded(o, "ProductSugar"))
                if (row.optInt("sugarPercent", -1) == level.getPercent()) sugars.add(level);
        return new Product(o.optString("id"), o.optString("name"), 0L, o.optString("imageUrl"),
                o.optString("description"), o.optString("categoryId"), prices, temperatures, sugars,
                o.optBoolean("visible", true));
    }

    private static List<JSONObject> embedded(JSONObject o, String name) {
        JSONArray array = o.optJSONArray(name);
        return rows(array == null ? null : array.toString());
    }

    // Vouchers: the app keeps form strings ("Giảm tiền", "dd/MM/yyyy"); the database keeps FIXED/PERCENT and ms.

    private static SellerVoucher voucher(JSONObject o) {
        String type = "PERCENT".equals(o.optString("type")) ? "Giảm %" : "Giảm tiền";
        long minimum = o.optLong("minimumOrder");
        String endDate = o.isNull("endAt") ? "" : day(o.optLong("endAt"));
        return new SellerVoucher(o.optString("id"), o.optString("shopId"), o.optString("code"), type,
                String.valueOf(o.optLong("value")), minimum == 0 ? "" : String.valueOf(minimum),
                o.isNull("maximumDiscount") ? "" : String.valueOf(o.optLong("maximumDiscount")),
                o.isNull("startAt") ? "" : day(o.optLong("startAt")), endDate, o.optString("terms"),
                o.optBoolean("active", true), VoucherPolicy.isExpired(endDate));
    }

    private static SimpleDateFormat dayFormat() {
        SimpleDateFormat format = new SimpleDateFormat("dd/MM/yyyy", Locale.ROOT);
        format.setTimeZone(VIETNAM);
        format.setLenient(false);
        return format;
    }

    private static String day(long ms) { return dayFormat().format(new Date(ms)); }

    /** Start of the day in Vietnam, or with endOfDay its last millisecond; null for an empty date. */
    private static Long millis(String date, boolean endOfDay) {
        if (date == null || date.trim().isEmpty()) return null;
        try {
            long start = dayFormat().parse(date.trim()).getTime();
            return endOfDay ? start + 24L * 60 * 60 * 1000 - 1 : start;
        } catch (ParseException e) {
            throw new IllegalArgumentException("Ngày không hợp lệ: " + date);
        }
    }

    private static long amount(String value) {
        String digits = value == null ? "" : value.replaceAll("\\D", "");
        return digits.isEmpty() ? 0L : Long.parseLong(digits);
    }

    // ---------------------------------------------------------------- repositories

    private final class Shops implements ShopRepository {
        @Override public Shop findByCode(String code) {
            for (Shop shop : data.shops) if (shop.getCode().equals(code)) return shop;
            return null;
        }
        @Override public Shop findById(String id) {
            for (Shop shop : data.shops) if (shop.getId().equals(id)) return shop;
            return null;
        }
        @Override public Shop findByOwner(String ownerId) {
            for (Shop shop : data.shops) if (shop.getOwnerId().equals(ownerId)) return shop;
            return null;
        }
        /** The server opens the shop when the seller profile is created (create-my-profile). */
        @Override public Shop createShop(String ownerId, String name) { return findByOwner(ownerId); }
        @Override public String getDemoCode() { return ShopMockData.DEMO_SHOP_CODE; }
        @Override public String getDemoTable() { return ShopMockData.DEMO_TABLE; }
        @Override public void updateShopInfo(String shopId, String name, String address, String hours,
                String phone, String email) {
            write("PATCH", "Shop?id=" + eq(shopId), SupabaseClient.object("name", name.trim(),
                    "address", address.trim(), "hours", hours.trim(), "phone", phone.trim(), "email", email.trim()));
            refresh();
        }
        @Override public Shop updateLogo(String shopId, String image) {
            Shop shop = findById(shopId);
            if (shop == null) return null;
            String url = uploaded(shopId, image);
            try {
                write("PATCH", "Shop?id=" + eq(shopId), SupabaseClient.object("logoUrl", url));
            } catch (RuntimeException e) {
                dropUpload(url);
                throw e;
            }
            dropUpload(shop.getLogoUrl());
            AppImageStorage.deleteInternalFileIfManaged(context, image); // copy now uploaded
            refresh();
            return findById(shopId);
        }
    }

    private final class Products implements ProductRepository {
        @Override public List<Product> getProducts(String shopId) {
            List<Product> result = new ArrayList<>();
            for (Product p : getAllProducts(shopId)) if (p.isVisible()) result.add(p);
            return result;
        }
        @Override public List<Product> getAllProducts(String shopId) {
            Snapshot s = data;
            List<Product> result = new ArrayList<>();
            for (Product p : s.products) if (shopId.equals(s.categoryShop.get(p.getCategoryId()))) result.add(p);
            return result;
        }
        @Override public Product getProductById(String id) {
            Product p = getProductForSeller(id);
            return p != null && p.isVisible() ? p : null;
        }
        @Override public long getCreatedAt(String productId) {
            Long at = data.createdAt.get(productId);
            return at == null ? 0L : at;
        }
        @Override public Double getRating(String productId) { return data.rating.get(productId); }
        @Override public Product getProductForSeller(String id) {
            for (Product p : data.products) if (p.getId().equals(id)) return p;
            return null;
        }
        @Override public List<Category> getCategories(String shopId) {
            List<Category> result = new ArrayList<>();
            for (Category c : data.categories) if (c.getShopId().equals(shopId)) result.add(c);
            return result;
        }
        @Override public Category getCategory(String id) {
            for (Category c : data.categories) if (c.getId().equals(id)) return c;
            return null;
        }
        @Override public void saveCategory(Category category) {
            String name = category.getName().trim();
            if (category.getId().isEmpty() || category.getShopId().isEmpty() || name.isEmpty())
                throw new IllegalArgumentException("Category ID, shop and name are required");
            try {
                write("POST", "Category", SupabaseClient.object("id", category.getId(),
                        "shopId", category.getShopId(), "name", name));
            } catch (SupabaseClient.Failure failure) {
                if (duplicate(failure)) throw new IllegalArgumentException("The shop already has this category");
                throw failure;
            }
            refresh();
        }
        @Override public boolean deleteCategory(String id) {
            // A product finds its shop through its category, so it would vanish with it.
            for (Product p : data.products) if (p.getCategoryId().equals(id)) return false;
            try {
                if (write("DELETE", "Category?id=" + eq(id), null).length() == 0) return false;
            } catch (SupabaseClient.Failure failure) {
                if ("23503".equals(failure.code)) return false; // products this account cannot see
                throw failure;
            }
            refresh();
            return true;
        }
        @Override public List<Topping> getToppings(String shopId) {
            List<Topping> result = new ArrayList<>();
            for (Topping t : getAllToppings(shopId)) if (t.isAvailable()) result.add(t);
            return result;
        }
        @Override public List<Topping> getAllToppings(String shopId) {
            List<Topping> result = new ArrayList<>();
            for (Topping t : data.toppings) if (t.getShopId().equals(shopId)) result.add(t);
            return result;
        }
        @Override public void saveProduct(Product product) {
            if (product == null || product.getId().trim().isEmpty() || product.getName().trim().isEmpty())
                throw new IllegalArgumentException("Product ID and name are required");
            String id = product.getId();
            Product old = getProductForSeller(id);
            String image = uploaded(data.categoryShop.get(product.getCategoryId()), product.getImageUrl());
            write("POST", "Product", SupabaseClient.object("id", id, "categoryId", product.getCategoryId(),
                    "name", product.getName().trim(), "description", product.getDescription(),
                    "imageUrl", image, "visible", product.isVisible()));
            // shortcut: the product and its sizes, temperatures, sugar levels are written one request at a time,
            // so a dropped connection can leave some of them missing; saving again repairs it. Move to an Edge
            // Function with one transaction if that turns out to matter.
            JSONArray sizes = new JSONArray(), temps = new JSONArray(), sugars = new JSONArray();
            for (Size size : Size.values()) sizes.put(SupabaseClient.object("productId", id,
                    "size", size.name(), "price", product.getPriceFor(size)));
            for (Temperature t : product.getTemperatures())
                temps.put(SupabaseClient.object("productId", id, "temperature", t.name()));
            for (SugarLevel level : product.getSugarLevels())
                sugars.put(SupabaseClient.object("productId", id, "sugarPercent", level.getPercent()));
            replaceChildren("ProductSize", id, sizes);
            replaceChildren("ProductTemperature", id, temps);
            replaceChildren("ProductSugar", id, sugars);
            refresh();
            if (old != null && !old.getImageUrl().equals(image)) dropUpload(old.getImageUrl());
            AppImageStorage.deleteInternalFileIfManaged(context, product.getImageUrl()); // copy now uploaded
        }
        private void replaceChildren(String table, String productId, JSONArray rows) {
            write("DELETE", table + "?productId=" + eq(productId), null);
            if (rows.length() > 0) write("POST", table, rows);
        }
        @Override public boolean deleteProduct(String id) {
            Product old = getProductForSeller(id);
            try {
                if (write("DELETE", "Product?id=" + eq(id), null).length() == 0) return false;
            } catch (SupabaseClient.Failure failure) {
                if ("23503".equals(failure.code)) return false; // already in orders
                throw failure;
            }
            refresh();
            if (old != null) dropUpload(old.getImageUrl());
            return true;
        }
        @Override public void saveTopping(Topping topping) {
            if (topping == null || topping.getId().trim().isEmpty()
                    || topping.getName().trim().isEmpty() || topping.getShopId().isEmpty())
                throw new IllegalArgumentException("Topping ID, name and shop are required");
            write("POST", "Topping", SupabaseClient.object("id", topping.getId(), "shopId", topping.getShopId(),
                    "name", topping.getName().trim(), "price", topping.getPrice(),
                    "available", topping.isAvailable()));
            refresh();
        }
        // deleteTopping keeps the interface default: toppings are switched off, never deleted.
    }

    private final class Banners implements BannerRepository {
        @Override public List<Banner> getAllBanners(String shopId) {
            return BannerPolicy.filterForShop(data.banners, shopId, false);
        }
        @Override public List<Banner> getActiveBanners(String shopId) {
            return BannerPolicy.filterForShop(data.banners, shopId, true);
        }
        @Override public Banner getBannerById(String id) {
            for (Banner b : data.banners) if (b.getId().equals(id)) return b;
            return null;
        }
        @Override public Banner saveBanner(Banner banner) {
            if (banner == null || !BannerPolicy.isTitleValid(banner.getTitle()))
                throw new IllegalArgumentException("Banner title is required");
            Banner old = getBannerById(banner.getId());
            Banner saved = new Banner(banner.getId().isEmpty() ? "banner_" + UUID.randomUUID() : banner.getId(),
                    banner.getShopId(), uploaded(banner.getShopId(), banner.getImageKey()), banner.getTitle(), banner.getSubtitle(),
                    banner.isActive(), banner.getSortOrder());
            write("POST", "Banner", SupabaseClient.object("id", saved.getId(), "shopId", saved.getShopId(),
                    "imageKey", saved.getImageKey(), "title", saved.getTitle(), "subtitle", saved.getSubtitle(),
                    "active", saved.isActive(), "sortOrder", saved.getSortOrder()));
            refresh();
            if (old != null && !old.getImageKey().equals(saved.getImageKey())) dropImage(old.getImageKey());
            if (!banner.getImageKey().equals(saved.getImageKey()))
                AppImageStorage.deleteInternalFileIfManaged(context, banner.getImageKey()); // copy now uploaded
            return saved;
        }
        @Override public boolean setActive(String id, boolean active) {
            boolean changed = write("PATCH", "Banner?id=" + eq(id), SupabaseClient.object("active", active)).length() > 0;
            if (changed) refresh();
            return changed;
        }
        @Override public boolean deleteBanner(String id) {
            Banner old = getBannerById(id);
            boolean changed = write("DELETE", "Banner?id=" + eq(id), null).length() > 0;
            if (changed) {
                refresh();
                if (old != null) dropImage(old.getImageKey());
            }
            return changed;
        }
        /** A picture no banner uses any more is deleted: from Storage, or an old copy on this device. */
        private void dropImage(String imageKey) {
            for (Banner b : data.banners) if (b.getImageKey().equals(imageKey)) return;
            dropUpload(imageKey);
            AppImageStorage.deleteInternalFileIfManaged(context, imageKey);
        }
    }

    private final class PaymentQrs implements PaymentQrRepository {
        @Override public ShopPaymentQR getPaymentQr(String shopId, PaymentQrProvider provider) {
            for (ShopPaymentQR qr : data.qrs)
                if (qr.getShopId().equals(shopId) && qr.getProvider() == provider) return qr;
            return null;
        }
        @Override public List<ShopPaymentQR> getAllForShop(String shopId) {
            List<ShopPaymentQR> result = new ArrayList<>();
            for (ShopPaymentQR qr : data.qrs) if (qr.getShopId().equals(shopId)) result.add(qr);
            return result;
        }
        @Override public ShopPaymentQR savePaymentQr(ShopPaymentQR qr) {
            if (qr == null || qr.getImageUrl().isEmpty())
                throw new IllegalArgumentException("ShopPaymentQR and imageUrl are required");
            ShopPaymentQR old = getPaymentQr(qr.getShopId(), qr.getProvider());
            long updatedAt = qr.getUpdatedAt() > 0 ? qr.getUpdatedAt() : System.currentTimeMillis();
            String image = uploaded(qr.getShopId(), qr.getImageUrl());
            write("POST", "ShopPaymentQR", SupabaseClient.object("shopId", qr.getShopId(),
                    "provider", qr.getProvider().name(), "imageUrl", image, "updatedAt", updatedAt));
            refresh();
            if (old != null && !old.getImageUrl().equals(image)) {
                dropUpload(old.getImageUrl());
                AppImageStorage.deleteInternalFileIfManaged(context, old.getImageUrl());
            }
            if (!image.equals(qr.getImageUrl()))
                AppImageStorage.deleteInternalFileIfManaged(context, qr.getImageUrl()); // copy now uploaded
            return new ShopPaymentQR(qr.getShopId(), qr.getProvider(), image, updatedAt);
        }
        @Override public boolean deletePaymentQr(String shopId, PaymentQrProvider provider) {
            if (provider == null) return false;
            ShopPaymentQR old = getPaymentQr(shopId, provider);
            boolean changed = write("DELETE", "ShopPaymentQR?shopId=" + eq(shopId)
                    + "&provider=" + eq(provider.name()), null).length() > 0;
            if (changed) {
                refresh();
                if (old != null) {
                    dropUpload(old.getImageUrl());
                    AppImageStorage.deleteInternalFileIfManaged(context, old.getImageUrl());
                }
            }
            return changed;
        }
    }

    private final class Vouchers implements SellerVoucherRepository {
        @Override public List<SellerVoucher> getAll(String shopId) {
            List<SellerVoucher> result = new ArrayList<>();
            for (SellerVoucher v : data.vouchers) if (v.shopId.equals(shopId)) result.add(v);
            return result;
        }
        @Override public List<SellerVoucher> getActive(String shopId) {
            List<SellerVoucher> result = new ArrayList<>();
            for (SellerVoucher v : getAll(shopId))
                if (v.active && !v.expired && VoucherPolicy.hasStarted(v.startDate)) result.add(v);
            return result;
        }
        @Override public SellerVoucher getById(String id) {
            for (SellerVoucher v : data.vouchers) if (v.id.equals(id)) return v;
            return null;
        }
        @Override public SellerVoucher save(String shopId, String id, String code, String type, String value,
                String minimumOrder, String maximumDiscount, String startDate, String expiryDate,
                String terms, boolean active) {
            SellerVoucher current = id == null ? null : getById(id);
            String owner = current == null ? shopId : current.shopId;
            String normalized = VoucherPolicy.normalizeCode(code);
            for (SellerVoucher v : getAll(owner))
                if (v != current && VoucherPolicy.normalizeCode(v.code).equals(normalized))
                    throw new IllegalArgumentException("The shop already has this voucher code");
            // "Tặng topping" is no longer offered; old ones become a fixed 5.000đ, as the data dictionary says.
            boolean percent = "Giảm %".equals(type);
            long amount = "Tặng topping".equals(type) ? 5_000L : amount(value);
            String newId = current == null ? UUID.randomUUID().toString() : current.id;
            try {
                write("POST", "Voucher", SupabaseClient.object("id", newId, "shopId", owner,
                        "code", normalized, "type", percent ? "PERCENT" : "FIXED", "value", amount,
                        "minimumOrder", amount(minimumOrder),
                        "maximumDiscount", percent && !maximumDiscount.trim().isEmpty() ? amount(maximumDiscount) : null,
                        "startAt", millis(startDate, false), "endAt", millis(expiryDate, true),
                        "terms", terms == null ? "" : terms.trim(), "active", active));
            } catch (SupabaseClient.Failure failure) {
                if (duplicate(failure)) throw new IllegalArgumentException("The shop already has this voucher code");
                throw failure;
            }
            refresh();
            return getById(newId);
        }
        @Override public void delete(String id) {
            write("DELETE", "Voucher?id=" + eq(id), null);
            refresh();
        }
        @Override public void setActive(String id, boolean active) {
            write("PATCH", "Voucher?id=" + eq(id), SupabaseClient.object("active", active));
            refresh();
        }
        @Override public long calculateDiscount(String shopId, String code, long subtotal) {
            return VoucherPolicy.calculateDiscount(getActive(shopId), code, subtotal);
        }
    }
}
