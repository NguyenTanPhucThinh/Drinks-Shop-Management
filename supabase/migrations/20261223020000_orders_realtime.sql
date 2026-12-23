-- Giai đoạn 3b: app nghe thay đổi của đơn và thanh toán qua Realtime (RLS vẫn lọc: khách chỉ nhận đơn
-- của mình, chủ quán chỉ nhận đơn của quán). Ghi đơn chỉ qua Edge Function place-order, update-order,
-- cancel-my-order.
alter publication supabase_realtime add table public."Order", public."Payment";
