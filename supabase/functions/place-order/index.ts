// Đặt đơn từ giỏ trên máy khách. Máy chủ tự tính lại mọi giá, không tin số app gửi;
// app gửi giá trong giỏ chỉ để biết quán đã đổi giá mà báo khách.
// Quy tắc giống checkOrder (LocalBuyerOrderRepository) và VoucherPolicy trong app: đổi một bên thì sửa cả bên kia.
//
// Gửi: {"lines": [{"productId","size","sugarPercent","icePercent","temperature","quantity","sizePrice",
//                  "toppings": [{"name","price"}]}],
//       "voucherCode", "paymentMethod": "CASH"|"TRANSFER"|"EWALLET", "provider": "MOMO"|"ZALOPAY" (ví),
//       "fulfillmentMethod": "AT_COUNTER"|"TAKEAWAY", "note",
//       "shownTotal": số tiền đã hiện ở QR ví, bỏ trống khi không hiện QR (tiền mặt),
//       "orderId": "DH" + 8 ký tự 0-9A-F do app tạo, giữ nguyên khi gửi lại cùng giỏ (bỏ trống thì máy chủ tạo)}
// Gửi lại mã đơn đã tạo (lần trước mất câu trả lời) thì trả đơn đó, không tạo đơn thứ hai.
// Trả: dòng "Order".
import { buyerOf, type Body, int, type Later, Refusal, serve, text, type Tx, vnd } from '../_shared/server.ts'
import { notify } from '../_shared/push.ts'

const PERCENTS = [0, 30, 50, 70, 100]
const MAX_TOPPINGS = 3 // DrinkSelection.MAX_TOPPINGS

serve(async (tx, uid, body, later) => {
  const shownTotal = body.shownTotal == null ? null : int(body.shownTotal)
  try {
    return await placeOrder(tx, uid, body, shownTotal, later)
  } catch (e) {
    // Khách đã thấy QR thì có thể đã chuyển tiền.
    if (e instanceof Refusal && shownTotal !== null) {
      throw new Refusal(e.message + ' Nếu bạn đã chuyển tiền, vui lòng liên hệ quán.', e.status)
    }
    throw e
  }
})

async function placeOrder(tx: Tx, uid: string, body: Body, shownTotal: number | null, later: Later) {
  const buyer = await buyerOf(tx, uid, 'Vui lòng đăng nhập để đặt món')
  const orderId = body.orderId == null
    ? 'DH' + crypto.randomUUID().replaceAll('-', '').slice(0, 8).toUpperCase()
    : text(body.orderId)
  if (!/^DH[0-9A-F]{8}$/.test(orderId)) throw new Refusal('Mã đơn không hợp lệ')
  const [sent] = await tx`select * from public."Order" where "orderId" = ${orderId}`
  if (sent?.customerId === buyer.id) return sent
  if (sent) throw new Refusal('Mã đơn đã được dùng, vui lòng đặt lại')
  const [session] = await tx`
    select * from public."TableSession" where "customerId" = ${buyer.id} and "leftAt" is null
    order by "joinedAt" desc limit 1`
  if (!session) throw new Refusal('Vui lòng quét QR bàn trước khi đặt món')
  const [table] = await tx`select * from public."DiningTable" where id = ${session.tableId}`
  const [shop] = await tx`select * from public."Shop" where id = ${table.shopId}`

  const paymentMethod = text(body.paymentMethod)
  const provider = text(body.provider)
  const fulfillmentMethod = text(body.fulfillmentMethod)
  if (!['CASH', 'TRANSFER', 'EWALLET'].includes(paymentMethod)) {
    throw new Refusal('Vui lòng chọn phương thức thanh toán')
  }
  if (paymentMethod === 'EWALLET' && !['MOMO', 'ZALOPAY'].includes(provider)) {
    throw new Refusal('Vui lòng chọn ví MoMo hoặc ZaloPay')
  }
  if (!['AT_COUNTER', 'TAKEAWAY'].includes(fulfillmentMethod)) {
    throw new Refusal('Vui lòng chọn dùng tại quán hoặc mang đi')
  }
  if (!Array.isArray(body.lines) || body.lines.length === 0) throw new Refusal('Giỏ hàng đang trống')

  // Topping còn hàng của quán. Giỏ chỉ lưu tên topping nên so theo tên; đổi tên coi như không còn.
  const shopToppings = await tx`
    select name, price from public."Topping" where "shopId" = ${shop.id} and available`

  const items: Body[] = []
  const toppings: Body[] = []
  let subtotal = 0
  let drinks = 0

  for (const line of body.lines as Body[]) {
    const [product] = await tx`
      select p.id, p.name, p.visible, c."shopId" from public."Product" p
      join public."Category" c on c.id = p."categoryId" where p.id = ${text(line?.productId)}`
    if (!product || !product.visible) throw new Refusal('Có món quán đã ngừng bán. Vui lòng xóa món đó khỏi giỏ.')
    if (product.shopId !== shop.id) throw new Refusal('Giỏ có món của quán khác. Vui lòng xóa món đó khỏi giỏ.')

    const changed = `Giá món ${product.name} đã thay đổi. Vui lòng xóa món đó khỏi giỏ rồi thêm lại.`
    const notOffered = `Quán không còn bán ${product.name} với lựa chọn này. Vui lòng xóa món đó khỏi giỏ rồi thêm lại.`
    const size = text(line.size)
    const temperature = text(line.temperature)
    const sugarPercent = int(line.sugarPercent)
    const icePercent = int(line.icePercent)
    const quantity = int(line.quantity)
    const lineToppings: unknown[] = Array.isArray(line.toppings) ? line.toppings : []

    const [offer] = await tx`
      select
        exists (select 1 from public."ProductTemperature"
                where "productId" = ${product.id} and temperature = ${temperature}) as "hasTemperature",
        exists (select 1 from public."ProductSugar"
                where "productId" = ${product.id} and "sugarPercent" = ${PERCENTS.includes(sugarPercent) ? sugarPercent : -1}) as "hasSugar",
        (select price from public."ProductSize" where "productId" = ${product.id} and size = ${size}) as "sizePrice",
        (select price from public."ProductSize" where "productId" = ${product.id} and size = 'S') as "smallPrice"`
    if (!offer.hasTemperature || !offer.hasSugar || offer.sizePrice == null) throw new Refusal(notOffered)
    if (!PERCENTS.includes(icePercent)) throw new Refusal(notOffered)
    if (!(quantity >= 1 && quantity <= 99)) throw new Refusal('Số lượng mỗi món từ 1 đến 99')
    if (lineToppings.length > MAX_TOPPINGS) throw new Refusal(`Mỗi ly tối đa ${MAX_TOPPINGS} loại topping`)
    if (offer.sizePrice !== int(line.sizePrice)) throw new Refusal(changed)

    const lineId = crypto.randomUUID()
    let unitPrice = offer.sizePrice
    lineToppings.forEach((raw, position) => {
      const name = text((raw as Body)?.name)
      const sentPrice = int((raw as Body)?.price)
      const sameName = shopToppings.filter((t) => t.name === name)
      if (sameName.length === 0) {
        throw new Refusal(`Quán không còn topping ${name}. Vui lòng xóa món có topping này khỏi giỏ.`)
      }
      // Hai topping trùng tên: lấy cái đúng giá trong giỏ nếu có.
      const price = (sameName.find((t) => t.price === sentPrice) ?? sameName[0]).price
      if (price !== sentPrice) throw new Refusal(changed)
      toppings.push({ lineId, position, name, price })
      unitPrice += price
    })

    items.push({
      lineId, orderId, productId: product.id, productName: product.name,
      basePrice: offer.smallPrice ?? offer.sizePrice, unitPrice,
      size, sugarPercent, icePercent, temperature, quantity,
    })
    subtotal += unitPrice * quantity
    drinks += quantity
  }

  const now = Date.now()
  const voucherCode = text(body.voucherCode).toUpperCase()
  let voucher: Body | undefined
  let discount = 0
  if (voucherCode) {
    ;[voucher] = await tx`select * from public."Voucher" where "shopId" = ${shop.id} and code = ${voucherCode}`
    discount = voucherDiscount(voucher, voucherCode, subtotal, now)
  }

  const total = subtotal - discount
  if (shownTotal !== null && shownTotal !== total) {
    throw new Refusal(`Tổng tiền đã đổi từ ${vnd(shownTotal)} thành ${vnd(total)} nên đơn chưa được gửi.`)
  }

  const [order] = await tx`
    insert into public."Order" ${tx({
      orderId, shopId: shop.id, customerId: buyer.id, createdAt: now, fulfillmentMethod,
      tableSessionId: session.id, tableNumber: table.tableNumber,
      customerName: buyer.fullName, customerPhone: buyer.phone ?? '', note: text(body.note),
      paymentMethod, subtotal, discount,
      voucherId: discount > 0 ? voucher!.id : null, voucherCode: discount > 0 ? voucherCode : '',
    })}
    returning *`
  await tx`insert into public."OrderItem" ${tx(items)}`
  if (toppings.length > 0) await tx`insert into public."OrderItemTopping" ${tx(toppings)}`

  const walletProvider = paymentMethod === 'EWALLET' ? provider : null
  const [qr] = walletProvider
    ? await tx`select "imageUrl" from public."ShopPaymentQR" where "shopId" = ${shop.id} and provider = ${walletProvider}`
    : []
  await tx`insert into public."Payment" ${tx({
    orderId, status: 'UNPAID', amount: total, provider: walletProvider, qrImageUrl: qr?.imageUrl ?? null,
  })}`
  await tx`insert into public."OrderStatusHistory" ${tx({
    orderId, fromStatus: null, toStatus: 'PENDING', changedAt: now, changedBy: buyer.id,
  })}`
  // Giống NotificationEvents.orderPlaced trong app.
  await notify(tx, later, {
    notificationId: `order-${orderId}-placed`, recipientId: shop.ownerId, recipientType: 'SELLER',
    category: 'ORDER', type: 'ORDER_CREATED', title: `Có đơn mới #${orderId}`,
    body: `Bàn ${table.tableNumber} · ${drinks} món · ${vnd(total)}`,
    createdAt: now, referenceType: 'ORDER', referenceId: orderId,
  })
  return order
}

/** Số tiền giảm; voucher không dùng được thì báo lý do (VoucherPolicy.refusalReason + calculateDiscount). */
function voucherDiscount(v: Body | undefined, code: string, subtotal: number, now: number): number {
  const refuse = (reason: string) =>
    new Refusal(`Voucher ${code} ${reason}. Vui lòng bỏ voucher hoặc chọn voucher khác.`)
  if (!v) throw new Refusal(`Quán này không có voucher ${code}. Vui lòng bỏ voucher hoặc chọn voucher khác.`)
  if (v.endAt != null && v.endAt < now) throw refuse('đã hết hạn')
  if (!v.active) throw refuse('đã bị quán tắt')
  if (v.startAt != null && v.startAt > now) throw refuse('chưa tới ngày áp dụng')
  if (subtotal < v.minimumOrder) throw refuse(`chỉ áp dụng cho đơn từ ${vnd(v.minimumOrder)}`)
  const discount = v.type === 'FIXED'
    ? v.value
    : Math.min(Math.floor(subtotal * v.value / 100), v.maximumDiscount ?? subtotal)
  if (Math.min(discount, subtotal) === 0) throw refuse('không giảm được tiền cho đơn này')
  return Math.min(discount, subtotal)
}
