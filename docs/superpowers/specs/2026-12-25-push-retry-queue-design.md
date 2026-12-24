# Hàng đợi gửi lại thông báo đẩy (thiết kế ngắn)

## Vì sao
Hiện `notify()` (`supabase/functions/_shared/push.ts`) lưu dòng `Notification` rồi gửi FCM sau khi transaction xong.
Gửi lỗi thì chỉ ghi log; hàm bị tắt giữa chừng thì tin đẩy mất. Thông báo vẫn còn trong bảng và app đang mở
vẫn thấy qua Realtime, nhưng máy đang đóng app thì không nhận được. Nhóm cũng muốn có hàng đợi thật để trình bày
trong báo cáo kiến trúc.

## Mục tiêu / không làm / không được xảy ra
- Mục tiêu: tin đẩy gửi lỗi được gửi lại tự động; không chậm hơn bây giờ khi gửi được ngay.
- Không làm: không đổi app Android, không đổi cách Realtime chạy, không thêm máy chủ ngoài Supabase.
- Không được xảy ra: thông báo đã lưu mà tin đẩy không vào hàng đợi; một tin bị gửi lại mãi mãi;
  ai ngoài Supabase Cron gọi được hàm gửi lại.

## Cách làm đã chọn: A, Supabase Queues (`pgmq`)
Đã cân nhắc: B (cột `pushedAt`, `pushAttempts` trên `Notification`: ít thành phần hơn nhưng không phải hàng đợi thật),
RabbitMQ (cần máy chủ riêng chạy consumer). Người dùng chọn A.

1. Migration mới: bật `pgmq`, `pg_net`; tạo hàng đợi `push`; lịch Cron mỗi phút gọi Edge Function `retry-pushes`
   qua `net.http_post`, địa chỉ project và secret key đọc từ Vault (theo tài liệu Supabase "Scheduling Edge Functions").
2. `notify()`: trong cùng transaction với `insert Notification`, gọi `pgmq.send('push', {notificationId}, 60)`
   (ẩn 60 giây để Cron không lấy trùng lúc đang gửi ngay). Sau transaction vẫn gửi FCM ngay như cũ;
   gửi xong (mọi máy thành công, hoặc 404 thì xoá `PushToken` như cũ) thì `pgmq.delete` tin đó.
3. Edge Function `retry-pushes`: chỉ nhận lời gọi có secret key; `pgmq.read('push', 60, 50)`; với mỗi tin:
   `Notification` không còn (người dùng đã xoá) thì xoá tin; gửi được thì xoá tin; lỗi thì để nguyên (60 giây sau hiện lại);
   tin đã đọc từ 5 lần thì `pgmq.archive` (để xem lại, không gửi nữa).
4. Gửi lại có thể tới lại máy đã nhận được (một người có nhiều máy, chỉ một máy lỗi). Chấp nhận, vì app bỏ qua tin
   trùng mã thông báo (`OrderSystemNotifications.arrived` dùng cùng mã).

## Ràng buộc
- Secret key và địa chỉ project chỉ nằm trong Vault của project thật, người dùng tự chạy lệnh tạo; không commit.
- Remote Supabase: người dùng tự `db push` và `functions deploy`.
- Sửa Edge Function thì chạy lại test máy chủ trong `supabase/tests/`; thêm ca cho hàng đợi vào `push_test.mjs`.

## Để người làm tự quyết
Cách `retry-pushes` kiểm secret key (so header với biến môi trường có sẵn của Edge Function), tên lịch Cron,
cách tách hàm gửi FCM trong `push.ts` để cả hai nơi dùng chung.
