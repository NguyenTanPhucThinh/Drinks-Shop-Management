// Quy tắc trạng thái đơn và thanh toán, chép từ OrderTransitions trong app: đổi một bên thì sửa cả bên kia.

const WAITING = ['PENDING', 'ACCEPTED']
const UNFINISHED = [...WAITING, 'PREPARING', 'READY']
const CANCELLED = ['CANCELLED', 'REJECTED']

export interface OrderState {
  status: string
  paymentStatus: string
  paymentMethod: string
}

export function canBuyerCancel(status: string): boolean {
  return status === 'PENDING'
}

/** Khách có thể đã trả: đã xác nhận, hoặc trả bằng ví/chuyển khoản trước khi quán xem đơn. */
function mayHavePaid(o: OrderState): boolean {
  return o.paymentStatus === 'PAID' || o.paymentMethod === 'EWALLET' || o.paymentMethod === 'TRANSFER'
}

/** Bước thanh toán duy nhất người bán làm được lúc này, hoặc null. */
export function nextPayment(o: OrderState): string | null {
  const cancelled = CANCELLED.includes(o.status)
  if (o.paymentStatus === 'UNPAID' && (UNFINISHED.includes(o.status) || (cancelled && mayHavePaid(o)))) return 'PAID'
  return o.paymentStatus === 'PAID' && cancelled ? 'REFUNDED' : null
}

/** Luồng PENDING → PREPARING → COMPLETED, huỷ được khi chờ hoặc đang pha; chưa trả tiền thì chưa hoàn thành. */
export function canSellerTransition(o: OrderState, next: string): boolean {
  if (next === 'COMPLETED' && o.paymentStatus === 'UNPAID') return false
  switch (o.status) {
    case 'PENDING': return ['PREPARING', 'CANCELLED', 'ACCEPTED', 'REJECTED'].includes(next)
    case 'PREPARING': return next === 'COMPLETED' || next === 'CANCELLED'
    case 'ACCEPTED': return next === 'PREPARING'
    case 'READY': return next === 'COMPLETED'
    default: return false
  }
}

/** Tiêu đề thông báo cho khách, giống NotificationEvents.orderStatusChanged; null thì không báo. */
export function statusTitle(orderId: string, status: string): string | null {
  switch (status) {
    case 'ACCEPTED': return `Đơn #${orderId} đã được tiếp nhận`
    case 'PREPARING': return `Đơn #${orderId} đang được pha chế`
    case 'READY': return `Đơn #${orderId} đã sẵn sàng`
    case 'COMPLETED': return `Đơn #${orderId} đã hoàn thành`
    case 'REJECTED': return `Đơn #${orderId} đã bị từ chối`
    case 'CANCELLED': return `Quán đã hủy đơn #${orderId}`
    default: return null
  }
}
