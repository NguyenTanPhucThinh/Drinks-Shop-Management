-- Người nhận xoá hẳn thông báo của chính mình (vuốt để xoá, "Xoá đã đọc"). Không ai xoá được của người khác.
grant delete on public."Notification" to authenticated;
create policy "Notification: xoá của mình" on public."Notification" for delete to authenticated
  using (private.is_me("recipientId"));
