-- NT118 · Hệ thống quản lý và đặt hàng đồ uống · cấu trúc database ban đầu.
-- Theo erd_drawio_gon.drawio (22 bảng) và Tu_dien_du_lieu.docx.
-- Tên bảng và cột giữ camelCase như Java, nên trong SQL phải đặt trong ngoặc kép: "Order"."orderId".
-- Kiểu dữ liệu: tiền và thời gian (Unix ms) là bigint; cờ 0/1 là boolean.
-- Khoá ngoại để mặc định (không cho xoá dòng đang được tham chiếu): ngừng dùng bằng cờ thay vì xoá.

create schema if not exists private;

create or replace function private.now_ms() returns bigint
language sql stable set search_path = '' as $$
  select (extract(epoch from now()) * 1000)::bigint
$$;


-- ============================================================
-- 1. Tài khoản và thông báo
-- ============================================================

-- Hồ sơ theo vai trò. Đăng nhập do Supabase Auth (auth.users) quản lý;
-- mỗi tài khoản có tối đa một hồ sơ BUYER và một hồ sơ SELLER.
create table public."User" (
  id           text primary key default gen_random_uuid()::text,
  "fullName"   text not null check (btrim("fullName") <> ''),
  email        text not null,
  "authUserId" uuid not null references auth.users (id),
  phone        text,
  role         text not null check (role in ('BUYER', 'SELLER')),
  unique ("authUserId", role)
);

-- ============================================================
-- 2. Cửa hàng, bàn, khuyến mãi
-- ============================================================

create table public."Shop" (
  id          text primary key default gen_random_uuid()::text,
  "ownerId"   text not null unique references public."User" (id),
  code        text not null unique check (code = upper(btrim(code)) and code <> ''),
  name        text not null check (btrim(name) <> ''),
  address     text not null default '',
  hours       text not null default '',
  description text not null default '',
  phone       text not null default '',
  email       text not null default ''
);

create table public."DiningTable" (
  id            text primary key default gen_random_uuid()::text,
  "shopId"      text not null references public."Shop" (id),
  "tableNumber" text not null check (btrim("tableNumber") <> ''),
  area          text not null default '',
  active        boolean not null default true
);
-- "1" và "01", "a2" và "A2" là cùng một bàn (giống DiningTable.key() trong app).
create unique index "DiningTable_shop_number_key" on public."DiningTable"
  ("shopId", upper(regexp_replace(btrim("tableNumber"), '^0+(?=[0-9])', '')));

create table public."TableSession" (
  id           text primary key default gen_random_uuid()::text,
  "tableId"    text not null references public."DiningTable" (id),
  "customerId" text not null references public."User" (id),
  "joinedAt"   bigint not null default private.now_ms(),
  "leftAt"     bigint check ("leftAt" >= "joinedAt")
);
create index on public."TableSession" ("tableId") where "leftAt" is null;
create index on public."TableSession" ("customerId");

create table public."Banner" (
  id          text primary key default gen_random_uuid()::text,
  "shopId"    text not null references public."Shop" (id),
  "imageKey"  text not null,
  title       text not null default '',
  subtitle    text not null default '',
  active      boolean not null default true,
  "sortOrder" integer not null default 0
);
create index on public."Banner" ("shopId");

create table public."ShopPaymentQR" (
  "shopId"    text not null references public."Shop" (id),
  provider    text not null check (provider in ('MOMO', 'ZALOPAY')),
  "imageUrl"  text not null,
  "updatedAt" bigint not null default private.now_ms(),
  primary key ("shopId", provider)
);

-- startAt/endAt NULL = không giới hạn (app có voucher "Không thời hạn").
-- endAt là mốc cuối còn hiệu lực: app ghi 23:59:59.999 giờ Việt Nam của ngày hết hạn.
create table public."Voucher" (
  id                text primary key default gen_random_uuid()::text,
  "shopId"          text not null references public."Shop" (id),
  code              text not null check (code = upper(btrim(code)) and code <> ''),
  type              text not null check (type in ('FIXED', 'PERCENT')),
  value             bigint not null check (value >= 0 and (type = 'FIXED' or value <= 100)),
  "minimumOrder"    bigint not null default 0 check ("minimumOrder" >= 0),
  "maximumDiscount" bigint check ("maximumDiscount" >= 0),
  "startAt"         bigint,
  "endAt"           bigint check ("endAt" >= "startAt"),
  terms             text not null default '',
  active            boolean not null default true,
  unique ("shopId", code)
);

-- ============================================================
-- 3. Sản phẩm
-- ============================================================

create table public."Category" (
  id       text primary key default gen_random_uuid()::text,
  "shopId" text not null references public."Shop" (id),
  name     text not null check (btrim(name) <> '')
);
create unique index "Category_shop_name_key" on public."Category" ("shopId", lower(btrim(name)));

-- Món thuộc quán qua danh mục: Product.categoryId → Category.shopId.
create table public."Product" (
  id           text primary key default gen_random_uuid()::text,
  "categoryId" text not null references public."Category" (id),
  name         text not null check (btrim(name) <> ''),
  description  text not null default '',
  "imageUrl"   text not null default '',
  visible      boolean not null default true
);
create index on public."Product" ("categoryId");

create table public."ProductSize" (
  "productId" text not null references public."Product" (id) on delete cascade,
  size        text not null check (size in ('S', 'M', 'L')),
  price       bigint not null check (price >= 0),
  primary key ("productId", size)
);

create table public."ProductTemperature" (
  "productId" text not null references public."Product" (id) on delete cascade,
  temperature text not null check (temperature in ('ICED', 'HOT')),
  primary key ("productId", temperature)
);

create table public."ProductSugar" (
  "productId"    text not null references public."Product" (id) on delete cascade,
  "sugarPercent" integer not null check ("sugarPercent" in (0, 30, 50, 70, 100)),
  primary key ("productId", "sugarPercent")
);

create table public."Topping" (
  id        text primary key default gen_random_uuid()::text,
  "shopId"  text not null references public."Shop" (id),
  name      text not null check (btrim(name) <> ''),
  price     bigint not null check (price >= 0),
  available boolean not null default true
);
create index on public."Topping" ("shopId");

-- ============================================================
-- 4. Đơn hàng và thanh toán (chỉ ghi qua Edge Function place-order)
-- ============================================================

create table public."Order" (
  "orderId"           text primary key,
  "shopId"            text not null references public."Shop" (id),
  "customerId"        text not null references public."User" (id),
  "createdAt"         bigint not null default private.now_ms(),
  "fulfillmentMethod" text not null check ("fulfillmentMethod" in ('AT_COUNTER', 'TAKEAWAY')),
  "tableSessionId"    text not null references public."TableSession" (id),
  "tableNumber"       text not null,
  "customerName"      text not null,
  "customerPhone"     text not null default '',
  note                text not null default '',
  "paymentMethod"     text not null check ("paymentMethod" in ('CASH', 'TRANSFER', 'EWALLET', 'UNSPECIFIED')),
  subtotal            bigint not null check (subtotal >= 0),
  discount            bigint not null default 0 check (discount >= 0 and discount <= subtotal),
  "voucherId"         text references public."Voucher" (id),
  "voucherCode"       text not null default '',
  status              text not null default 'PENDING' check (status in
                        ('PENDING', 'PREPARING', 'COMPLETED', 'CANCELLED', 'ACCEPTED', 'READY', 'REJECTED'))
);
create index on public."Order" ("shopId", "createdAt" desc);
create index on public."Order" ("customerId", "createdAt" desc);
create index on public."Order" ("tableSessionId");
create index on public."Order" ("voucherId");

create table public."OrderItem" (
  "lineId"       text primary key default gen_random_uuid()::text,
  "orderId"      text not null references public."Order" ("orderId"),
  "productId"    text references public."Product" (id),
  "productName"  text not null,
  "basePrice"    bigint not null check ("basePrice" >= 0),
  "unitPrice"    bigint not null check ("unitPrice" >= 0),
  size           text not null check (size in ('S', 'M', 'L')),
  "sugarPercent" integer not null check ("sugarPercent" in (0, 30, 50, 70, 100)),
  "icePercent"   integer not null check ("icePercent" in (0, 30, 50, 70, 100)),
  temperature    text check (temperature in ('ICED', 'HOT')),
  quantity       integer not null check (quantity between 1 and 99)
);
create index on public."OrderItem" ("orderId");
create index on public."OrderItem" ("productId");

create table public."OrderItemTopping" (
  "lineId"  text not null references public."OrderItem" ("lineId"),
  position  integer not null check (position >= 0),
  name      text not null,
  price     bigint not null check (price >= 0),
  primary key ("lineId", position)
);

create table public."Payment" (
  "orderId"              text primary key references public."Order" ("orderId"),
  status                 text not null check (status in ('UNKNOWN', 'UNPAID', 'PAID', 'REFUNDED', 'FAILED')),
  amount                 bigint not null check (amount >= 0),
  provider               text check (provider in ('MOMO', 'ZALOPAY')),
  "qrImageUrl"           text,
  "transactionReference" text unique,
  "submittedAt"          bigint,
  "confirmedAt"          bigint,
  "confirmedBy"          text references public."User" (id)
);
create index on public."Payment" ("confirmedBy");

create table public."OrderStatusHistory" (
  id           text primary key default gen_random_uuid()::text,
  "orderId"    text not null references public."Order" ("orderId"),
  "fromStatus" text,
  "toStatus"   text not null,
  "changedAt"  bigint not null default private.now_ms(),
  "changedBy"  text references public."User" (id),
  reason       text not null default ''
);
create index on public."OrderStatusHistory" ("orderId");
create index on public."OrderStatusHistory" ("changedBy");

-- ============================================================
-- 5. Đánh giá và thông báo
-- ============================================================

create table public."Review" (
  "reviewId"  text primary key default gen_random_uuid()::text,
  "orderId"   text not null unique references public."Order" ("orderId"),
  rating      integer not null check (rating between 1 and 5),
  comment     text not null default '',
  "createdAt" bigint not null default private.now_ms()
);

create table public."ReviewImage" (
  "reviewId" text not null references public."Review" ("reviewId"),
  position   integer not null check (position >= 0),
  "imageUrl" text not null,
  primary key ("reviewId", position)
);

create table public."ReviewTag" (
  "reviewId" text not null references public."Review" ("reviewId"),
  tag        text not null check (btrim(tag) <> ''),
  primary key ("reviewId", tag)
);

create table public."Notification" (
  "notificationId" text primary key default gen_random_uuid()::text,
  "recipientId"    text not null references public."User" (id),
  "recipientType"  text not null check ("recipientType" in ('BUYER', 'SELLER')),
  category         text not null check (category in ('ORDER', 'SYSTEM')),
  type             text not null check (type in ('ORDER_CREATED', 'ORDER_STATUS_CHANGED', 'REVIEW_RECEIVED',
                     'VOUCHER_USAGE_LIMIT', 'VOUCHER_EXPIRING', 'VOUCHER_AVAILABLE', 'SALES_REPORT', 'GENERAL')),
  title            text not null,
  body             text not null,
  "createdAt"      bigint not null default private.now_ms(),
  "isRead"         boolean not null default false,
  "referenceType"  text not null default 'NONE' check ("referenceType" in ('NONE', 'ORDER', 'REVIEW', 'VOUCHER', 'REPORT')),
  "referenceId"    text not null default '',
  "dataJson"       jsonb not null default '{}'
);
create index on public."Notification" ("recipientId", "createdAt" desc);

-- ============================================================
-- 6. Hàm kiểm tra quyền dùng trong RLS
-- security definer để đọc bảng khác mà không bị chính RLS chặn vòng lặp.
-- ============================================================

-- Hồ sơ của người đang đăng nhập với vai trò này; NULL nếu chưa có.
create or replace function private.my_profile(p_role text) returns text
language sql stable security definer set search_path = '' as $$
  select id from public."User" where "authUserId" = auth.uid() and role = p_role
$$;

create or replace function private.is_me(p_user text) returns boolean
language sql stable security definer set search_path = '' as $$
  select exists (select 1 from public."User" where id = p_user and "authUserId" = auth.uid())
$$;

create or replace function private.owns_shop(p_shop text) returns boolean
language sql stable security definer set search_path = '' as $$
  select exists (select 1 from public."Shop" s join public."User" u on u.id = s."ownerId"
                 where s.id = p_shop and u."authUserId" = auth.uid())
$$;

create or replace function private.product_shop(p_product text) returns text
language sql stable security definer set search_path = '' as $$
  select c."shopId" from public."Product" p join public."Category" c on c.id = p."categoryId"
  where p.id = p_product
$$;

-- Khách thấy món đang hiện; chủ quán thấy cả món ẩn.
create or replace function private.can_see_product(p_product text) returns boolean
language sql stable security definer set search_path = '' as $$
  select exists (select 1 from public."Product" where id = p_product and visible)
      or private.owns_shop(private.product_shop(p_product))
$$;

-- Khách đặt đơn hoặc chủ quán nhận đơn.
create or replace function private.can_see_order(p_order text) returns boolean
language sql stable security definer set search_path = '' as $$
  select exists (select 1 from public."Order" o
                 where o."orderId" = p_order
                   and (private.is_me(o."customerId") or private.owns_shop(o."shopId")))
$$;

-- ============================================================
-- 7. Row Level Security
-- Bảng trong schema public đọc được qua API bằng key công khai, nên phải bật RLS.
-- Không có policy = app không đọc/ghi được; Edge Function nối thẳng database thì không bị chặn.
-- ============================================================

alter table public."User"               enable row level security;
alter table public."Shop"               enable row level security;
alter table public."DiningTable"        enable row level security;
alter table public."TableSession"       enable row level security;
alter table public."Banner"             enable row level security;
alter table public."ShopPaymentQR"      enable row level security;
alter table public."Voucher"            enable row level security;
alter table public."Category"           enable row level security;
alter table public."Product"            enable row level security;
alter table public."ProductSize"        enable row level security;
alter table public."ProductTemperature" enable row level security;
alter table public."ProductSugar"       enable row level security;
alter table public."Topping"            enable row level security;
alter table public."Order"              enable row level security;
alter table public."OrderItem"          enable row level security;
alter table public."OrderItemTopping"   enable row level security;
alter table public."Payment"            enable row level security;
alter table public."OrderStatusHistory" enable row level security;
alter table public."Review"             enable row level security;
alter table public."ReviewImage"        enable row level security;
alter table public."ReviewTag"          enable row level security;
alter table public."Notification"       enable row level security;

-- Khách chưa đăng nhập (anon) không dùng được gì; quyền cột được cấp rõ ràng bên dưới.
revoke all on all tables in schema public from anon, authenticated;
grant usage on schema private to authenticated;
grant execute on all functions in schema private to authenticated;

-- Hồ sơ: chỉ xem và sửa tên, số điện thoại của mình. Vai trò do Edge Function create-my-profile ghi.
grant select, update ("fullName", phone) on public."User" to authenticated;
create policy "User: xem hồ sơ của mình" on public."User" for select to authenticated
  using ("authUserId" = auth.uid());
create policy "User: sửa hồ sơ của mình" on public."User" for update to authenticated
  using ("authUserId" = auth.uid()) with check ("authUserId" = auth.uid());

-- Quán: ai đăng nhập cũng xem được (tên, giờ mở, số liên hệ); chủ quán sửa thông tin, không sửa mã và chủ.
grant select, update (name, address, hours, description, phone, email) on public."Shop" to authenticated;
create policy "Shop: xem" on public."Shop" for select to authenticated using (true);
create policy "Shop: chủ quán sửa" on public."Shop" for update to authenticated
  using (private.owns_shop(id)) with check (private.owns_shop(id));

-- Bàn: chủ quán quản lý; khách vào bàn qua Edge Function join-table. Không xoá, chỉ tạm ngưng (active).
grant select, insert, update on public."DiningTable" to authenticated;
create policy "DiningTable: chủ quán xem" on public."DiningTable" for select to authenticated
  using (private.owns_shop("shopId"));
create policy "DiningTable: chủ quán thêm" on public."DiningTable" for insert to authenticated
  with check (private.owns_shop("shopId"));
create policy "DiningTable: chủ quán sửa" on public."DiningTable" for update to authenticated
  using (private.owns_shop("shopId")) with check (private.owns_shop("shopId"));

-- Phiên ngồi bàn: khách xem phiên của mình, chủ quán xem phiên ở bàn của quán. Ghi qua Edge Function join-table.
grant select on public."TableSession" to authenticated;
create policy "TableSession: xem" on public."TableSession" for select to authenticated
  using (private.is_me("customerId") or exists (
    select 1 from public."DiningTable" t where t.id = "tableId" and private.owns_shop(t."shopId")));

-- Danh mục: ai đăng nhập cũng xem; chủ quán quản lý. Danh mục còn món thì khoá ngoại chặn xoá.
grant select, insert, update, delete on public."Category" to authenticated;
create policy "Category: xem" on public."Category" for select to authenticated using (true);
create policy "Category: chủ quán thêm" on public."Category" for insert to authenticated
  with check (private.owns_shop("shopId"));
create policy "Category: chủ quán sửa" on public."Category" for update to authenticated
  using (private.owns_shop("shopId")) with check (private.owns_shop("shopId"));
create policy "Category: chủ quán xoá" on public."Category" for delete to authenticated
  using (private.owns_shop("shopId"));

-- Món: khách chỉ thấy món đang hiện; chủ quán thấy cả món ẩn.
grant select, insert, update, delete on public."Product" to authenticated;
create policy "Product: xem" on public."Product" for select to authenticated
  using (visible or private.owns_shop(private.product_shop(id)));
create policy "Product: chủ quán thêm" on public."Product" for insert to authenticated
  with check (exists (select 1 from public."Category" c where c.id = "categoryId" and private.owns_shop(c."shopId")));
create policy "Product: chủ quán sửa" on public."Product" for update to authenticated
  using (private.owns_shop(private.product_shop(id)))
  with check (exists (select 1 from public."Category" c where c.id = "categoryId" and private.owns_shop(c."shopId")));
create policy "Product: chủ quán xoá" on public."Product" for delete to authenticated
  using (private.owns_shop(private.product_shop(id)));

-- Giá theo size, nhiệt độ, mức đường: theo quyền của món.
grant select, insert, update, delete on public."ProductSize", public."ProductTemperature", public."ProductSugar" to authenticated;
create policy "ProductSize: xem" on public."ProductSize" for select to authenticated
  using (private.can_see_product("productId"));
create policy "ProductSize: chủ quán ghi" on public."ProductSize" for all to authenticated
  using (private.owns_shop(private.product_shop("productId")))
  with check (private.owns_shop(private.product_shop("productId")));
create policy "ProductTemperature: xem" on public."ProductTemperature" for select to authenticated
  using (private.can_see_product("productId"));
create policy "ProductTemperature: chủ quán ghi" on public."ProductTemperature" for all to authenticated
  using (private.owns_shop(private.product_shop("productId")))
  with check (private.owns_shop(private.product_shop("productId")));
create policy "ProductSugar: xem" on public."ProductSugar" for select to authenticated
  using (private.can_see_product("productId"));
create policy "ProductSugar: chủ quán ghi" on public."ProductSugar" for all to authenticated
  using (private.owns_shop(private.product_shop("productId")))
  with check (private.owns_shop(private.product_shop("productId")));

-- Topping: khách thấy topping còn hàng; chủ quán thêm, sửa, bật tắt. Không xoá.
grant select, insert, update on public."Topping" to authenticated;
create policy "Topping: xem" on public."Topping" for select to authenticated
  using (available or private.owns_shop("shopId"));
create policy "Topping: chủ quán thêm" on public."Topping" for insert to authenticated
  with check (private.owns_shop("shopId"));
create policy "Topping: chủ quán sửa" on public."Topping" for update to authenticated
  using (private.owns_shop("shopId")) with check (private.owns_shop("shopId"));

-- Voucher và banner: khách thấy cái đang bật; chủ quán quản lý.
grant select, insert, update, delete on public."Voucher", public."Banner", public."ShopPaymentQR" to authenticated;
create policy "Voucher: xem" on public."Voucher" for select to authenticated
  using (active or private.owns_shop("shopId"));
create policy "Voucher: chủ quán ghi" on public."Voucher" for all to authenticated
  using (private.owns_shop("shopId")) with check (private.owns_shop("shopId"));
create policy "Banner: xem" on public."Banner" for select to authenticated
  using (active or private.owns_shop("shopId"));
create policy "Banner: chủ quán ghi" on public."Banner" for all to authenticated
  using (private.owns_shop("shopId")) with check (private.owns_shop("shopId"));

-- QR thanh toán: khách cần xem để chuyển tiền.
create policy "ShopPaymentQR: xem" on public."ShopPaymentQR" for select to authenticated using (true);
create policy "ShopPaymentQR: chủ quán ghi" on public."ShopPaymentQR" for all to authenticated
  using (private.owns_shop("shopId")) with check (private.owns_shop("shopId"));

-- Đơn và các bảng con: khách đặt đơn và chủ quán nhận đơn được xem. Không ghi trực tiếp:
-- tạo đơn qua Edge Function place-order; đổi trạng thái đơn, xác nhận tiền sẽ có hàm riêng ở migration sau.
grant select on public."Order", public."OrderItem", public."OrderItemTopping",
  public."Payment", public."OrderStatusHistory" to authenticated;
create policy "Order: xem" on public."Order" for select to authenticated
  using (private.is_me("customerId") or private.owns_shop("shopId"));
create policy "OrderItem: xem" on public."OrderItem" for select to authenticated
  using (private.can_see_order("orderId"));
create policy "OrderItemTopping: xem" on public."OrderItemTopping" for select to authenticated
  using (exists (select 1 from public."OrderItem" i where i."lineId" = "OrderItemTopping"."lineId"
                 and private.can_see_order(i."orderId")));
create policy "Payment: xem" on public."Payment" for select to authenticated
  using (private.can_see_order("orderId"));
create policy "OrderStatusHistory: xem" on public."OrderStatusHistory" for select to authenticated
  using (private.can_see_order("orderId"));

-- Đánh giá: khách đánh giá đơn đã hoàn tất của mình, mỗi đơn một lần (unique orderId).
grant select, insert on public."Review", public."ReviewImage", public."ReviewTag" to authenticated;
create policy "Review: xem" on public."Review" for select to authenticated
  using (private.can_see_order("orderId"));
create policy "Review: khách đánh giá đơn đã xong" on public."Review" for insert to authenticated
  with check (exists (select 1 from public."Order" o where o."orderId" = "Review"."orderId"
                      and o.status = 'COMPLETED' and private.is_me(o."customerId")));
create policy "ReviewImage: xem" on public."ReviewImage" for select to authenticated
  using (exists (select 1 from public."Review" r where r."reviewId" = "ReviewImage"."reviewId"
                 and private.can_see_order(r."orderId")));
create policy "ReviewImage: khách thêm" on public."ReviewImage" for insert to authenticated
  with check (exists (select 1 from public."Review" r join public."Order" o on o."orderId" = r."orderId"
                      where r."reviewId" = "ReviewImage"."reviewId" and private.is_me(o."customerId")));
create policy "ReviewTag: xem" on public."ReviewTag" for select to authenticated
  using (exists (select 1 from public."Review" r where r."reviewId" = "ReviewTag"."reviewId"
                 and private.can_see_order(r."orderId")));
create policy "ReviewTag: khách thêm" on public."ReviewTag" for insert to authenticated
  with check (exists (select 1 from public."Review" r join public."Order" o on o."orderId" = r."orderId"
                      where r."reviewId" = "ReviewTag"."reviewId" and private.is_me(o."customerId")));

-- Thông báo: người nhận xem và đánh dấu đã đọc. Hệ thống tạo thông báo.
grant select, update ("isRead") on public."Notification" to authenticated;
create policy "Notification: xem của mình" on public."Notification" for select to authenticated
  using (private.is_me("recipientId"));
create policy "Notification: đánh dấu đã đọc" on public."Notification" for update to authenticated
  using (private.is_me("recipientId")) with check (private.is_me("recipientId"));

-- Tạo hồ sơ, vào bàn, đặt đơn: Edge Function create-my-profile, join-table, place-order
-- (supabase/functions/). Chúng nối thẳng database bằng quyền máy chủ nên không bị RLS chặn.
