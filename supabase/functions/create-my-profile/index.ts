// Mở hồ sơ theo tab đang chọn; chưa có thì tạo (đăng ký, hoặc lần đầu đăng nhập Google).
// Hồ sơ người bán có luôn một quán trống với mã riêng.
// Gửi: {"role": "BUYER"|"SELLER", "fullName": "...", "phone": "..." (tuỳ chọn)}. Trả: dòng "User".
import { Refusal, serve, text } from '../_shared/server.ts'

serve(async (tx, uid, body) => {
  const role = text(body.role)
  if (role !== 'BUYER' && role !== 'SELLER') throw new Refusal('Vai trò không hợp lệ')
  const find = () => tx`select * from public."User" where "authUserId" = ${uid} and role = ${role}`

  const [existing] = await find()
  if (existing) return existing
  const fullName = text(body.fullName)
  if (!fullName) throw new Refusal('Vui lòng nhập họ tên')

  const [account] = await tx`select email from auth.users where id = ${uid}`
  const [user] = await tx`
    insert into public."User" ${tx({
      fullName,
      email: text(account?.email).toLowerCase(),
      authUserId: uid,
      phone: text(body.phone) || null,
      role,
    })}
    on conflict ("authUserId", role) do nothing
    returning *`
  if (!user) return (await find())[0] // Hai lần bấm cùng lúc: lần kia đã tạo.

  if (role === 'SELLER') {
    let code: string
    do {
      code = 'TS-' + String(Math.floor(Math.random() * 10000)).padStart(4, '0')
    } while ((await tx`select 1 from public."Shop" where code = ${code}`).length > 0)
    await tx`insert into public."Shop" ${tx({
      ownerId: user.id,
      code,
      name: 'Quán của ' + user.fullName,
      phone: user.phone ?? '',
      email: user.email,
    })}`
  }
  return user
})
