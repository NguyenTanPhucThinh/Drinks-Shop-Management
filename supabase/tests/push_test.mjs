// Thông báo đẩy FCM: register-push-token, bảng PushToken; phần chuẩn bị chép từ orders_test.mjs. Giai đoạn 3b trên Supabase cục bộ: place-order, đọc đơn (như SupabaseOrders.QUERY), update-order,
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


const seller = await account('SELLER'), buyer = await account('BUYER'), buyer2 = await account('BUYER')
const token = 'fcm-' + randomUUID()
let r = await fn('register-push-token', buyer.tok, { token, userId: buyer.id })
check('khách gắn mã máy với hồ sơ của mình', r.status === 200, JSON.stringify(r))
check('bảng PushToken có dòng', sql(`select "userId" from public."PushToken" where token='${token}'`) === buyer.id)
r = await fn('register-push-token', buyer.tok, { token, userId: buyer2.id })
check('không gắn mã máy vào hồ sơ người khác', r.status === 401, JSON.stringify(r))
r = await fn('register-push-token', buyer.tok, { userId: buyer.id })
check('thiếu mã máy bị từ chối', r.status === 400, JSON.stringify(r))
r = await fn('register-push-token', buyer2.tok, { token, userId: buyer2.id })
check('máy đăng nhập tài khoản khác: mã chuyển sang hồ sơ mới', r.status === 200
  && sql(`select "userId" from public."PushToken" where token='${token}'`) === buyer2.id, JSON.stringify(r))
r = await send('GET', '/rest/v1/PushToken?select=*', buyer2.tok)
check('app không đọc được bảng PushToken qua REST', r.status >= 400 || (Array.isArray(r.json) && r.json.length === 0), JSON.stringify(r))
r = await send('POST', '/rest/v1/PushToken', buyer2.tok, { token: 'x', userId: buyer2.id })
check('app không ghi được bảng PushToken qua REST', r.status >= 400, JSON.stringify(r))
const sellerToken = 'fcm-' + randomUUID()
await fn('register-push-token', seller.tok, { token: sellerToken, userId: seller.id })
check('chủ quán có mã máy (để orders_test thử gửi đẩy với khoá giả)', sql(`select count(*) from public."PushToken" where "userId"='${seller.id}'`) === '1')
const s = seller.shop.id, cat = 'cat_' + randomUUID(), prod = 'prod_' + randomUUID(), tableId = 'table_' + randomUUID()
sql(`insert into public."Category"(id,"shopId",name) values ('${cat}','${s}','Trà');
 insert into public."Product"(id,"categoryId",name) values ('${prod}','${cat}','Trà đào');
 insert into public."ProductSize"("productId",size,price) values ('${prod}','S',30000),('${prod}','M',35000),('${prod}','L',40000);
 insert into public."ProductTemperature"("productId",temperature) values ('${prod}','ICED');
 insert into public."ProductSugar"("productId","sugarPercent") values ('${prod}',50);
 insert into public."Topping"(id,"shopId",name,price,available) values ('top_${randomUUID()}','${s}','Trân châu',5000,true);
 insert into public."DiningTable"(id,"shopId","tableNumber",area,active) values ('${tableId}','${s}','07','',true);`)
await fn('join-table', buyer.tok, { shopCode: seller.shop.code, tableNumber: '07' })
const placed = await fn('place-order', buyer.tok, { lines: [{ productId: prod, size: 'M', temperature: 'ICED', sugarPercent: 50, icePercent: 100, quantity: 1, sizePrice: 35000, toppings: [] }],
  voucherCode: '', paymentMethod: 'CASH', provider: null, fulfillmentMethod: 'AT_COUNTER', note: '', shownTotal: null })
check('gửi FCM lỗi (khoá giả) vẫn đặt được đơn', placed.status === 200 && sql(`select count(*) from public."Order" where "orderId"='${placed.json?.orderId}'`) === '1', JSON.stringify(placed))
check('thông báo vẫn được lưu', sql(`select count(*) from public."Notification" where "referenceId"='${placed.json?.orderId}'`) === '1')

// Hàng đợi gửi lại (migration 20261225000000, retry-pushes). Khoá FCM giả nên gửi luôn lỗi.
check('có hàng đợi push', sql("select count(*) from pgmq.list_queues() where queue_name='push'") === '1')
check('có lịch Cron retry-pushes', sql("select count(*) from cron.job where jobname='retry-pushes'") === '1')
const note = sql(`select "notificationId" from public."Notification" where "referenceId"='${placed.json?.orderId}'`)
const inQueue = (id) => sql(`select count(*) from pgmq.q_push where message->>'notificationId'='${id}'`)
const archived = (id) => sql(`select count(*) from pgmq.a_push where message->>'notificationId'='${id}'`)
check('gửi ngay lỗi: tin còn trong hàng đợi', inQueue(note) === '1')
const retry = async (headers) => {
  const res = await fetch(URL_ + '/functions/v1/retry-pushes', { method: 'POST', headers: { 'Content-Type': 'application/json', ...headers }, body: '{}' })
  const t = await res.text(); let j = null; try { j = JSON.parse(t) } catch { j = t.slice(0, 80) }
  return { status: res.status, json: j }
}
check('retry-pushes từ chối publishable key', (await retry({ apikey: KEY })).status === 401)
check('retry-pushes từ chối JWT người dùng', (await retry({ apikey: KEY, Authorization: `Bearer ${buyer.tok}` })).status === 401)
const show = (id) => sql(`select pgmq.set_vt('push', msg_id, 0) from pgmq.q_push where message->>'notificationId'='${id}'`)
show(note)
r = await retry({ apikey: env.SECRET_KEY })
check('gửi lại lỗi: tin vẫn còn, đã đọc 1 lần', r.status === 200 && inQueue(note) === '1'
  && sql(`select read_ct from pgmq.q_push where message->>'notificationId'='${note}'`) === '1', JSON.stringify(r))
for (let i = 2; i <= 5; i++) { show(note); await retry({ apikey: env.SECRET_KEY }) }
check('lỗi đủ 5 lần: tin chuyển sang archive', inQueue(note) === '0' && archived(note) === '1')
const noToken = sql(`with x as (insert into public."Notification" ("notificationId","recipientId","recipientType",category,type,title,body,"createdAt","referenceType","referenceId")
  select 'retry-' || gen_random_uuid(), '${buyer.id}', 'BUYER', category, type, title, body, "createdAt", "referenceType", "referenceId"
  from public."Notification" where "notificationId"='${note}' returning "notificationId") select "notificationId" from x`)
sql(`select pgmq.send('push', jsonb_build_object('notificationId', '${noToken}'))`)
const gone = 'missing-' + randomUUID()
sql(`select pgmq.send('push', jsonb_build_object('notificationId', '${gone}'))`)
r = await retry({ apikey: env.SECRET_KEY })
check('người nhận không có mã máy: tin bị xoá', inQueue(noToken) === '0' && archived(noToken) === '0', JSON.stringify(r))
check('thông báo đã bị xoá: tin bị bỏ', inQueue(gone) === '0' && archived(gone) === '0', JSON.stringify(r))
console.log(failed ? `${failed} FAIL` : 'ALL OK')
process.exit(failed ? 1 : 0)
