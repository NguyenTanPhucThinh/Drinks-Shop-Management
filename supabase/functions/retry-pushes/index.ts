// Gửi lại thông báo đẩy còn trong hàng đợi "push" (notify() gửi ngay chưa được). Supabase Cron gọi mỗi phút
// bằng secret key trên header apikey (migration 20261225000000), không có JWT người dùng nên tắt verify_jwt
// trong config.jsonc. Tin đọc ra bị ẩn 60 giây; gửi lỗi thì để nguyên cho lần sau, đã đọc 5 lần thì archive.
// Trả: {"sent", "kept", "archived", "dropped"} (số tin).
import { withSupabase } from 'npm:@supabase/server@1.10.0'
import { db } from '../_shared/server.ts'
import { type Notice, sendPush } from '../_shared/push.ts'

const MAX_READS = 5

Deno.serve(withSupabase({ auth: 'secret' }, async () => {
  const counts = { sent: 0, kept: 0, archived: 0, dropped: 0 }
  const messages = await db`select msg_id, read_ct, message from pgmq.read('push', 60, 50)`
  for (const { msg_id, read_ct, message } of messages) {
    const [notice] = await db<Notice[]>`
      select "notificationId", "recipientId", "recipientType", category, type, title, body, "createdAt",
             "referenceType", "referenceId"
      from public."Notification" where "notificationId" = ${message.notificationId ?? ''}`
    let outcome: keyof typeof counts
    if (!notice) outcome = 'dropped' // người nhận đã xoá thông báo
    else if (await sendPush(notice).catch((e) => (console.error(e), false))) outcome = 'sent'
    else outcome = read_ct >= MAX_READS ? 'archived' : 'kept'
    if (outcome === 'archived') await db`select pgmq.archive('push', ${msg_id}::bigint)`
    else if (outcome !== 'kept') await db`select pgmq.delete('push', ${msg_id}::bigint)`
    counts[outcome]++
  }
  return Response.json(counts)
}))
