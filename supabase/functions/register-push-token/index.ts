// Gắn mã FCM của máy với hồ sơ đang đăng nhập (đăng nhập, mở app, Firebase đổi mã).
// Gửi: {"token", "userId": User.id của hồ sơ đang đăng nhập}. Không có đường gỡ: lúc đăng xuất phiên đã xoá,
// app xoá mã ở Firebase, lần đẩy sau FCM báo mã hỏng thì _shared/push.ts xoá dòng.
// Một máy chỉ nhận thông báo của một hồ sơ: gắn lại thì mã chuyển khỏi hồ sơ cũ.
import { Refusal, serve, text } from '../_shared/server.ts'

serve(async (tx, uid, body) => {
  const token = text(body.token)
  if (token === '') throw new Refusal('Thiếu mã thông báo của máy')
  const [user] = await tx`select id from public."User" where id = ${text(body.userId)} and "authUserId" = ${uid}`
  if (!user) throw new Refusal('Không tìm thấy hồ sơ của tài khoản này', 401)
  await tx`
    insert into public."PushToken" ${tx({ token, userId: user.id, updatedAt: Date.now() })}
    on conflict (token) do update set "userId" = excluded."userId", "updatedAt" = excluded."updatedAt"`
  return { registered: true }
})
