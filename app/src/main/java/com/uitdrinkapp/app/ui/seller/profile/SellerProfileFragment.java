package com.uitdrinkapp.app.ui.seller.profile;

import com.uitdrinkapp.app.ui.common.Buttons;
import android.app.TimePickerDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.util.Patterns;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import com.uitdrinkapp.app.MainActivity;
import com.uitdrinkapp.app.R;
import com.uitdrinkapp.app.data.model.Shop;
import com.uitdrinkapp.app.data.model.User;
import com.uitdrinkapp.app.data.repository.AuthRepository;
import com.uitdrinkapp.app.data.repository.RepositoryProvider;
import com.uitdrinkapp.app.data.repository.ShopRepository;
import com.uitdrinkapp.app.databinding.FragmentSellerProfileBinding;
import com.uitdrinkapp.app.ui.common.ChangePasswordDialog;
import com.uitdrinkapp.app.ui.common.ProfilePictures;
import androidx.activity.result.ActivityResultLauncher;

import com.uitdrinkapp.app.utils.Background;
import com.uitdrinkapp.app.utils.ThemeManager;

import java.util.Calendar;
import java.util.Locale;

public final class SellerProfileFragment extends Fragment {
    private FragmentSellerProfileBinding binding;
    private String selectedOpenTime = "07:00";
    private String selectedCloseTime = "22:00";
    private String shopId;
    private final ActivityResultLauncher<String> pickLogo = ProfilePictures.picker(this,
            () -> binding == null ? null : binding.tvChangeLogo,
            () -> binding == null ? null : binding.ivSellerLogo,
            (app, copied) -> {
                Shop saved = RepositoryProvider.get(app).shops().updateLogo(shopId, copied);
                return saved == null || saved.getLogoUrl().isEmpty() ? null : saved.getLogoUrl();
            });

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater,
            @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        binding = FragmentSellerProfileBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        RepositoryProvider repo = RepositoryProvider.get(requireContext());
        AuthRepository auth = repo.auth();
        ShopRepository shopRepo = repo.shops();

        shopId = repo.sellerShopId();
        Shop shop = shopRepo.findById(shopId);
        User me = auth.getCurrentUser();
        if (me != null) binding.etSellerLoginEmail.setText(me.email);

        if (shop != null) {
            binding.etSellerShopName.setText(shop.getName());
            binding.tvSellerHeaderShopName.setText(shop.getName());
            binding.tvSellerShopCode.setText(getString(R.string.seller_shop_code, shop.getCode()));
            binding.btnSellerCopyShopCode.setOnClickListener(v -> copyShopCode(shop.getCode()));
            binding.etSellerPhone.setText(shop.getPhone());
            binding.etSellerEmail.setText(shop.getEmail());
            binding.etSellerAddress.setText(shop.getAddress());
            binding.etSellerHours.setText(shop.getHours());
            ProfilePictures.show(binding.ivSellerLogo, shop.getLogoUrl());
            binding.tvChangeLogo.setOnClickListener(v -> pickLogo.launch("image/*"));
            String[] parts = shop.getHours().split("-");
            if (parts.length == 2) {
                selectedOpenTime = parts[0].trim();
                selectedCloseTime = parts[1].trim();
            }
        }

        updateThemeValueText();
        binding.btnSellerTheme.setOnClickListener(v ->
                ThemeManager.showThemeSelectionDialog(requireContext(), this::updateThemeValueText));

        // Opening hours time picker dialog
        binding.etSellerHours.setOnClickListener(v -> showOpeningTimePicker());

        binding.btnSellerChangePassword.setOnClickListener(v ->
                ChangePasswordDialog.show(this));

        binding.btnSellerSaveProfile.setOnClickListener(v -> {
            String name = binding.etSellerShopName.getText().toString().trim();
            String phone = binding.etSellerPhone.getText().toString().trim();
            String email = binding.etSellerEmail.getText().toString().trim();
            String address = binding.etSellerAddress.getText().toString().trim();
            String hours = binding.etSellerHours.getText().toString().trim();

            if (name.isEmpty()) {
                binding.etSellerShopName.setError("Không được để trống");
                return;
            }

            if (!email.isEmpty() && !Patterns.EMAIL_ADDRESS.matcher(email).matches()) {
                binding.etSellerEmail.setError("Email không hợp lệ");
                return;
            }

            // The email here is the shop's contact one; the login email does not change.
            Buttons.busy(binding.btnSellerSaveProfile, true);
            Background.run(() -> {
                shopRepo.updateShopInfo(shopId, name, address, hours, phone, email);
                return auth.updateProfile(name, phone);
            }, (saved, error) -> {
                if (binding == null) return;
                Buttons.busy(binding.btnSellerSaveProfile, false);
                if (error == null) binding.tvSellerHeaderShopName.setText(name);
                Toast.makeText(requireContext(), error == null ? "Đã lưu hồ sơ quán"
                        : Background.messageOf(error), Toast.LENGTH_SHORT).show();
            });
        });

        binding.btnSellerLogout.setOnClickListener(v -> {
            auth.logout();
            Intent intent = new Intent(requireContext(), MainActivity.class);
            intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
            startActivity(intent);
        });
    }

    private void copyShopCode(String code) {
        ClipboardManager clipboard = requireContext().getSystemService(ClipboardManager.class);
        clipboard.setPrimaryClip(ClipData.newPlainText(getString(R.string.seller_shop_code_copy), code));
        // Android 13 and later already confirm a copy on screen.
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            Toast.makeText(requireContext(), R.string.seller_shop_code_copied, Toast.LENGTH_SHORT).show();
        }
    }

    private void updateThemeValueText() {
        if (binding == null) return;
        int mode = ThemeManager.getThemeMode(requireContext());
        binding.tvSellerThemeValue.setText(ThemeManager.getThemeModeName(mode));
    }

    private void showOpeningTimePicker() {
        Calendar cal = Calendar.getInstance();
        int hour = cal.get(Calendar.HOUR_OF_DAY);
        int minute = cal.get(Calendar.MINUTE);

        TimePickerDialog openPicker = new TimePickerDialog(requireContext(), (view, hourOfDay, minuteOfHour) -> {
            selectedOpenTime = String.format(Locale.getDefault(), "%02d:%02d", hourOfDay, minuteOfHour);
            showClosingTimePicker();
        }, hour, minute, true);
        openPicker.setTitle("Chọn giờ mở cửa");
        openPicker.show();
    }

    private void showClosingTimePicker() {
        TimePickerDialog closePicker = new TimePickerDialog(requireContext(), (view, hourOfDay, minuteOfHour) -> {
            selectedCloseTime = String.format(Locale.getDefault(), "%02d:%02d", hourOfDay, minuteOfHour);
            String formattedHours = selectedOpenTime + " - " + selectedCloseTime;
            binding.etSellerHours.setText(formattedHours);
        }, 22, 0, true);
        closePicker.setTitle("Chọn giờ đóng cửa");
        closePicker.show();
    }

    @Override
    public void onDestroyView() {
        binding = null;
        super.onDestroyView();
    }
}
