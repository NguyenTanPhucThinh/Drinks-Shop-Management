// Giai đoạn 3d (đánh giá kèm ảnh); phần chuẩn bị chép từ orders_test.mjs. Giai đoạn 3b trên Supabase cục bộ: place-order, đọc đơn (như SupabaseOrders.QUERY), update-order,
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
const QUERY = '/rest/v1/Order?select=*,OrderItem(*,OrderItemTopping(name,price,position)),Payment(status),Review(*,ReviewTag(tag),ReviewImage(imageUrl,position))&order=createdAt.desc'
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
const place = async () => (await fn('place-order', buyer.tok, { lines: [line], voucherCode: '', paymentMethod: 'CASH', provider: null, fulfillmentMethod: 'AT_COUNTER', note: '', shownTotal: null })).json.orderId
// JPEG nhỏ nhất hợp lệ không cần thiết: kho chỉ kiểm loại theo Content-Type.
const JPEG = Buffer.from([0xff, 0xd8, 0xff, 0xe0, 0, 0x10, 0x4a, 0x46, 0x49, 0x46, 0, 1, 0xff, 0xd9])
async function upload(tok, path) {
  const r = await fetch(`${URL_}/storage/v1/object/reviews/${path}`, { method: 'POST', body: JPEG,
    headers: { apikey: KEY, Authorization: `Bearer ${tok}`, 'Content-Type': 'image/jpeg' } })
  return { status: r.status, url: `${URL_}/storage/v1/object/public/reviews/${path}` }
}
const pending = await place()
const done = await place()
await fn('update-order', seller.tok, { orderId: done, status: 'PREPARING' })
await fn('update-order', seller.tok, { orderId: done, paymentStatus: 'PAID' })
await fn('update-order', seller.tok, { orderId: done, status: 'COMPLETED' })

let up = await upload(buyer.tok, `${buyer.id}/${randomUUID()}.jpg`)
check('khách tải ảnh vào thư mục của mình', up.status === 200, JSON.stringify(up))
const mine = up.url
up = await upload(buyer.tok, `${buyer2.id}/${randomUUID()}.jpg`)
check('khách không tải ảnh vào thư mục người khác', up.status >= 400, JSON.stringify(up))
const theirs = (await upload(buyer2.tok, `${buyer2.id}/${randomUUID()}.jpg`)).url
let pub = await fetch(mine)
check('ảnh xem được qua địa chỉ công khai', pub.status === 200, String(pub.status))

const review = (tok, extra) => fn('submit-review', tok, { orderId: done, rating: 5, comment: 'Ngon', tags: ['Đúng vị', 'Đúng vị'], imageUrls: [mine], ...extra })
let r = await review(buyer.tok, { orderId: pending })
check('đơn chưa xong không đánh giá được', r.status === 400, JSON.stringify(r))
r = await review(buyer2.tok, {})
check('khách khác không đánh giá được đơn', r.status === 400, JSON.stringify(r))
r = await review(buyer.tok, { rating: 6 })
check('số sao ngoài 1-5 bị từ chối', r.status === 400, JSON.stringify(r))
r = await review(buyer.tok, { imageUrls: [theirs] })
check('ảnh trong thư mục người khác bị từ chối', r.status === 400, JSON.stringify(r))
r = await review(buyer.tok, { imageUrls: [`${URL_}/storage/v1/object/public/reviews/${buyer.id}/khong-co.jpg`] })
check('ảnh chưa tải lên bị từ chối', r.status === 400, JSON.stringify(r))
r = await review(buyer.tok, { imageUrls: [mine.replace(URL_, 'https://trang-la.example')] })
check('ảnh có thật nhưng địa chỉ trỏ sang máy chủ khác bị từ chối', r.status === 400, JSON.stringify(r))
r = await review(buyer.tok, { imageUrls: [`${URL_}/storage/v1/object/public/reviews/${buyer.id}/%E0%A4%A.jpg`] })
check('địa chỉ ảnh mã hoá sai: báo lỗi 400, không lỗi máy chủ', r.status === 400, JSON.stringify(r))
r = await send('POST', '/rest/v1/Review', buyer.tok, { orderId: done, rating: 1 })
check('app không ghi thẳng được đánh giá qua REST', r.status >= 400, JSON.stringify(r))
sellerRt.events.length = 0
r = await review(buyer.tok, {})
check('khách đánh giá đơn đã xong', r.status === 200 && r.json.rating === 5, JSON.stringify(r))
r = await review(buyer.tok, {})
check('đánh giá lần hai bị từ chối', r.status === 400, JSON.stringify(r))
await sleep(2000)
check('Realtime: chủ quán nhận thông báo đánh giá', sellerRt.events.some((e) => e.table === 'Notification' && e.type === 'INSERT'), JSON.stringify(sellerRt.events.map((e) => e.table + e.type)))
check('thông báo "Khách đánh giá 5 sao"', sql(`select title from public."Notification" where "notificationId"='review-${done}'`) === 'Khách đánh giá 5 sao')

r = await send('GET', QUERY, seller.tok)
const o = r.json?.find?.((x) => x.orderId === done)
check('chủ quán đọc đánh giá kèm thẻ và ảnh', o && o.Review && !Array.isArray(o.Review) && o.Review.rating === 5
  && o.Review.ReviewTag.length === 1 && o.Review.ReviewImage[0].imageUrl === mine, JSON.stringify(o?.Review))
r = await send('GET', QUERY, other.tok)
check('quán khác không đọc được đánh giá', Array.isArray(r.json) && r.json.length === 0, JSON.stringify(r.json))
r = await fetch(`${URL_}/storage/v1/object/reviews/${mine.split('/reviews/')[1]}`, { method: 'DELETE', headers: { apikey: KEY, Authorization: `Bearer ${buyer2.tok}` } })
pub = await fetch(mine)
check('khách khác không xoá được ảnh', pub.status === 200, String(r.status))
const extra = await upload(buyer.tok, `${buyer.id}/${randomUUID()}.jpg`)
r = await fetch(extra.url.replace('/object/public/', '/object/'), { method: 'DELETE', headers: { apikey: KEY, Authorization: `Bearer ${buyer.tok}` } })
check('khách xoá được ảnh của mình (khi gửi lỗi)', r.status === 200 && (await fetch(extra.url)).status >= 400, String(r.status))

for (const x of [sellerRt, otherRt, buyerRt, buyer2Rt]) x.close()
console.log(failed ? `${failed} FAIL` : 'ALL OK')
process.exit(failed ? 1 : 0)
