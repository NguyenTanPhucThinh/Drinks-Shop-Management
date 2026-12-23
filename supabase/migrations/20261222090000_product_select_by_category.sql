-- Chủ quán tạo món đang ẩn bị chặn (42501): app lưu món rồi đọc lại dòng vừa lưu, mà
-- private.product_shop(id) tra lại bảng Product nên chưa thấy dòng mới, không nhận ra chủ quán.
-- Tra quán qua "categoryId" của chính dòng đó thì không cần đọc lại bảng Product.
drop policy "Product: xem" on public."Product";
create policy "Product: xem" on public."Product" for select to authenticated
  using (visible or exists (
    select 1 from public."Category" c where c.id = "categoryId" and private.owns_shop(c."shopId")));
