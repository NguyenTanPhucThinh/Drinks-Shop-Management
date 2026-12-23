-- Trang chủ khách: "Món mới" (thêm hôm nay) và "Món tiêu biểu" (nhiều sao nhất).

-- Lúc tạo món. Món có từ trước nhận 0 để không bị coi là món mới.
alter table public."Product" add column "createdAt" bigint not null default 0;
alter table public."Product" alter column "createdAt" set default private.now_ms();

-- Điểm sao của món, cùng quy tắc với thống kê người bán: trung bình sao của các đơn có món đó,
-- món lặp trong một đơn chỉ tính một lần. Bảng riêng, chỉ đọc với app, để chủ quán không tự sửa điểm
-- (chủ quán được sửa bảng Product). Khách không đọc được Review của người khác nhưng đọc được con số này.
create table public."ProductRating" (
  "productId" text primary key references public."Product" (id) on delete cascade,
  rating      numeric(3, 2) not null,
  "reviewCount" integer not null
);
alter table public."ProductRating" enable row level security;
grant select on public."ProductRating" to authenticated;
create policy "ProductRating: xem" on public."ProductRating" for select to authenticated using (true);

create function private.refresh_product_rating(order_id text) returns void
language sql security definer set search_path = '' as $$
  insert into public."ProductRating" ("productId", rating, "reviewCount")
  select p.pid, avg(r.rating), count(*)
  from (select distinct "productId" as pid from public."OrderItem"
        where "orderId" = order_id and "productId" is not null) p
  join public."Review" r on exists (select 1 from public."OrderItem" oi
                                    where oi."orderId" = r."orderId" and oi."productId" = p.pid)
  group by p.pid
  on conflict ("productId") do update set rating = excluded.rating, "reviewCount" = excluded."reviewCount";
$$;
revoke execute on function private.refresh_product_rating(text) from public, anon, authenticated;

create function private.review_changed() returns trigger
language plpgsql security definer set search_path = '' as $$
begin
  perform private.refresh_product_rating(new."orderId");
  return null;
end $$;
revoke execute on function private.review_changed() from public, anon, authenticated;

create trigger "Review_refresh_product_rating" after insert on public."Review"
  for each row execute function private.review_changed();

-- Điểm cho các đánh giá đã có.
select private.refresh_product_rating(o) from (select distinct "orderId" as o from public."Review") x;
