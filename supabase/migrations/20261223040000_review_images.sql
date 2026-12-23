-- Ảnh đánh giá (giai đoạn 3d). Kho công khai như "catalog" (chốt 22/12/2026, cách A): ai có địa chỉ ảnh
-- đều xem được; địa chỉ chứa mã ngẫu nhiên nên không đoán được. Tải lên, xoá qua RLS: khách chỉ ghi trong
-- thư mục "<User.id>/" của hồ sơ người mua của mình. Đánh giá lưu qua Edge Function submit-review.
insert into storage.buckets (id, name, public, file_size_limit, allowed_mime_types)
values ('reviews', 'reviews', true, 5242880, array['image/jpeg'])
on conflict (id) do nothing;

create policy "reviews: khách tải ảnh lên" on storage.objects for insert to authenticated
  with check (bucket_id = 'reviews' and private.is_me((storage.foldername(name))[1]));
-- Xoá cần cả quyền xem dòng đó: app xoá ảnh đã tải lên khi gửi đánh giá thất bại.
create policy "reviews: khách xem ảnh của mình" on storage.objects for select to authenticated
  using (bucket_id = 'reviews' and private.is_me((storage.foldername(name))[1]));
create policy "reviews: khách xoá ảnh của mình" on storage.objects for delete to authenticated
  using (bucket_id = 'reviews' and private.is_me((storage.foldername(name))[1]));

-- Đánh giá chỉ ghi qua submit-review (cùng lúc ghi thẻ, ảnh và thông báo cho chủ quán), nên app
-- không còn được ghi thẳng ba bảng này qua REST. Quyền xem giữ nguyên.
revoke insert on public."Review", public."ReviewImage", public."ReviewTag" from authenticated;
drop policy "Review: khách đánh giá đơn đã xong" on public."Review";
drop policy "ReviewImage: khách thêm" on public."ReviewImage";
drop policy "ReviewTag: khách thêm" on public."ReviewTag";
