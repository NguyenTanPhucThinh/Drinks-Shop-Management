-- Tự đóng phiên ngồi bàn (chốt 23/12/2026): 2 tiếng không hoạt động thì đóng, khách phải quét lại.
-- Hoạt động = lúc vào bàn hoặc lúc đặt đơn gần nhất trong phiên. Phiên còn đơn chưa xong (chờ, đang pha)
-- thì giữ, giống luật dọn bàn. Đóng phiên thì Realtime báo app khách như khi người bán dọn bàn.
-- Chạy mỗi 5 phút bằng Supabase Cron: https://supabase.com/docs/guides/cron/install
create extension if not exists pg_cron with schema pg_catalog;
grant usage on schema cron to postgres;
grant all privileges on all tables in schema cron to postgres;

create or replace function private.close_idle_table_sessions() returns integer
language sql security definer set search_path = '' as $$
  with closed as (
    update public."TableSession" s set "leftAt" = private.now_ms()
    where s."leftAt" is null
      and greatest(s."joinedAt", coalesce(
            (select max(o."createdAt") from public."Order" o where o."tableSessionId" = s.id), 0))
          < private.now_ms() - 2 * 60 * 60 * 1000
      and not exists (select 1 from public."Order" o where o."tableSessionId" = s.id
                      and o.status in ('PENDING', 'ACCEPTED', 'PREPARING', 'READY'))
    returning 1
  )
  select count(*)::integer from closed
$$;
revoke execute on function private.close_idle_table_sessions() from public, anon, authenticated;

select cron.schedule('close-idle-table-sessions', '*/5 * * * *', 'select private.close_idle_table_sessions()');
