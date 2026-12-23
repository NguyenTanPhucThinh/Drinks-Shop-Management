-- Ảnh món, banner, QR thanh toán (giai đoạn 2b). Kho công khai: ai có địa chỉ ảnh đều xem được,
-- vì đó là ảnh quán muốn khách thấy. Tải lên, xoá vẫn qua RLS: chủ quán chỉ ghi trong thư mục
-- "<shopId>/" của quán mình. App thu nhỏ ảnh về JPEG trước khi tải lên.
insert into storage.buckets (id, name, public, file_size_limit, allowed_mime_types)
values ('catalog', 'catalog', true, 5242880, array['image/jpeg'])
on conflict (id) do nothing;

create policy "catalog: chủ quán tải ảnh lên" on storage.objects for insert to authenticated
  with check (bucket_id = 'catalog' and private.owns_shop((storage.foldername(name))[1]));
-- Xoá cần cả quyền xem dòng đó. Khách xem ảnh qua địa chỉ công khai, không cần chính sách này.
create policy "catalog: chủ quán xem ảnh của quán" on storage.objects for select to authenticated
  using (bucket_id = 'catalog' and private.owns_shop((storage.foldername(name))[1]));
create policy "catalog: chủ quán xoá ảnh" on storage.objects for delete to authenticated
  using (bucket_id = 'catalog' and private.owns_shop((storage.foldername(name))[1]));
