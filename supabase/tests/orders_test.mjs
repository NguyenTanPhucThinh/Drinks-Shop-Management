// Giai đoạn 3b trên Supabase cục bộ: place-order, đọc đơn (như SupabaseOrders.QUERY), update-order,
// cancel-my-order, Realtime theo RLS, clear-table chặn khi còn đơn chờ. node orders_test.mjs <local.env>
import { readFileSync } from 'node:fs'
import { execFileSync } from 'node:child_process'
import { randomBytes, randomUUID } from 'node:crypto'
const env = Object.fromEntries(readFileSync(process.argv[2], 'utf8').split('\n')
  .map((l) => l.match(/^(\w+)="(.*)"$/)).filter(Boolean).map((m) => [m[1], m[2]]))
const URL_ = env.API_URL, KEY = env.PUBLISHABLE_KEY
let failed = 0
const check = (n, ok, d = '') => { if (!ok) failed++; console.log(`${ok ? 'OK  ' : 'FAIL'} ${n}${ok ? '' : ' → ' + d}`) }
const sleep = (ms) => new Promise((r) => setTimeout(r, ms))
const sql = (q) => execFileSync('docker', ['exec', 'supabase_db_Drinks-Shop-Management', 'psql', '-U', 'postgres', '-tAc', q]).toString().trim()
async function send(method, path, token, body) {
  const h = { apikey: KEY, 'Content-Type': 'application/json' }
  if (token) h.Authorization = `Bearer ${token}`
  const r = await fetch(URL_ + path, { method, headers: h, body: body && JSON.stringify(body) })
  const t = await r.text(); let j = null; try { j = t.trim() ? JSON.parse(t) : null } catch { j = t.slice(0, 80) }
  return { status: r.status, json: j }
}
async function account(role) {
  const r = await send('POST', '/auth/v1/signup', null, { email: `ord-${randomUUID()}@example.test`, password: randomBytes(10).toString('hex') })
  const tok = r.json.access_token
  const p = await send('POST', '/functions/v1/create-my-profile', tok, { role, fullName: 'Đơn ' + role, phone: '' })
  const shops = await send('GET', '/rest/v1/Shop?select=*', tok)
  return { tok, id: p.json.id, shop: shops.json.find((s) => s.ownerId === p.json.id) }
}
function listen(tok) {
  const events = []
  const ws = new WebSocket(URL_.replace(/^http/, 'ws') + `/realtime/v1/websocket?vsn=1.0.0&apikey=${encodeURIComponent(KEY)}`)
  let ref = 0
  const out = (event, topic, payload) => ws.send(JSON.stringify({ topic, event, payload, ref: String(++ref), join_ref: '1' }))
  const ready = new Promise((resolve) => {
    ws.onmessage = (m) => {
      const msg = JSON.parse(m.data)
      if (msg.event === 'system' && msg.payload?.extension === 'postgres_changes' && msg.payload.status === 'ok') resolve()
      if (msg.event === 'postgres_changes') events.push(msg.payload.data)
    }
  })
  ws.onopen = () => out('phx_join', 'realtime:app', {
    config: { postgres_changes: ['DiningTable', 'TableSession', 'Order', 'Payment'].map((table) => ({ event: '*', schema: 'public', table })),
      private: false, broadcast: { self: false }, presence: { enabled: false } }, access_token: tok })
  return { events, ready, close: () => ws.close() }
}
const QUERY = '/rest/v1/Order?select=*,OrderItem(*,OrderItemTopping(name,price,position)),Payment(status)&order=createdAt.desc'
const fn = (name, tok, body) => send('POST', '/functions/v1/' + name, tok, body)

const seller = await account('SELLER'), other = await account('SELLER')
const buyer = await account('BUYER'), buyer2 = await account('BUYER')
const s = seller.shop.id, cat = 'cat_' + randomUUID(), prod = 'prod_' + randomUUID(), tableId = 'table_' + randomUUID()
sql(`insert into public."Category"(id,"shopId",name) values ('${cat}','${s}','Trà');
 insert into public."Product"(id,"categoryId",name) values ('${prod}','${cat}','Trà đào');
 insert into public."ProductSize"("productId",size,price) values ('${prod}','S',30000),('${prod}','M',35000),('${prod}','L',40000);
 insert into public."ProductTemperature"("productId",temperature) values ('${prod}','ICED');
 insert into public."ProductSugar"("productId","sugarPercent") values ('${prod}',50);
 insert into public."Topping"(id,"shopId",name,price,available) values ('top_${randomUUID()}','${s}','Trân châu',5000,true);
 insert into public."DiningTable"(id,"shopId","tableNumber",area,active) values ('${tableId}','${s}','07','',true);`)
await fn('join-table', buyer.tok, { shopCode: seller.shop.code, tableNumber: '07' })
await fn('join-table', buyer2.tok, { shopCode: seller.shop.code, tableNumber: '07' })

const sellerRt = listen(seller.tok), otherRt = listen(other.tok), buyerRt = listen(buyer.tok), buyer2Rt = listen(buyer2.tok)
await Promise.race([Promise.all([sellerRt.ready, otherRt.ready, buyerRt.ready, buyer2Rt.ready]), sleep(15000)])

// Body đúng như SupabaseOrders.placeOrderWithDetails gửi.
const line = { productId: prod, size: 'M', temperature: 'ICED', sugarPercent: 50, icePercent: 100, quantity: 2, sizePrice: 35000,
  toppings: [{ name: 'Trân châu', price: 5000 }] }
const order = (extra) => fn('place-order', buyer.tok, { lines: [line], voucherCode: '', paymentMethod: 'CASH', provider: null,
  fulfillmentMethod: 'AT_COUNTER', note: 'ít đá', shownTotal: null, ...extra })
let r = await order({})
const cashId = r.json?.orderId
check('đặt đơn tiền mặt', r.status === 200 && r.json.subtotal === 80000, JSON.stringify(r))
r = await order({ paymentMethod: 'EWALLET', provider: 'MOMO', shownTotal: 80000 })
const walletId = r.json?.orderId
check('đặt đơn ví MoMo, tổng khớp QR', r.status === 200, JSON.stringify(r))
r = await order({ paymentMethod: 'EWALLET', provider: 'MOMO', shownTotal: 1 })
check('tổng khác QR bị từ chối, nhắc liên hệ quán', r.status === 400 && /liên hệ quán/.test(r.json?.error), JSON.stringify(r))
r = await order({ lines: [{ ...line, sizePrice: 30000 }] })
check('giá trong giỏ cũ bị từ chối', r.status === 400 && /đã thay đổi/.test(r.json?.error), JSON.stringify(r))
await sleep(2000)
check('Realtime: chủ quán nhận đơn mới', sellerRt.events.some((e) => e.table === 'Order' && e.type === 'INSERT'), JSON.stringify(sellerRt.events.map((e) => e.table + e.type)))
check('Realtime: quán khác không nhận gì', otherRt.events.length === 0, JSON.stringify(otherRt.events.map((e) => e.table)))
check('Realtime: khách khác không nhận đơn', !buyer2Rt.events.some((e) => e.table === 'Order' || e.table === 'Payment'), JSON.stringify(buyer2Rt.events.map((e) => e.table)))

r = await send('GET', QUERY, buyer.tok)
const mine = r.json?.find?.((o) => o.orderId === cashId)
check('khách đọc đơn kèm món, topping, thanh toán', mine && mine.OrderItem[0].OrderItemTopping[0].name === 'Trân châu'
  && mine.Payment?.status === 'UNPAID' && mine.tableNumber === '07' && mine.note === 'ít đá', JSON.stringify(mine))
check('Payment nhúng là object (một thanh toán mỗi đơn)', mine && !Array.isArray(mine.Payment), JSON.stringify(mine?.Payment))
r = await send('GET', QUERY, buyer2.tok)
check('khách khác không thấy đơn', Array.isArray(r.json) && r.json.length === 0, JSON.stringify(r.json))
r = await send('GET', QUERY, seller.tok)
check('chủ quán thấy 2 đơn của quán', Array.isArray(r.json) && r.json.length === 2, JSON.stringify(r.json?.length))
r = await send('GET', QUERY, other.tok)
check('quán khác không thấy đơn', Array.isArray(r.json) && r.json.length === 0, JSON.stringify(r.json))
r = await send('PATCH', `/rest/v1/Order?orderId=eq.${cashId}`, seller.tok, { status: 'COMPLETED' })
check('REST không sửa thẳng được đơn', sql(`select status from public."Order" where "orderId"='${cashId}'`) === 'PENDING', JSON.stringify(r))

r = await fn('clear-table', seller.tok, { tableId, confirmed: true })
check('dọn bàn bị chặn khi còn đơn chờ', r.json?.code === 'WAITING_ORDERS', JSON.stringify(r))

r = await fn('update-order', other.tok, { orderId: cashId, status: 'PREPARING' })
check('quán khác không đổi được đơn', r.status === 400, JSON.stringify(r))
r = await fn('update-order', seller.tok, { orderId: cashId, status: 'COMPLETED' })
check('PENDING → COMPLETED bị chặn', r.status === 400, JSON.stringify(r))
buyerRt.events.length = 0
r = await fn('update-order', seller.tok, { orderId: cashId, status: 'PREPARING' })
check('nhận đơn: PENDING → PREPARING', r.status === 200 && r.json.status === 'PREPARING', JSON.stringify(r))
await sleep(2000)
check('Realtime: khách nhận đổi trạng thái', buyerRt.events.some((e) => e.table === 'Order' && e.type === 'UPDATE'), JSON.stringify(buyerRt.events.map((e) => e.table + e.type)))
check('ghi lịch sử trạng thái', sql(`select "fromStatus"||'>'||"toStatus" from public."OrderStatusHistory" where "orderId"='${cashId}'`) === 'PENDING>PREPARING')
check('tạo thông báo cho khách', sql(`select count(*) from public."Notification" where "referenceId"='${cashId}' and "recipientId"='${buyer.id}'`) === '1')
r = await fn('update-order', seller.tok, { orderId: cashId, status: 'COMPLETED' })
check('chưa trả tiền thì chưa hoàn thành', r.status === 400, JSON.stringify(r))
r = await fn('update-order', seller.tok, { orderId: cashId, paymentStatus: 'REFUNDED' })
check('UNPAID → REFUNDED bị chặn', r.status === 400, JSON.stringify(r))
r = await fn('update-order', seller.tok, { orderId: cashId, paymentStatus: 'PAID' })
check('xác nhận đã nhận tiền', r.status === 200 && r.json.paymentStatus === 'PAID', JSON.stringify(r))
check('lưu confirmedAt, confirmedBy', sql(`select ("confirmedAt" is not null)::text||"confirmedBy" from public."Payment" where "orderId"='${cashId}'`) === 'true' + seller.id)
r = await fn('update-order', seller.tok, { orderId: cashId, status: 'COMPLETED' })
check('PREPARING → COMPLETED sau khi trả tiền', r.status === 200, JSON.stringify(r))
r = await fn('cancel-my-order', buyer.tok, { orderId: cashId })
check('khách không huỷ được đơn đã xong', r.status === 400, JSON.stringify(r))

r = await fn('cancel-my-order', buyer2.tok, { orderId: walletId })
check('khách khác không huỷ được đơn', r.status === 400, JSON.stringify(r))
sellerRt.events.length = 0
r = await fn('cancel-my-order', buyer.tok, { orderId: walletId })
check('khách huỷ đơn đang chờ', r.status === 200, JSON.stringify(r))
await sleep(2000)
check('Realtime: chủ quán thấy khách huỷ', sellerRt.events.some((e) => e.table === 'Order' && e.type === 'UPDATE'), JSON.stringify(sellerRt.events.map((e) => e.table + e.type)))
check('thông báo cho chủ quán khi khách huỷ', sql(`select title from public."Notification" where "notificationId"='order-${walletId}-buyer-cancelled'`).includes('Khách đã hủy'))
r = await fn('update-order', seller.tok, { orderId: walletId, paymentStatus: 'PAID' })
check('đơn ví đã huỷ còn UNPAID vẫn ghi nhận được tiền', r.status === 200, JSON.stringify(r))
r = await fn('update-order', seller.tok, { orderId: walletId, paymentStatus: 'REFUNDED' })
check('rồi hoàn tiền', r.status === 200 && r.json.paymentStatus === 'REFUNDED', JSON.stringify(r))
r = await fn('update-order', seller.tok, { orderId: walletId, status: 'PREPARING' })
check('đơn đã huỷ không đổi trạng thái được', r.status === 400, JSON.stringify(r))

r = await fn('clear-table', seller.tok, { tableId })
check('hết đơn chờ thì dọn được bàn', r.status === 200, JSON.stringify(r))

// Gửi lại cùng giỏ vì mất câu trả lời: app giữ nguyên mã đơn, máy chủ trả đơn đã tạo.
await fn('join-table', buyer.tok, { shopCode: seller.shop.code, tableNumber: '07' })
const fixedId = 'DH' + randomBytes(4).toString('hex').toUpperCase()
r = await order({ orderId: fixedId })
const again = await order({ orderId: fixedId })
check('gửi lại cùng mã đơn: trả đơn cũ, không tạo đơn hay thông báo thứ hai', r.status === 200 && again.status === 200
  && again.json?.orderId === fixedId && sql(`select count(*) from public."Order" where "orderId"='${fixedId}'`) === '1'
  && sql(`select count(*) from public."Notification" where "referenceId"='${fixedId}'`) === '1', JSON.stringify(again))
r = await fn('place-order', buyer2.tok, { lines: [line], voucherCode: '', paymentMethod: 'CASH', provider: null,
  fulfillmentMethod: 'AT_COUNTER', note: '', shownTotal: null, orderId: fixedId })
check('mã đơn của khách khác bị từ chối', r.status === 400, JSON.stringify(r))
r = await order({ orderId: 'abc' })
check('mã đơn sai dạng bị từ chối', r.status === 400, JSON.stringify(r))

for (const x of [sellerRt, otherRt, buyerRt, buyer2Rt]) x.close()
console.log(failed ? `${failed} FAIL` : 'ALL OK')
process.exit(failed ? 1 : 0)
