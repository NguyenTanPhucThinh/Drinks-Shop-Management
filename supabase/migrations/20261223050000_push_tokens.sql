-- Thông báo đẩy FCM khi app đã đóng. Mỗi máy (mã FCM) gắn với hồ sơ đang đăng nhập trên máy đó;
-- đăng nhập tài khoản khác thì mã chuyển sang hồ sơ mới, mã FCM báo hỏng thì xoá. Chỉ Edge Function
-- register-push-token ghi và Edge Function gửi thông báo đọc bảng này: app không đọc, không ghi qua REST.
create table public."PushToken" (
  token       text primary key check (btrim(token) <> ''),
  "userId"    text not null references public."User" (id) on delete cascade,
  "updatedAt" bigint not null default private.now_ms()
);
create index "PushToken_userId_idx" on public."PushToken" ("userId");
alter table public."PushToken" enable row level security;
