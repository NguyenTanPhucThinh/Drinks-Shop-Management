# Hàng đợi gửi lại thông báo đẩy — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Tin đẩy FCM gửi lỗi được gửi lại tự động qua hàng đợi `pgmq`, không chậm hơn khi gửi được ngay.

**Architecture:** `notify()` đưa `{notificationId}` vào hàng đợi `push` trong cùng transaction với `insert Notification`, rồi vẫn gửi ngay sau transaction và xoá tin nếu xong. Supabase Cron mỗi phút gọi Edge Function `retry-pushes` (chỉ nhận secret key) để gửi lại tin còn sót; quá 5 lần đọc thì archive.

**Tech Stack:** Postgres extensions `pgmq`, `pg_net`, `pg_cron`; Supabase Vault; Edge Function Deno + `postgres` + `@supabase/server` (`auth: 'secret'`).

**Spec:** `docs/superpowers/specs/2026-12-25-push-retry-queue-design.md`

## Global Constraints

- Không đổi app Android, không đổi Realtime, không thêm máy chủ ngoài Supabase.
- Secret key và địa chỉ project chỉ nằm trong Vault (tên `project_url`, `secret_key`), người dùng tự tạo; không commit.
- Không commit/push khi người dùng chưa bảo. Người dùng tự `db push --remote` và `functions deploy`.
- Hằng số: hàng đợi `push`; ẩn tin 60 giây (khi gửi vào và khi đọc); đọc tối đa 50 tin/lần; archive khi `read_ct >= 5` mà vẫn lỗi; Cron `* * * * *`.

## Review Focus

1. Người nhận không có `PushToken` nào → tin phải được xoá, không nằm mãi trong hàng đợi (test ở Task 3).
2. Người dùng đã vuốt xoá thông báo trước khi gửi lại → xoá tin, không gửi (test ở Task 3).
3. Vault chưa có secret (project mới, máy cục bộ) → job Cron không gọi HTTP, không lỗi mỗi phút (kiểm ở Task 1).
4. Thông báo trùng id (`on conflict do nothing`) → không đưa tin thứ hai vào hàng đợi (giữ điều kiện `if (row)`, Task 2).
5. Gọi `retry-pushes` bằng publishable key hoặc JWT người dùng → 401 (test ở Task 3).

---

### Task 1: Migration hàng đợi + lịch Cron + cấu hình hàm

**Files:**
- Create: `supabase/migrations/20261225000000_push_retry_queue.sql`
- Modify: `supabase/config.jsonc` (thêm `"functions": { "retry-pushes": { "verify_jwt": false } }`)
- Test: `supabase/tests/push_test.mjs`

**Interfaces:**
- Produces: hàng đợi `push` (bảng `pgmq.q_push`, `pgmq.a_push`); job Cron tên `retry-pushes`.

- [ ] **Step 1: Thêm ca test** vào đầu phần kiểm của `push_test.mjs`:
  `check('có hàng đợi push', sql("select count(*) from pgmq.list_queues() where queue_name='push'") === '1')`
  `check('có lịch Cron retry-pushes', sql("select count(*) from cron.job where jobname='retry-pushes'") === '1')`
- [ ] **Step 2: Viết migration**: `create extension if not exists pgmq; create extension if not exists pg_net with schema extensions;` `select pgmq.create('push');`
  `cron.schedule('retry-pushes', '* * * * *', $$ ... $$)`: chỉ gọi `net.http_post` khi Vault có đủ `project_url` và `secret_key`
  (`url := project_url || '/functions/v1/retry-pushes'`, header `apikey` = secret_key, `Content-Type: application/json`, body `{}`).
- [ ] **Step 3: Chạy** `npx supabase db reset` rồi `node supabase/tests/push_test.mjs supabase/tests/local.env` → 2 ca mới OK.
  Kiểm thêm sau 1 phút: `select count(*) from net._http_response` không tăng (Vault cục bộ trống, Review Focus 3).

### Task 2: `notify()` đưa tin vào hàng đợi, gửi ngay xong thì xoá

**Files:**
- Modify: `supabase/functions/_shared/push.ts`
- Test: `supabase/tests/push_test.mjs`

**Interfaces:**
- Produces: `export async function sendPush(notice: Notice): Promise<boolean>` — `true` khi không còn gì phải gửi
  (không có service account, không có mã máy, mọi máy OK hoặc 404 đã xoá mã); `false` khi có máy lỗi khác hoặc ném lỗi.
  (Đổi tên từ `push`, giữ nguyên thân, thêm giá trị trả về.)
- `notify(tx, later, notice)` giữ chữ ký.

- [ ] **Step 1: Thêm ca test** sau ca "thông báo vẫn được lưu": với khoá FCM giả, tin của thông báo đặt đơn còn trong hàng đợi:
  `sql(\`select count(*) from pgmq.q_push where message->>'notificationId' = (select "notificationId" from public."Notification" where "referenceId"='${orderId}')\`) === '1'`
- [ ] **Step 2: Chạy test** → FAIL (chưa có tin).
- [ ] **Step 3: Sửa `notify()`**: trong `if (row)`, `select pgmq.send('push', jsonb, 60)` bằng `tx` lấy `msg_id`;
  `later` gọi `sendPush(notice)`, nếu `true` thì `db\`select pgmq.delete('push', ${msgId}::bigint)\``.
- [ ] **Step 4: Chạy lại** `push_test`, `orders_test`, `notifications_test`, `reviews_test` → ALL OK.

### Task 3: Edge Function `retry-pushes`

**Files:**
- Create: `supabase/functions/retry-pushes/index.ts`
- Test: `supabase/tests/push_test.mjs`

**Interfaces:**
- Consumes: `sendPush(notice): Promise<boolean>`, `db` từ `_shared/server.ts`, `Notice` từ `_shared/push.ts`.
- Produces: `POST /functions/v1/retry-pushes`, header `apikey: <secret key>`, trả `{ sent, kept, archived, dropped }` (số tin).

- [ ] **Step 1: Thêm ca test** (gọi thẳng bằng `env.SECRET_KEY`; làm tin hiện ngay bằng `select pgmq.set_vt('push', id, 0)`):
  - gọi bằng `PUBLISHABLE_KEY` → status 401; gọi bằng JWT khách → 401.
  - tin của đơn ở Task 2 (chủ quán có mã máy, khoá giả): sau 1 lần gọi vẫn còn trong `pgmq.q_push`, `read_ct` tăng.
  - gọi thêm tới khi `read_ct >= 5` → tin nằm trong `pgmq.a_push`, không còn trong `pgmq.q_push`.
  - đưa tay một tin cho người nhận không có `PushToken` → sau 1 lần gọi tin bị xoá (không ở `q_push`, không ở `a_push`).
  - đưa tay một tin có `notificationId` không tồn tại (đã xoá) → bị xoá.
- [ ] **Step 2: Chạy test** → FAIL (404 vì chưa có hàm).
- [ ] **Step 3: Viết hàm** bằng `withSupabase({ auth: 'secret' }, ...)`: `pgmq.read('push', 60, 50)`;
  mỗi tin: đọc dòng `Notification` theo id (không có → `pgmq.delete`, `dropped++`); `sendPush` true → delete (`sent++`);
  false và `read_ct >= 5` → `pgmq.archive` (`archived++`); còn lại để nguyên (`kept++`).
- [ ] **Step 4: Chạy** `npx supabase functions serve --env-file supabase/tests/functions.env` và `push_test` → ALL OK.

### Task 4: Tài liệu và việc của người dùng

**Files:**
- Modify: `supabase/tests/README.md` (không đổi số script), `MEMORY.md` (mục thông báo đẩy: hàng đợi, Vault, số ca test).

- [ ] **Step 1:** Ghi vào `MEMORY.md` quyết định và hai lệnh Vault người dùng phải chạy trên project thật:
  `select vault.create_secret('<URL project>', 'project_url'); select vault.create_secret('<secret key>', 'secret_key');`
- [ ] **Step 2:** Báo người dùng: `npx supabase db push --remote`, `npx supabase functions deploy` (cả `retry-pushes` và các hàm dùng `notify`).
