// Người bán dọn bàn: kết thúc mọi phiên đang ngồi ở bàn, khách phải quét lại.
// Gửi: {"tableId": "...", "confirmed": true}. Giống SellerTableDetailFragment.clearTable trong app:
// bàn còn đơn chờ (PENDING, ACCEPTED) thì từ chối; còn đơn đang pha (PREPARING, READY) thì cần confirmed.
import { Refusal, serve, text } from '../_shared/server.ts'

serve(async (tx, uid, body) => {
  const [table] = await tx`
    select t.id, t."tableNumber" from public."DiningTable" t
    join public."Shop" s on s.id = t."shopId"
    join public."User" u on u.id = s."ownerId"
    where t.id = ${text(body.tableId)} and u."authUserId" = ${uid} and u.role = 'SELLER'
    for update of t`
  if (!table) throw new Refusal('Không tìm thấy bàn này trong quán của bạn')

  const [orders] = await tx`
    -- Đơn chờ tính cả phiên đã đóng (khách đã rời bàn), đơn đang pha chỉ tính phiên đang mở.
    select count(*) filter (where o.status in ('PENDING', 'ACCEPTED'))::int as waiting,
           count(*) filter (where o.status in ('PREPARING', 'READY') and s."leftAt" is null)::int as making
    from public."Order" o join public."TableSession" s on s.id = o."tableSessionId"
    where s."tableId" = ${table.id}`
  if (orders.waiting > 0) {
    throw new Refusal(`Bàn ${table.tableNumber} còn ${orders.waiting} đơn chờ. Hãy nhận hoặc huỷ đơn trước khi dọn bàn.`,
      400, 'WAITING_ORDERS')
  }
  if (orders.making > 0 && body.confirmed !== true) {
    throw new Refusal(`Bàn ${table.tableNumber} còn ${orders.making} đơn đang pha.`, 400, 'CONFIRM_NEEDED')
  }
  const closed = await tx`
    update public."TableSession" set "leftAt" = ${Date.now()}
    where "tableId" = ${table.id} and "leftAt" is null returning id`
  return { cleared: closed.length }
})
