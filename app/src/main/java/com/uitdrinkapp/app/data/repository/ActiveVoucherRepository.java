package com.uitdrinkapp.app.data.repository;

import android.content.Context;
import com.uitdrinkapp.app.data.model.SellerVoucher;
import com.uitdrinkapp.app.data.model.Voucher;
import java.util.ArrayList;
import java.util.List;

public final class ActiveVoucherRepository implements VoucherRepository {
    private final Context context;

    public ActiveVoucherRepository(Context context) {
        this.context = context.getApplicationContext();
    }

    @Override public List<Voucher> getVouchers(String shopId) {
        List<SellerVoucher> active = RepositoryProvider.get(context).sellerVouchers().getActive(shopId);
        List<Voucher> result = new ArrayList<>();
        for (SellerVoucher v : active) {
            result.add(new Voucher(
                    v.id,
                    v.code,
                    v.description(),
                    v.expiryDate.isEmpty() ? "Không thời hạn" : "Hạn: " + v.expiryDate
            ));
        }
        return result;
    }
}
