# Test Edge Function trên Supabase cục bộ

Mỗi script tự tạo tài khoản, quán, món mới nên chạy lại được nhiều lần, không cần dọn.

1. Bật Docker Desktop, rồi ở thư mục gốc repo:
   ```powershell
   npx supabase start
   npx supabase db reset
   npx supabase status -o env > supabase/tests/local.env
   ```
2. Mở một cửa sổ khác, để chạy suốt lúc test (runtime của `supabase start` không nạp lại code khi sửa file):
   ```powershell
   npx supabase functions serve --env-file supabase/tests/functions.env
   ```
3. Chạy từng script (Node 22 trở lên, vì dùng `WebSocket` có sẵn):
   ```powershell
   node supabase/tests/orders_test.mjs supabase/tests/local.env
   ```
   Các script: `tables_test`, `orders_test`, `notifications_test`, `reviews_test`, `push_test`, `pictures_test`.
   Mỗi script in `ALL OK` hoặc số ca `FAIL`.

`local.env` chứa khoá của Supabase cục bộ, đã nằm trong `.gitignore`. Script đọc database qua
`docker exec supabase_db_Drinks-Shop-Management psql`, nên tên thư mục repo phải giữ nguyên.
