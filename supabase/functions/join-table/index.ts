// Khách vào bàn bằng mã quán và số bàn (từ QR hoặc tự nhập). Phiên cũ của khách được đóng.
// Gửi: {"shopCode": "TS-0123", "tableNumber": "05"}. Trả: dòng "TableSession" kèm shopId, tableNumber.
// Mã lỗi (code) trùng tên JoinShopService.Result trong app.
import { buyerOf, Refusal, serve, tableKey, text } from '../_shared/server.ts'

serve(async (tx, uid, body) => {
  const buyer = await buyerOf(tx, uid, 'Vui lòng đăng nhập tài khoản người mua')
  const [shop] = await tx`select id from public."Shop" where code = ${text(body.shopCode).toUpperCase()}`
  if (!shop) throw new Refusal('Không tìm thấy quán với mã này', 400, 'SHOP_NOT_FOUND')
  const [table] = await tx`
    select id, "tableNumber", active from public."DiningTable"
    where "shopId" = ${shop.id}
      and upper(regexp_replace(btrim("tableNumber"), '^0+(?=[0-9])', '')) = ${tableKey(text(body.tableNumber))}`
  if (!table) throw new Refusal('Quán chưa có bàn này', 400, 'TABLE_NOT_FOUND')
  if (!table.active) throw new Refusal('Bàn này đang tạm ngưng', 400, 'TABLE_PAUSED')

  // Đơn chờ phải ở lại bàn đã gọi, để quy tắc dọn bàn của clear-table còn chặn được.
  const [waiting] = await tx`
    select t."tableNumber" from public."Order" o
    join public."TableSession" s on s.id = o."tableSessionId"
    join public."DiningTable" t on t.id = s."tableId"
    where s."customerId" = ${buyer.id} and s."leftAt" is null and s."tableId" <> ${table.id}
      and o.status in ('PENDING', 'ACCEPTED')
    limit 1`
  if (waiting) throw new Refusal(`Bạn còn đơn đang chờ ở bàn ${waiting.tableNumber}`, 400, 'WAITING_ORDERS')

  const now = Date.now()
  await tx`update public."TableSession" set "leftAt" = ${now} where "customerId" = ${buyer.id} and "leftAt" is null`
  const [session] = await tx`
    insert into public."TableSession" ${tx({ tableId: table.id, customerId: buyer.id, joinedAt: now })}
    returning *`
  return { ...session, shopId: shop.id, tableNumber: table.tableNumber }
})
