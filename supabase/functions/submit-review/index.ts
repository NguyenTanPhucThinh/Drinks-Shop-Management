// Khách đánh giá đơn đã hoàn thành của mình, mỗi đơn một lần. Ảnh đã được app tải lên kho "reviews",
// trong thư mục "<User.id>/" của khách. Giống storeReview (LocalBuyerOrderRepository) và
// NotificationEvents.reviewReceived trong app: đổi một bên thì sửa cả bên kia.
//
// Gửi: {"orderId", "rating": 1..5, "comment", "tags": ["..."], "imageUrls": ["https://.../reviews/<User.id>/x.jpg"]}
// Trả: dòng "Review".
import { buyerOf, Refusal, serve, text } from '../_shared/server.ts'
import { notify } from '../_shared/push.ts'

const MAX_IMAGES = 10

serve(async (tx, uid, body, later) => {
  const buyer = await buyerOf(tx, uid, 'Vui lòng đăng nhập')
  const [order] = await tx`
    select o."orderId", o.status, s."ownerId" from public."Order" o
    join public."Shop" s on s.id = o."shopId"
    where o."orderId" = ${text(body.orderId)} and o."customerId" = ${buyer.id}
    for update of o`
  if (!order || order.status !== 'COMPLETED') throw new Refusal('Chỉ có thể đánh giá đơn đã hoàn thành')
  const rating = body.rating
  if (!Number.isInteger(rating) || rating < 1 || rating > 5) throw new Refusal('Số sao không hợp lệ')
  const [already] = await tx`select 1 from public."Review" where "orderId" = ${order.orderId}`
  if (already) throw new Refusal('Đơn này đã được đánh giá')

  const tags = [...new Set((Array.isArray(body.tags) ? body.tags : []).map(text).filter((t) => t.trim() !== ''))]
  const urls = (Array.isArray(body.imageUrls) ? body.imageUrls : []).map(text)
  if (urls.length > MAX_IMAGES) throw new Refusal(`Tối đa ${MAX_IMAGES} ảnh cho mỗi đánh giá`)
  // Chỉ nhận ảnh trên chính project này, đã nằm trong thư mục của chính khách trong kho "reviews".
  // PUBLIC_SUPABASE_URL chỉ đặt khi chạy cục bộ: ở đó SUPABASE_URL là địa chỉ nội bộ, khác địa chỉ app dùng.
  const prefix = (Deno.env.get('PUBLIC_SUPABASE_URL') ?? Deno.env.get('SUPABASE_URL')) + '/storage/v1/object/public/reviews/'
  for (const url of urls) {
    let name = ''
    try {
      if (url.startsWith(prefix)) name = decodeURIComponent(url.slice(prefix.length))
    } catch { /* %-mã sai: coi như ảnh không hợp lệ */ }
    const mine = name.startsWith(buyer.id + '/') && !name.slice(buyer.id.length + 1).includes('/')
    const [found] = !mine ? [] : await tx`select 1 from storage.objects where bucket_id = 'reviews' and name = ${name}`
    if (!found) throw new Refusal('Có ảnh chưa tải lên được, vui lòng chọn lại ảnh')
  }

  const comment = text(body.comment).trim()
  const [review] = await tx`
    insert into public."Review" ${tx({ orderId: order.orderId, rating, comment })} returning *`
  if (tags.length > 0) {
    await tx`insert into public."ReviewTag" ${tx(tags.map((tag) => ({ reviewId: review.reviewId, tag })))}`
  }
  if (urls.length > 0) {
    await tx`insert into public."ReviewImage" ${tx(urls.map((imageUrl, position) =>
      ({ reviewId: review.reviewId, position, imageUrl })))}`
  }
  await notify(tx, later, {
    notificationId: `review-${order.orderId}`, recipientId: order.ownerId, recipientType: 'SELLER',
    category: 'SYSTEM', type: 'REVIEW_RECEIVED', title: `Khách đánh giá ${rating} sao`,
    body: comment !== '' ? comment : `Đơn #${order.orderId}`, createdAt: review.createdAt,
    referenceType: 'ORDER', referenceId: order.orderId,
  })
  return review
})
