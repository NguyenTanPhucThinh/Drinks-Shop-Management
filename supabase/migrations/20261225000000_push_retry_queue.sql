-- Hàng đợi gửi lại thông báo đẩy (chốt 25/12/2026, Supabase Queues).
-- notify() đưa {notificationId} vào hàng đợi "push" cùng transaction với dòng Notification; gửi được ngay thì xoá tin.
-- Tin còn sót được Edge Function retry-pushes gửi lại; Cron gọi hàm mỗi phút.
-- Tài liệu: https://supabase.com/docs/guides/queues , https://supabase.com/docs/guides/functions/schedule-functions
create extension if not exists pgmq;
create extension if not exists pg_net with schema extensions;

select pgmq.create('push');

-- Địa chỉ project và secret key nằm trong Vault, người dùng tự tạo trên project thật (không commit):
--   select vault.create_secret('<URL project>', 'project_url');
--   select vault.create_secret('<secret key>', 'secret_key');
-- Chưa có thì job không gọi gì (máy cục bộ, project mới).
select cron.schedule('retry-pushes', '* * * * *', $$
  select net.http_post(
    url := (select decrypted_secret from vault.decrypted_secrets where name = 'project_url') || '/functions/v1/retry-pushes',
    headers := jsonb_build_object('Content-Type', 'application/json',
      'apikey', (select decrypted_secret from vault.decrypted_secrets where name = 'secret_key')),
    body := '{}'::jsonb)
  where exists (select 1 from vault.decrypted_secrets where name = 'project_url')
    and exists (select 1 from vault.decrypted_secrets where name = 'secret_key')
$$);
