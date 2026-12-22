-- Bàn đang phục vụ (còn TableSession chưa có leftAt) thì không sửa số bàn, khu vực, tạm ngưng:
-- người bán phải dọn bàn trước (clear-table). Trước đây chỉ app chặn; trigger này chặn cả khi gọi REST thẳng.
-- Mã lỗi DT001 để app đổi thành câu tiếng Việt (SupabaseTables.save).
create or replace function private.block_editing_occupied_table() returns trigger
language plpgsql security definer set search_path = '' as $$
begin
  if (new."tableNumber", new.area, new.active, new."shopId")
       is distinct from (old."tableNumber", old.area, old.active, old."shopId")
     and exists (select 1 from public."TableSession" s where s."tableId" = old.id and s."leftAt" is null) then
    raise exception 'Bàn đang phục vụ, hãy dọn bàn trước' using errcode = 'DT001';
  end if;
  return new;
end;
$$;

create trigger "DiningTable_block_editing_occupied" before update on public."DiningTable"
  for each row execute function private.block_editing_occupied_table();
