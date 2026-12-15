package com.uitdrinkapp.app.data.repository;
import com.uitdrinkapp.app.data.model.Voucher;
import java.util.List;
public interface VoucherRepository { List<Voucher> getVouchers(String shopId); }
