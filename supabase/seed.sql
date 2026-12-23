-- Dữ liệu mẫu: giống dữ liệu có sẵn trong app (ShopMockData, MockData, HomeMockData, LocalAuthRepository).
-- Chạy lại nhiều lần được: dòng đã có thì giữ nguyên (on conflict do nothing).
--
-- Tài khoản đăng nhập phải tạo trước bằng Supabase Auth (Dashboard → Authentication → Add user),
-- vì tài khoản tạo bằng SQL không có mật khẩu (tài liệu Supabase, "Local development workflow").
-- Email nào chưa có tài khoản thì phần dữ liệu của email đó được bỏ qua; dòng cuối liệt kê các email còn thiếu.
-- Chạy seed TRƯỚC khi chủ quán đăng nhập app lần đầu: nếu create-my-profile đã tạo quán mới cho họ
-- thì quán abc/xyz không tạo được nữa (mỗi chủ một quán).
--
-- Không có bàn và voucher tạo sẵn: người bán tự tạo (quyết định trong MEMORY.md).

-- 1. Hồ sơ, gắn với tài khoản Auth theo email.
insert into public."User" (id, "fullName", email, "authUserId", phone, role)
select v.id, v."fullName", v.email, u.id, v.phone, v.role
from (values
  ('buyer-demo',    'Khách Demo',     'demo@uit.edu.vn',    '0900000000', 'BUYER'),
  ('seller-demo',   'Chủ quán Demo',  'seller@uit.edu.vn',  '0911111111', 'SELLER'),
  ('seller-demo-2', 'Chủ quán Demo 2', 'seller2@uit.edu.vn', '0922222222', 'SELLER')
) as v (id, "fullName", email, phone, role)
join auth.users u on lower(u.email) = v.email
on conflict do nothing;

-- 2. Hai quán. Quán xyz bắt đầu trống, chủ quán tự tạo danh mục, món, bàn.
insert into public."Shop" (id, "ownerId", code, name, address, hours, phone, email)
select v.id, o.id, v.code, v.name, v.address, '07:00 - 22:00', coalesce(o.phone, ''), o.email
from (values
  ('abc', 'seller-demo',   'TS-0123', 'Quán Trà Sữa ABC', '12 Võ Văn Ngân, Thủ Đức, TP.HCM'),
  ('xyz', 'seller-demo-2', 'TS-0456', 'Quán Trà Sữa XYZ', 'Khu phố 6, Linh Trung, Thủ Đức, TP.HCM')
) as v (id, owner, code, name, address)
join public."User" o on o.id = v.owner
on conflict do nothing;

-- 3. Menu quán abc.
insert into public."Category" (id, "shopId", name)
select v.id, s.id, v.name
from (values ('milk_tea', 'Trà sữa'), ('fruit_tea', 'Trà trái cây'), ('coffee', 'Cà phê')) as v (id, name)
join public."Shop" s on s.id = 'abc'
on conflict do nothing;

insert into public."Product" (id, "categoryId", name, description, "imageUrl")
select v.id, c.id, v.name, v.description, v.image
from (values
  ('milk_tea',    'milk_tea',  'Trà sữa trân châu',    'Trà sữa thơm béo cùng trân châu dai mềm.', 'home_milk_tea'),
  ('matcha',      'milk_tea',  'Matcha đá xay',        'Matcha xanh mát, vị trà thanh dịu.',       'home_matcha'),
  ('peach_tea',   'fruit_tea', 'Trà đào cam sả',       'Trà đào tươi mát với cam và sả.',          'home_peach_tea'),
  ('salt_coffee', 'coffee',    'Cà phê muối',          'Cà phê đậm đà phủ kem muối.',              'home_salt_coffee'),
  ('classic_tea', 'milk_tea',  'Trà sữa truyền thống', 'Trà sữa nguyên bản.',                      'home_milk_tea')
) as v (id, category, name, description, image)
join public."Category" c on c.id = v.category
on conflict do nothing;

-- Giá size S theo app; M và L cộng thêm như Size.M (5.000đ) và Size.L (10.000đ).
insert into public."ProductSize" ("productId", size, price)
select p.id, s.size, v.price + s.extra
from (values ('milk_tea', 35000), ('matcha', 39000), ('peach_tea', 42000),
             ('salt_coffee', 39000), ('classic_tea', 30000)) as v (id, price)
join public."Product" p on p.id = v.id
cross join (values ('S', 0), ('M', 5000), ('L', 10000)) as s (size, extra)
on conflict do nothing;

-- Món mẫu bán cả đá và nóng, đủ mức đường (giống constructor mặc định của Product).
insert into public."ProductTemperature" ("productId", temperature)
select p.id, t.temperature
from public."Product" p
cross join (values ('ICED'), ('HOT')) as t (temperature)
where p.id in ('milk_tea', 'matcha', 'peach_tea', 'salt_coffee', 'classic_tea')
on conflict do nothing;

insert into public."ProductSugar" ("productId", "sugarPercent")
select p.id, s.percent
from public."Product" p
cross join (values (0), (30), (50), (70), (100)) as s (percent)
where p.id in ('milk_tea', 'matcha', 'peach_tea', 'salt_coffee', 'classic_tea')
on conflict do nothing;

insert into public."Topping" (id, "shopId", name, price)
select v.id, s.id, v.name, v.price
from (values ('black_pearl', 'Trân châu đen', 5000), ('egg_pudding', 'Pudding trứng', 7000)) as v (id, name, price)
join public."Shop" s on s.id = 'abc'
on conflict do nothing;

insert into public."Banner" (id, "shopId", "imageKey", title, subtitle, "sortOrder")
select v.id, s.id, v.image, v.title, v.subtitle, v.sort
from (values
  ('banner_default_1', 'home_banner_tea',   'Giảm 50% đồ uống', 'Khám phá voucher của bạn',   0),
  ('banner_default_2', 'home_banner_peach', 'Mua 1 tặng 1',     'Thêm niềm vui, thêm ưu đãi', 1)
) as v (id, image, title, subtitle, sort)
join public."Shop" s on s.id = 'abc'
on conflict do nothing;

-- Email chưa có tài khoản Auth (rỗng = đủ cả ba).
select v.email as "Chưa có tài khoản Auth"
from (values ('demo@uit.edu.vn'), ('seller@uit.edu.vn'), ('seller2@uit.edu.vn')) as v (email)
where not exists (select 1 from auth.users u where lower(u.email) = v.email);
