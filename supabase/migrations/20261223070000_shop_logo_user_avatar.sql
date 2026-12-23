-- Logo quán và ảnh đại diện (chốt 23/12/2026). Lưu địa chỉ ảnh đã tải lên kho; NULL = chưa có ảnh.
-- Chỉ nhận ảnh trong đúng thư mục của mình ở kho của project, để chủ quán không gắn ảnh lạ từ nơi khác
-- vào trang mọi khách đều thấy. Logo ở kho công khai "catalog" (thư mục "<shopId>/").
alter table public."Shop" add column "logoUrl" text
  check ("logoUrl" like '%/storage/v1/object/public/catalog/' || id || '/%');
alter table public."User" add column "avatarUrl" text
  check ("avatarUrl" like '%/storage/v1/object/public/avatars/' || id || '/%');
grant update ("logoUrl") on public."Shop" to authenticated;
grant update ("avatarUrl") on public."User" to authenticated;

-- Ảnh đại diện: kho công khai như "reviews" (ai có địa chỉ mới xem được, tên file ngẫu nhiên).
-- Mỗi người chỉ ghi, xoá trong thư mục "<User.id>/" của hồ sơ mình.
insert into storage.buckets (id, name, public, file_size_limit, allowed_mime_types)
values ('avatars', 'avatars', true, 5242880, array['image/jpeg'])
on conflict (id) do nothing;

create policy "avatars: tải ảnh của mình" on storage.objects for insert to authenticated
  with check (bucket_id = 'avatars' and private.is_me((storage.foldername(name))[1]));
create policy "avatars: xem ảnh của mình" on storage.objects for select to authenticated
  using (bucket_id = 'avatars' and private.is_me((storage.foldername(name))[1]));
create policy "avatars: xoá ảnh của mình" on storage.objects for delete to authenticated
  using (bucket_id = 'avatars' and private.is_me((storage.foldername(name))[1]));
