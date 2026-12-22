-- Giai đoạn 3c: app nghe thông báo mới qua Realtime (RLS vẫn lọc: mỗi người chỉ nhận thông báo của mình).
-- Thông báo do Edge Function tạo (place-order, update-order, cancel-my-order); app chỉ đọc và đánh dấu đã đọc.
alter publication supabase_realtime add table public."Notification";
