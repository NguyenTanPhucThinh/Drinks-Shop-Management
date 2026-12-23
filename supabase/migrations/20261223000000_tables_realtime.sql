-- Giai đoạn 3a: app nghe thay đổi của bàn và phiên ngồi bàn qua Supabase Realtime (Postgres Changes).
-- Realtime vẫn theo RLS: chủ quán chỉ nhận bàn, phiên của quán mình; khách chỉ nhận phiên của mình.
alter publication supabase_realtime add table public."DiningTable", public."TableSession";
