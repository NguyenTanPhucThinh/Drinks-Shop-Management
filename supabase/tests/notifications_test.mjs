// Giai đoạn 3c (thông báo); phần chuẩn bị chép từ orders_test.mjs. Giai đoạn 3b trên Supabase cục bộ: place-order, đọc đơn (như SupabaseOrders.QUERY), update-order,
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
    config: { postgres_changes: ['DiningTable', 'TableSession', 'Order', 'Payment', 'Notification'].map((table) => ({ event: '*', schema: 'public', table })),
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


const line = { productId: prod, size: 'M', temperature: 'ICED', sugarPercent: 50, icePercent: 100, quantity: 1, sizePrice: 35000, toppings: [] }
const place = () => fn('place-order', buyer.tok, { lines: [line], voucherCode: '', paymentMethod: 'CASH', provider: null, fulfillmentMethod: 'AT_COUNTER', note: '', shownTotal: null })
// Như SupabaseNotifications.resync.
const LIST = (id) => `/rest/v1/Notification?select=*&recipientId=eq.${id}&order=createdAt.desc&limit=200`
let r = await place()
const id1 = r.json?.orderId
await sleep(2000)
check('Realtime: chủ quán nhận thông báo đơn mới', sellerRt.events.some((e) => e.table === 'Notification' && e.type === 'INSERT'), JSON.stringify(sellerRt.events.map((e) => e.table + e.type)))
check('Realtime: quán khác không nhận gì', otherRt.events.length === 0, JSON.stringify(otherRt.events.map((e) => e.table)))
check('Realtime: khách khác không nhận thông báo', !buyer2Rt.events.some((e) => e.table === 'Notification'), '')
r = await send('GET', LIST(seller.id), seller.tok)
const placed = r.json?.find?.((n) => n.referenceId === id1)
check('chủ quán đọc thông báo "Có đơn mới"', placed && placed.title.startsWith('Có đơn mới') && placed.isRead === false && placed.recipientType === 'SELLER', JSON.stringify(r.json))
r = await send('GET', LIST(seller.id), other.tok)
check('người khác không đọc được thông báo của chủ quán', Array.isArray(r.json) && r.json.length === 0, JSON.stringify(r.json))
r = await send('PATCH', `/rest/v1/Notification?notificationId=eq.${placed.notificationId}`, other.tok, { isRead: true })
check('người khác không đánh dấu đã đọc hộ', sql(`select "isRead" from public."Notification" where "notificationId"='${placed.notificationId}'`) === 'f', JSON.stringify(r))
r = await send('PATCH', `/rest/v1/Notification?notificationId=eq.${placed.notificationId}`, seller.tok, { title: 'sửa' })
check('không sửa được nội dung thông báo', r.status >= 400 && sql(`select title from public."Notification" where "notificationId"='${placed.notificationId}'`).startsWith('Có đơn mới'), JSON.stringify(r))
r = await send('PATCH', `/rest/v1/Notification?notificationId=eq.${placed.notificationId}`, seller.tok, { isRead: true })
check('chủ quán đánh dấu đã đọc', r.status < 300 && sql(`select "isRead" from public."Notification" where "notificationId"='${placed.notificationId}'`) === 't', JSON.stringify(r))

buyerRt.events.length = 0
await fn('update-order', seller.tok, { orderId: id1, status: 'PREPARING' })
await sleep(2000)
check('Realtime: khách nhận thông báo đơn đang pha', buyerRt.events.some((e) => e.table === 'Notification' && e.type === 'INSERT'), JSON.stringify(buyerRt.events.map((e) => e.table + e.type)))
r = await send('GET', LIST(buyer.id), buyer.tok)
check('khách đọc thông báo "đang được pha chế"', r.json?.some?.((n) => n.title.includes('đang được pha chế') && n.recipientType === 'BUYER'), JSON.stringify(r.json))
await fn('update-order', seller.tok, { orderId: id1, status: 'CANCELLED' })
r = await send('GET', LIST(buyer.id), buyer.tok)
check('khách có 2 thông báo chưa đọc', r.json?.filter?.((n) => !n.isRead).length === 2, JSON.stringify(r.json?.length))
// Như SupabaseNotifications.markAllAsRead.
r = await send('PATCH', `/rest/v1/Notification?recipientId=eq.${buyer.id}&isRead=eq.false`, buyer.tok, { isRead: true })
check('khách đánh dấu tất cả đã đọc', sql(`select count(*) from public."Notification" where "recipientId"='${buyer.id}' and not "isRead"`) === '0', JSON.stringify(r))
r = await send('POST', '/rest/v1/Notification', buyer.tok, { recipientId: seller.id, recipientType: 'SELLER', category: 'ORDER', type: 'GENERAL', title: 'giả', body: 'giả' })
check('app không tự tạo được thông báo', r.status >= 400, JSON.stringify(r))
// Như SupabaseNotifications.sendDelete.
const DEL = (ids) => `/rest/v1/Notification?notificationId=in.(${ids.join(',')})`
await send('DELETE', DEL([placed.notificationId]), other.tok)
check('người khác không xoá được thông báo của chủ quán', sql(`select count(*) from public."Notification" where "notificationId"='${placed.notificationId}'`) === '1', '')
r = await send('DELETE', DEL([placed.notificationId]), seller.tok)
check('chủ quán xoá thông báo của mình', r.status < 300 && sql(`select count(*) from public."Notification" where "notificationId"='${placed.notificationId}'`) === '0', JSON.stringify(r))
const buyerIds = sql(`select string_agg("notificationId", ',') from public."Notification" where "recipientId"='${buyer.id}'`).split(',')
r = await send('DELETE', DEL(buyerIds), buyer.tok)
check('khách xoá nhiều thông báo một lần', r.status < 300 && sql(`select count(*) from public."Notification" where "recipientId"='${buyer.id}'`) === '0', JSON.stringify(r))

for (const x of [sellerRt, otherRt, buyerRt, buyer2Rt]) x.close()
console.log(failed ? `${failed} FAIL` : 'ALL OK')
process.exit(failed ? 1 : 0)
