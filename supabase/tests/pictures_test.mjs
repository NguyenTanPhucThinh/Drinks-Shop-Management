// Logo quán và ảnh đại diện (migration 20261223070000): kho avatars, cột Shop.logoUrl, User.avatarUrl.
// node pictures_test.mjs <local.env>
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
  const h = { apikey: KEY, 'Content-Type': 'application/json', Prefer: 'return=representation' } // như SupabaseClient.rest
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
const JPEG = Buffer.from([0xff, 0xd8, 0xff, 0xe0, 0, 0x10, 0x4a, 0x46, 0x49, 0x46, 0, 1, 0xff, 0xd9])
async function upload(tok, bucket, path) {
  const r = await fetch(`${URL_}/storage/v1/object/${bucket}/${path}`, { method: 'POST', body: JPEG,
    headers: { apikey: KEY, Authorization: `Bearer ${tok}`, 'Content-Type': 'image/jpeg' } })
  return { status: r.status, url: `${URL_}/storage/v1/object/public/${bucket}/${path}` }
}
const del = (tok, bucket, path) => fetch(`${URL_}/storage/v1/object/${bucket}/${path}`,
  { method: 'DELETE', headers: { apikey: KEY, Authorization: `Bearer ${tok}` } }).then((r) => r.status)

const seller = await account('SELLER'), other = await account('SELLER'), buyer = await account('BUYER'), buyer2 = await account('BUYER')

// Ảnh đại diện: giống SupabaseAuthRepository.updateAvatar.
let up = await upload(buyer.tok, 'avatars', `${buyer.id}/${randomUUID()}.jpg`)
check('khách tải ảnh đại diện vào thư mục của mình', up.status === 200, up.status)
let r = await send('PATCH', `/rest/v1/User?id=eq.${buyer.id}`, buyer.tok, { avatarUrl: up.url })
check('khách lưu avatarUrl của mình', r.status === 200 && r.json?.[0]?.avatarUrl === up.url, JSON.stringify(r))
check('ai có địa chỉ đều xem được ảnh', (await fetch(up.url)).status === 200)
let bad = await upload(buyer2.tok, 'avatars', `${buyer.id}/${randomUUID()}.jpg`)
check('không tải được vào thư mục người khác', bad.status >= 400, bad.status)
check('không xoá được ảnh của người khác', (await del(buyer2.tok, 'avatars', up.url.split('/avatars/')[1])) >= 400
  || (await fetch(up.url)).status === 200)
r = await send('PATCH', `/rest/v1/User?id=eq.${buyer.id}`, buyer2.tok, { avatarUrl: up.url })
check('không sửa được avatarUrl người khác', r.status >= 400 || (r.json ?? []).length === 0, JSON.stringify(r))
r = await send('PATCH', `/rest/v1/User?id=eq.${buyer.id}`, buyer.tok, { avatarUrl: 'https://example.com/a.jpg' })
check('avatarUrl phải là ảnh trong thư mục của mình ở kho avatars', r.status >= 400, JSON.stringify(r))
const mine2 = await upload(buyer2.tok, 'avatars', `${buyer2.id}/${randomUUID()}.jpg`)
r = await send('PATCH', `/rest/v1/User?id=eq.${buyer.id}`, buyer.tok, { avatarUrl: mine2.url })
check('không gắn ảnh của người khác làm avatar', r.status >= 400, JSON.stringify(r))
check('khách xoá được ảnh cũ của mình', (await del(buyer.tok, 'avatars', up.url.split('/avatars/')[1])) === 200)

// Logo quán: giống SupabaseCatalog.Shops.updateLogo (kho catalog, thư mục <shopId>/).
up = await upload(seller.tok, 'catalog', `${seller.shop.id}/${randomUUID()}.jpg`)
r = await send('PATCH', `/rest/v1/Shop?id=eq.${seller.shop.id}`, seller.tok, { logoUrl: up.url })
check('chủ quán lưu logo', r.status === 200 && r.json?.[0]?.logoUrl === up.url, JSON.stringify(r))
r = await send('GET', `/rest/v1/Shop?select=logoUrl&id=eq.${seller.shop.id}`, buyer.tok)
check('khách đọc được logo quán', r.json?.[0]?.logoUrl === up.url, JSON.stringify(r))
r = await send('PATCH', `/rest/v1/Shop?id=eq.${seller.shop.id}`, other.tok, { logoUrl: up.url })
check('chủ quán khác không sửa được logo', r.status >= 400 || (r.json ?? []).length === 0, JSON.stringify(r))
r = await send('PATCH', `/rest/v1/Shop?id=eq.${seller.shop.id}`, seller.tok, { logoUrl: 'https://example.com/logo.jpg' })
check('logo phải là ảnh trong thư mục của quán', r.status >= 400, JSON.stringify(r))
r = await send('PATCH', `/rest/v1/Shop?id=eq.${seller.shop.id}`, seller.tok, { logoUrl: null })
check('bỏ logo (NULL) vẫn được', r.status === 200, JSON.stringify(r))

console.log(failed ? `${failed} ca FAIL` : 'ALL OK')
process.exit(failed ? 1 : 0)
