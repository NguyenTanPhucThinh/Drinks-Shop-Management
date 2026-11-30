package com.uitdrinkapp.app.ui.customer.order;

import android.content.Context;
import androidx.appcompat.app.AlertDialog;
import com.uitdrinkapp.app.R;
import com.uitdrinkapp.app.data.model.SellerVoucher;
import com.uitdrinkapp.app.data.repository.RepositoryProvider;
import java.util.List;
import java.util.function.Consumer;

/** Dialog listing the shop's running vouchers; the first entry clears the selection. */
final class VoucherChooser {
    private VoucherChooser() { }

    static void show(Context context, String selectedCode, Consumer<String> onPicked) {
        List<SellerVoucher> running = RepositoryProvider.get(context).sellerVouchers().getActive();
        String[] labels = new String[running.size() + 1];
        labels[0] = context.getString(R.string.thien_voucher_none_option);
        int selected = 0;
        for (int i = 0; i < running.size(); i++) {
            SellerVoucher voucher = running.get(i);
            labels[i + 1] = voucher.code + " — " + voucher.description();
            if (voucher.code.equalsIgnoreCase(selectedCode)) selected = i + 1;
        }
        new AlertDialog.Builder(context)
                .setTitle(R.string.thien_choose_voucher)
                .setSingleChoiceItems(labels, selected, (dialog, which) -> {
                    dialog.dismiss();
                    onPicked.accept(which == 0 ? "" : running.get(which - 1).code);
                })
                .setNegativeButton(R.string.thien_close, null)
                .show();
    }
}
