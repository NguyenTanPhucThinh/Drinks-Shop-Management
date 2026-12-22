// Người bán đổi trạng thái đơn hoặc trạng thái thanh toán của đơn thuộc quán mình.
// Gửi: {"orderId", "status": "PREPARING"|...} hoặc {"orderId", "paymentStatus": "PAID"|"REFUNDED"}.
// Hai việc tách riêng như OrderRepository.updateStatus / updatePaymentStatus trong app. Trả: {"orderId", "status", "paymentStatus"}.
import { Refusal, serve, text } from '../_shared/server.ts'
import { canSellerTransition, nextPayment, statusTitle } from '../_shared/orders.ts'

serve(async (tx, uid, body) => {
  const [order] = await tx`
    select o."orderId", o."customerId", o.status, o."paymentMethod", p.status as "paymentStatus", u.id as "sellerId"
    from public."Order" o
    join public."Payment" p on p."orderId" = o."orderId"
    join public."Shop" s on s.id = o."shopId"
    join public."User" u on u.id = s."ownerId"
    where o."orderId" = ${text(body.orderId)} and u."authUserId" = ${uid} and u.role = 'SELLER'
    for update of o, p`
  if (!order) throw new Refusal('Không tìm thấy đơn này trong quán của bạn')
  const now = Date.now()

  if (body.paymentStatus !== undefined) {
    const next = text(body.paymentStatus)
    if (nextPayment(order) !== next) throw new Refusal('Trạng thái thanh toán của đơn đã đổi, vui lòng tải lại')
    await tx`
      update public."Payment" set status = ${next},
        "confirmedAt" = ${next === 'PAID' ? now : null}, "confirmedBy" = ${next === 'PAID' ? order.sellerId : null}
      where "orderId" = ${order.orderId}`
    return { orderId: order.orderId, status: order.status, paymentStatus: next }
  }

  const next = text(body.status)
  if (!canSellerTransition(order, next)) throw new Refusal('Trạng thái đơn đã đổi, vui lòng tải lại')
  await tx`update public."Order" set status = ${next} where "orderId" = ${order.orderId}`
  await tx`insert into public."OrderStatusHistory" ${tx({
    orderId: order.orderId, fromStatus: order.status, toStatus: next, changedAt: now, changedBy: order.sellerId,
  })}`
  const title = statusTitle(order.orderId, next)
  if (title) {
    // Giống NotificationEvents.orderStatusChanged; id cố định nên báo lại cùng việc thì bỏ qua.
    await tx`insert into public."Notification" ${tx({
      notificationId: `order-${order.orderId}-${next}-${order.customerId}`, recipientId: order.customerId,
      recipientType: 'BUYER', category: 'ORDER', type: 'ORDER_STATUS_CHANGED', title,
      body: 'Chạm để xem đơn hàng', createdAt: now, referenceType: 'ORDER', referenceId: order.orderId,
    })} on conflict ("notificationId") do nothing`
  }
  return { orderId: order.orderId, status: next, paymentStatus: order.paymentStatus }
})
