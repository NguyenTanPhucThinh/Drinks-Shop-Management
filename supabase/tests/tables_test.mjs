// Giai đoạn 3a trên Supabase cục bộ: bàn qua REST, join-table, clear-table, Realtime theo RLS.
// Gửi đúng các request và tin WebSocket mà SupabaseTables/SupabaseRealtime gửi. node tables_test.mjs <local.env>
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
async function send(method, path, token, body, prefer) {
  const h = { apikey: KEY, 'Content-Type': 'application/json' }
  if (token) h.Authorization = `Bearer ${token}`
  if (path.startsWith('/rest/')) h.Prefer = prefer ?? (method === 'POST' ? 'return=representation,resolution=merge-duplicates' : 'return=representation')
  const r = await fetch(URL_ + path, { method, headers: h, body: body && JSON.stringify(body) })
  const t = await r.text(); let j = null; try { j = t.trim() ? JSON.parse(t) : null } catch { j = t.slice(0, 80) }
  return { status: r.status, json: j }
}
async function account(role) {
  const r = await send('POST', '/auth/v1/signup', null, { email: `tbl-${randomUUID()}@example.test`, password: randomBytes(10).toString('hex') })
  const tok = r.json.access_token
  const p = await send('POST', '/functions/v1/create-my-profile', tok, { role, fullName: 'Bàn ' + role, phone: '' })
  const shops = await send('GET', '/rest/v1/Shop?select=*', tok)
  return { tok, id: p.json.id, shop: shops.json.find((s) => s.ownerId === p.json.id) }
}
/** Như SupabaseRealtime: một kênh, nghe mọi thay đổi của DiningTable, TableSession. */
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
    config: { postgres_changes: ['DiningTable', 'TableSession'].map((table) => ({ event: '*', schema: 'public', table })),
      private: false, broadcast: { self: false }, presence: { enabled: false } }, access_token: tok })
  return { events, ready, close: () => ws.close() }
}

const seller = await account('SELLER'), other = await account('SELLER')
const buyer = await account('BUYER'), buyer2 = await account('BUYER')
const sellerRt = listen(seller.tok), otherRt = listen(other.tok), buyerRt = listen(buyer.tok), buyer2Rt = listen(buyer2.tok)
await Promise.race([Promise.all([sellerRt.ready, otherRt.ready, buyerRt.ready, buyer2Rt.ready]), sleep(15000)])

const tableId = 'table_' + randomUUID()
let r = await send('POST', '/rest/v1/DiningTable', seller.tok, { id: tableId, shopId: seller.shop.id, tableNumber: '05', area: 'Tầng 1', active: true })
check('chủ quán tạo bàn', r.status === 201, JSON.stringify(r))
r = await send('POST', '/rest/v1/DiningTable', seller.tok, { id: 'table_' + randomUUID(), shopId: seller.shop.id, tableNumber: '5', area: '', active: true })
check('số bàn "5" trùng "05" bị chặn (23505)', r.json?.code === '23505', JSON.stringify(r))
r = await send('POST', '/rest/v1/DiningTable', other.tok, { id: 'table_' + randomUUID(), shopId: seller.shop.id, tableNumber: '99', area: '', active: true })
check('quán khác không tạo bàn trong quán này', r.status >= 400, JSON.stringify(r))
r = await send('POST', '/rest/v1/DiningTable', seller.tok, { id: tableId, shopId: seller.shop.id, tableNumber: '05', area: 'Tầng 2', active: true })
check('sửa bàn bằng upsert', r.status === 200 && r.json[0].area === 'Tầng 2', JSON.stringify(r))

const LIST = '/rest/v1/DiningTable?select=*,TableSession(id)&TableSession.leftAt=is.null'
r = await send('GET', LIST, buyer.tok)
check('khách không xem được danh sách bàn', Array.isArray(r.json) && r.json.length === 0, JSON.stringify(r))

r = await send('POST', '/functions/v1/join-table', buyer.tok, { shopCode: 'TS-KHONGCO', tableNumber: '05' })
check('sai mã quán trả code SHOP_NOT_FOUND', r.json?.code === 'SHOP_NOT_FOUND', JSON.stringify(r))
r = await send('POST', '/functions/v1/join-table', buyer.tok, { shopCode: seller.shop.code, tableNumber: '77' })
check('bàn chưa có trả code TABLE_NOT_FOUND', r.json?.code === 'TABLE_NOT_FOUND', JSON.stringify(r))
await send('PATCH', `/rest/v1/DiningTable?id=eq.${tableId}`, seller.tok, { active: false })
r = await send('POST', '/functions/v1/join-table', buyer.tok, { shopCode: seller.shop.code, tableNumber: '5' })
check('bàn tạm ngưng trả code TABLE_PAUSED', r.json?.code === 'TABLE_PAUSED', JSON.stringify(r))
await send('PATCH', `/rest/v1/DiningTable?id=eq.${tableId}`, seller.tok, { active: true })

sellerRt.events.length = 0; otherRt.events.length = 0; buyer2Rt.events.length = 0
r = await send('POST', '/functions/v1/join-table', buyer.tok, { shopCode: seller.shop.code.toLowerCase(), tableNumber: '5' })
const sessionId = r.json?.id
check('khách vào bàn, trả kèm shopId và số bàn đã lưu', r.status === 200 && r.json.shopId === seller.shop.id && r.json.tableNumber === '05', JSON.stringify(r))
await sleep(2000)
check('Realtime: chủ quán nhận ngay phiên mới', sellerRt.events.some((e) => e.table === 'TableSession' && e.type === 'INSERT'), JSON.stringify(sellerRt.events))
check('Realtime: quán khác không nhận', otherRt.events.length === 0, JSON.stringify(otherRt.events))
check('Realtime: khách khác không nhận', buyer2Rt.events.length === 0, JSON.stringify(buyer2Rt.events))
r = await send('GET', LIST, seller.tok)
const row = r.json?.find((t) => t.id === tableId)
check('danh sách của chủ quán thấy bàn đang có phiên mở', row && row.TableSession.length === 1, JSON.stringify(r))

r = await send('PATCH', `/rest/v1/DiningTable?id=eq.${tableId}`, seller.tok, { area: 'Tầng 3' })
check('bàn đang phục vụ: không sửa khu vực qua REST (DT001)', r.json?.code === 'DT001', JSON.stringify(r))
r = await send('POST', '/rest/v1/DiningTable', seller.tok, { id: tableId, shopId: seller.shop.id, tableNumber: '06', area: 'Tầng 2', active: true })
check('bàn đang phục vụ: không đổi số bàn qua upsert (DT001)', r.json?.code === 'DT001', JSON.stringify(r))
r = await send('PATCH', `/rest/v1/DiningTable?id=eq.${tableId}`, seller.tok, { active: false })
check('bàn đang phục vụ: không tạm ngưng được (DT001)', r.json?.code === 'DT001', JSON.stringify(r))
r = await send('POST', '/functions/v1/clear-table', other.tok, { tableId, confirmed: true })
check('quán khác không dọn được bàn', r.status === 400, JSON.stringify(r))
r = await send('POST', '/functions/v1/clear-table', buyer.tok, { tableId, confirmed: true })
check('khách không dọn được bàn', r.status === 400, JSON.stringify(r))

// Đơn của phiên này (giai đoạn 3b mới có đơn trên máy chủ; ở đây chèn thẳng để thử quy tắc dọn bàn).
const orderId = 'order_' + randomUUID()
sql(`insert into public."Order" ("orderId","shopId","customerId","fulfillmentMethod","tableSessionId","tableNumber","customerName","paymentMethod",subtotal,status)
     values ('${orderId}','${seller.shop.id}','${buyer.id}','AT_COUNTER','${sessionId}','05','Khách','CASH',30000,'PENDING')`)
r = await send('POST', '/functions/v1/clear-table', seller.tok, { tableId, confirmed: true })
check('còn đơn chờ thì chặn dọn bàn (WAITING_ORDERS)', r.json?.code === 'WAITING_ORDERS', JSON.stringify(r))
sql(`update public."Order" set status = 'PREPARING' where "orderId" = '${orderId}'`)
r = await send('POST', '/functions/v1/clear-table', seller.tok, { tableId })
check('còn đơn đang pha mà chưa xác nhận thì hỏi (CONFIRM_NEEDED)', r.json?.code === 'CONFIRM_NEEDED', JSON.stringify(r))

buyerRt.events.length = 0; buyer2Rt.events.length = 0
r = await send('POST', '/functions/v1/clear-table', seller.tok, { tableId, confirmed: true })
check('đã xác nhận thì dọn được', r.status === 200 && r.json.cleared === 1, JSON.stringify(r))
await sleep(2000)
check('Realtime: khách nhận ngay phiên của mình đã kết thúc',
  buyerRt.events.some((e) => e.table === 'TableSession' && e.type === 'UPDATE' && e.record.id === sessionId && e.record.leftAt), JSON.stringify(buyerRt.events))
check('Realtime: khách khác không nhận', buyer2Rt.events.length === 0, JSON.stringify(buyer2Rt.events))
r = await send('PATCH', `/rest/v1/DiningTable?id=eq.${tableId}`, seller.tok, { area: 'Tầng 3' })
check('dọn bàn xong thì sửa được', r.status === 200 && r.json[0].area === 'Tầng 3', JSON.stringify(r))
r = await send('GET', `/rest/v1/TableSession?select=leftAt&id=eq.${sessionId}`, buyer.tok)
check('khách đọc lại phiên thấy leftAt', r.json?.[0]?.leftAt > 0, JSON.stringify(r))
r = await send('GET', `/rest/v1/TableSession?select=leftAt&id=eq.${sessionId}`, buyer2.tok)
check('khách khác không đọc được phiên này', Array.isArray(r.json) && r.json.length === 0, JSON.stringify(r))

// Vào bàn lần nữa thì phiên cũ đóng, phiên mới mở.
await send('POST', '/functions/v1/join-table', buyer.tok, { shopCode: seller.shop.code, tableNumber: '05' })
const first = (await send('POST', '/functions/v1/join-table', buyer.tok, { shopCode: seller.shop.code, tableNumber: '05' })).json.id
r = await send('GET', `/rest/v1/TableSession?select=id,leftAt&customerId=eq.${buyer.id}&leftAt=is.null`, buyer.tok)
check('mỗi khách chỉ có một phiên mở', r.json.length === 1 && r.json[0].id === first, JSON.stringify(r))

// Đơn chờ không thoát được quy tắc dọn bàn khi khách đổi bàn.
const table2 = 'table_' + randomUUID()
await send('POST', '/rest/v1/DiningTable', seller.tok, { id: table2, shopId: seller.shop.id, tableNumber: '06', area: '', active: true })
const waitId = 'order_' + randomUUID()
sql(`insert into public."Order" ("orderId","shopId","customerId","fulfillmentMethod","tableSessionId","tableNumber","customerName","paymentMethod",subtotal,status)
     values ('${waitId}','${seller.shop.id}','${buyer.id}','AT_COUNTER','${first}','05','Khách','CASH',30000,'PENDING')`)
r = await send('POST', '/functions/v1/join-table', buyer.tok, { shopCode: seller.shop.code, tableNumber: '06' })
check('còn đơn chờ ở bàn 05 thì không sang bàn 06 được', r.json?.code === 'WAITING_ORDERS' && /05/.test(r.json?.error), JSON.stringify(r))
r = await send('POST', '/functions/v1/join-table', buyer.tok, { shopCode: seller.shop.code, tableNumber: '05' })
check('quét lại đúng bàn đang chờ đơn thì vẫn vào được', r.status === 200, JSON.stringify(r))
sql(`update public."TableSession" set "leftAt" = "joinedAt" where id = '${first}'`) // đơn chờ thuộc phiên đã đóng
r = await send('POST', '/functions/v1/clear-table', seller.tok, { tableId, confirmed: true })
check('đơn chờ của phiên đã đóng vẫn chặn dọn bàn', r.json?.code === 'WAITING_ORDERS', JSON.stringify(r))
sql(`update public."Order" set status = 'CANCELLED' where "orderId" = '${waitId}'`)
r = await send('POST', '/functions/v1/clear-table', seller.tok, { tableId })
check('đơn đang pha của phiên đã đóng (đã dọn trước đó) không hỏi lại', r.status === 200, JSON.stringify(r))

// Tự đóng phiên sau 2 tiếng không hoạt động (migration 20261223060000). Gọi thẳng hàm thay vì chờ cron.
const H3 = 3 * 60 * 60 * 1000, M30 = 30 * 60 * 1000
const leftAt = (id) => sql(`select coalesce("leftAt"::text, 'mở') from public."TableSession" where id = '${id}'`)
const closeIdle = () => sql('select private.close_idle_table_sessions()')
const order = (sid, status, ago) => sql(`insert into public."Order"("orderId","shopId","customerId","createdAt","fulfillmentMethod",
  "tableSessionId","tableNumber","customerName","paymentMethod",subtotal,status) values ('DH${randomBytes(4).toString('hex').toUpperCase()}',
  '${seller.shop.id}','${buyer.id}',(extract(epoch from now())*1000)::bigint - ${ago},'AT_COUNTER','${sid}','05','Khách','CASH',10000,'${status}')`)
const sitFor = async (ago) => {
  const id = (await send('POST', '/functions/v1/join-table', buyer.tok, { shopCode: seller.shop.code, tableNumber: '05' })).json.id
  sql(`update public."TableSession" set "joinedAt" = "joinedAt" - ${ago} where id = '${id}'`)
  return id
}
let sid = await sitFor(H3)
closeIdle()
check('vào bàn 3 tiếng không gọi món: phiên tự đóng', leftAt(sid) !== 'mở', leftAt(sid))
sid = await sitFor(H3); order(sid, 'COMPLETED', M30)
closeIdle()
check('vào bàn 3 tiếng nhưng vừa đặt đơn 30 phút trước: giữ phiên', leftAt(sid) === 'mở', leftAt(sid))
sql(`update public."Order" set "createdAt" = "createdAt" - ${H3} where "tableSessionId" = '${sid}'`)
closeIdle()
check('đơn cuối đã xong từ hơn 2 tiếng trước: phiên tự đóng', leftAt(sid) !== 'mở', leftAt(sid))
sid = await sitFor(H3); order(sid, 'PREPARING', H3)
closeIdle()
check('quá 2 tiếng nhưng còn đơn đang pha: giữ phiên', leftAt(sid) === 'mở', leftAt(sid))
check('job cron đã được hẹn mỗi 5 phút',
  sql(`select schedule from cron.job where jobname = 'close-idle-table-sessions'`) === '*/5 * * * *')
r = await send('POST', '/rest/v1/rpc/close_idle_table_sessions', buyer.tok, {})
check('app không tự gọi được hàm đóng phiên', r.status >= 400, JSON.stringify(r))

for (const rt of [sellerRt, otherRt, buyerRt, buyer2Rt]) rt.close()
console.log(failed ? `${failed} ca FAIL` : 'Tất cả OK')
process.exit(failed ? 1 : 0)
