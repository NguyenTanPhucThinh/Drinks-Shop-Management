// Phần dùng chung của các Edge Function: xác thực người gọi, transaction, trả lỗi.
// Hàm nối thẳng vào Postgres bằng quyền máy chủ nên KHÔNG có RLS bảo vệ:
// mọi kiểm tra quyền phải viết trong hàm.
import postgres from 'npm:postgres@3.4.5'
import { withSupabase } from 'npm:@supabase/server@1.10.0'

export const db = postgres(Deno.env.get('SUPABASE_DB_URL')!, {
  prepare: false, // Pooler chế độ transaction không giữ prepared statement.
  max: 1,
  // bigint (tiền, Unix ms) trả về dạng số thay vì chuỗi; giá trị đều nhỏ hơn 2^53.
  types: {
    bigint: { to: 20, from: [20], serialize: (x: number) => String(x), parse: (x: string) => Number(x) },
  },
})

// deno-lint-ignore no-explicit-any
export type Tx = postgres.TransactionSql<any>
// deno-lint-ignore no-explicit-any
export type Body = Record<string, any>
/** Hẹn một việc chạy sau khi transaction đã lưu xong (như gửi thông báo đẩy); lỗi của nó không ảnh hưởng kết quả. */
export type Later = (job: () => Promise<void>) => void

/** Lỗi nghiệp vụ: câu trong message được hiện thẳng cho người dùng; code (nếu có) để app phân biệt lỗi. */
export class Refusal extends Error {
  constructor(message: string, readonly status = 400, readonly code = '') {
    super(message)
  }
}

/**
 * Nhận POST có JSON từ người đã đăng nhập, chạy handler trong một transaction:
 * lỗi ở bất kỳ bước nào thì không ghi gì. Trả kết quả với 200, {error} với 400/401, 500 khi máy chủ lỗi.
 */
export function serve(handler: (tx: Tx, authUserId: string, body: Body, later: Later) => Promise<unknown>) {
  Deno.serve(
    // withSupabase kiểm chữ ký JWT của người dùng; thiếu hoặc sai thì tự trả 401.
    withSupabase({ auth: 'user' }, async (req, ctx) => {
      if (req.method !== 'POST') return Response.json({ error: 'Chỉ nhận POST' }, { status: 405 })
      try {
        const uid = ctx.userClaims?.id
        if (typeof uid !== 'string') throw new Refusal('Vui lòng đăng nhập', 401)
        let body: unknown
        try {
          body = await req.json()
        } catch {
          body = null
        }
        if (typeof body !== 'object' || body === null || Array.isArray(body)) {
          throw new Refusal('Dữ liệu gửi lên không hợp lệ')
        }
        const jobs: (() => Promise<void>)[] = []
        const result = await db.begin((tx) => handler(tx, uid, body as Body, (job) => jobs.push(job)))
        const after = (async () => {
          for (const job of jobs) await job().catch((e) => console.error(e))
        })()
        // Chạy nền khi runtime cho phép, để người gọi không phải chờ FCM.
        // deno-lint-ignore no-explicit-any
        const runtime = (globalThis as any).EdgeRuntime
        if (runtime?.waitUntil) runtime.waitUntil(after)
        else await after
        return Response.json(result)
      } catch (e) {
        if (e instanceof Refusal) {
          return Response.json(e.code ? { error: e.message, code: e.code } : { error: e.message }, { status: e.status })
        }
        console.error(e)
        return Response.json({ error: 'Máy chủ đang lỗi, vui lòng thử lại sau' }, { status: 500 })
      }
    }),
  )
}

/** Chuỗi đã cắt khoảng trắng; giá trị không phải chuỗi thành rỗng. */
export function text(value: unknown): string {
  return typeof value === 'string' ? value.trim() : ''
}

/** Số nguyên app gửi lên; sai kiểu thì NaN để phép so sánh sau đó báo lỗi. */
export function int(value: unknown): number {
  return typeof value === 'number' && Number.isSafeInteger(value) ? value : NaN
}

/** Tiền kiểu Việt Nam như app: 15000 → "15.000đ". */
export function vnd(amount: number): string {
  return String(amount).replace(/\B(?=(\d{3})+(?!\d))/g, '.') + 'đ'
}

/** "1" và "01", "a2" và "A2" là cùng một bàn (giống DiningTable.key() trong app và index trong migration). */
export function tableKey(number: string): string {
  return number.trim().toUpperCase().replace(/^0+(?=\d)/, '')
}

/** Hồ sơ người mua của người gọi; chưa có thì báo lỗi. */
export async function buyerOf(tx: Tx, uid: string, message: string) {
  const [buyer] = await tx`select * from public."User" where "authUserId" = ${uid} and role = 'BUYER'`
  if (!buyer) throw new Refusal(message)
  return buyer
}
