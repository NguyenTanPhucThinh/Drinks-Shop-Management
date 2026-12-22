// Thông báo trong app (bảng Notification) kèm thông báo đẩy FCM tới máy của người nhận khi app đã đóng.
// Gửi tin dạng data (không có phần notification) để app tự hiện qua OrderSystemNotifications.arrived,
// cùng mã hiển thị với Realtime nên không hiện trùng. Chưa đặt secret FIREBASE_SERVICE_ACCOUNT
// (file khoá service account của Firebase, mã hoá base64 để giữ nguyên các dòng; JSON thường cũng nhận)
// thì chỉ lưu thông báo, không đẩy.
// Theo https://supabase.com/docs/guides/functions/examples/push-notifications (mục Firebase Cloud Messaging)
// và https://firebase.google.com/docs/reference/fcm/rest/v1/projects.messages.
import { JWT } from 'npm:google-auth-library@9'
import { db, type Later, type Tx } from './server.ts'

export interface Notice {
  notificationId: string
  recipientId: string
  recipientType: 'BUYER' | 'SELLER'
  category: 'ORDER' | 'SYSTEM'
  type: string
  title: string
  body: string
  createdAt: number
  referenceType: string
  referenceId: string
}

/** Lưu thông báo; id đã có thì bỏ qua và không đẩy lại. Đẩy chạy sau khi transaction lưu xong. */
export async function notify(tx: Tx, later: Later, notice: Notice) {
  const [row] = await tx`
    insert into public."Notification" ${tx(notice)} on conflict ("notificationId") do nothing
    returning "notificationId"`
  if (row) later(() => push(notice))
}

async function push(notice: Notice) {
  const raw = Deno.env.get('FIREBASE_SERVICE_ACCOUNT')
  if (!raw) return
  const tokens = await db`select token from public."PushToken" where "userId" = ${notice.recipientId}`
  if (tokens.length === 0) return
  const account = JSON.parse(raw.trim().startsWith('{') ? raw : new TextDecoder().decode(
    Uint8Array.from(atob(raw.trim()), (c) => c.charCodeAt(0))))
  const client = new JWT({
    email: account.client_email,
    key: account.private_key,
    scopes: ['https://www.googleapis.com/auth/firebase.messaging'],
  })
  const { access_token } = await client.authorize()
  // FCM chỉ nhận giá trị chuỗi trong data.
  const data = Object.fromEntries(Object.entries(notice).map(([k, v]) => [k, String(v)]))
  for (const { token } of tokens) {
    const res = await fetch(`https://fcm.googleapis.com/v1/projects/${account.project_id}/messages:send`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json', Authorization: `Bearer ${access_token}` },
      body: JSON.stringify({ message: { token, data, android: { priority: 'HIGH' } } }),
    })
    if (res.ok) continue
    // shortcut: mã máy coi như hết hạn khi FCM trả 404 (suy luận, tài liệu đã đọc không ghi rõ mã lỗi);
    // nếu thấy máy vẫn mất thông báo thì xem lại danh sách lỗi của FCM.
    if (res.status === 404) await db`delete from public."PushToken" where token = ${token}`
    else console.error('FCM', res.status, await res.text())
  }
}
