package com.uitdrinkapp.app.ui.customer.order;

import android.content.Context;
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.Fragment;
import com.uitdrinkapp.app.R;
import com.uitdrinkapp.app.data.model.SellerVoucher;
import com.uitdrinkapp.app.data.model.ShopSession;
import com.uitdrinkapp.app.data.repository.RepositoryProvider;
import java.util.Collections;
import java.util.List;
import java.util.function.Consumer;

/** Dialog listing the shop's running vouchers; the first entry clears the selection. */
final class VoucherChooser {
    private VoucherChooser() { }

    static void show(Fragment fragment, String selectedCode, Consumer<String> onPicked) {
        Context context = fragment.requireContext();
        RepositoryProvider repositories = RepositoryProvider.get(context);
        ShopSession session = repositories.sessions().getSession();
        List<SellerVoucher> running = session == null ? Collections.emptyList()
                : repositories.sellerVouchers().getActive(session.getShopId());
        String[] labels = new String[running.size() + 1];
        labels[0] = context.getString(R.string.thien_voucher_none_option);
        int selected = 0;
        for (int i = 0; i < running.size(); i++) {
            SellerVoucher voucher = running.get(i);
            labels[i + 1] = voucher.code + " — " + voucher.description();
            if (voucher.code.equalsIgnoreCase(selectedCode)) selected = i + 1;
        }
        ViewDialogs.show(fragment, new AlertDialog.Builder(context)
                .setTitle(R.string.thien_choose_voucher)
                .setSingleChoiceItems(labels, selected, (dialog, which) -> {
                    dialog.dismiss();
                    onPicked.accept(which == 0 ? "" : running.get(which - 1).code);
                })
                .setNegativeButton(R.string.thien_close, null)
                .create());
    }
}
