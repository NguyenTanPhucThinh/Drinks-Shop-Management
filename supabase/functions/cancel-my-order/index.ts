// Khách huỷ đơn của mình khi quán chưa nhận (PENDING). Huỷ không đổi trạng thái thanh toán.
// Gửi: {"orderId"}. Trả: {"orderId", "status": "CANCELLED"}.
import { buyerOf, Refusal, serve, text, vnd } from '../_shared/server.ts'
import { canBuyerCancel } from '../_shared/orders.ts'

serve(async (tx, uid, body) => {
  const buyer = await buyerOf(tx, uid, 'Vui lòng đăng nhập')
  const [order] = await tx`
    select o."orderId", o.status, o.subtotal, o.discount, p.status as "paymentStatus", s."ownerId"
    from public."Order" o
    join public."Payment" p on p."orderId" = o."orderId"
    join public."Shop" s on s.id = o."shopId"
    where o."orderId" = ${text(body.orderId)} and o."customerId" = ${buyer.id}
    for update of o`
  if (!order) throw new Refusal('Không tìm thấy đơn này')
  if (!canBuyerCancel(order.status)) throw new Refusal('Quán đã nhận đơn nên không hủy được nữa')

  const now = Date.now()
  await tx`update public."Order" set status = 'CANCELLED' where "orderId" = ${order.orderId}`
  await tx`insert into public."OrderStatusHistory" ${tx({
    orderId: order.orderId, fromStatus: order.status, toStatus: 'CANCELLED', changedAt: now, changedBy: buyer.id,
  })}`
  // Giống NotificationEvents.orderCancelledByBuyer.
  await tx`insert into public."Notification" ${tx({
    notificationId: `order-${order.orderId}-buyer-cancelled`, recipientId: order.ownerId, recipientType: 'SELLER',
    category: 'ORDER', type: 'ORDER_STATUS_CHANGED', title: `Khách đã hủy đơn #${order.orderId}`,
    body: order.paymentStatus !== 'PAID' ? 'Đơn bị hủy khi đang chờ xác nhận'
      : `Đơn đã trả tiền, hãy hoàn lại ${vnd(order.subtotal - order.discount)} cho khách`,
    createdAt: now, referenceType: 'ORDER', referenceId: order.orderId,
  })} on conflict ("notificationId") do nothing`
  return { orderId: order.orderId, status: 'CANCELLED' }
})
