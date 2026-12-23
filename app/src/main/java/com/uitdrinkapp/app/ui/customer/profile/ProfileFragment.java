package com.uitdrinkapp.app.ui.customer.profile;

import com.uitdrinkapp.app.ui.common.Buttons;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.navigation.NavOptions;
import androidx.navigation.fragment.NavHostFragment;

import com.uitdrinkapp.app.MainActivity;
import com.uitdrinkapp.app.R;
import com.uitdrinkapp.app.data.model.User;
import com.uitdrinkapp.app.data.repository.AuthRepository;
import com.uitdrinkapp.app.data.repository.RepositoryProvider;
import com.uitdrinkapp.app.databinding.FragmentProfileBinding;
import com.uitdrinkapp.app.ui.common.ChangePasswordDialog;
import com.uitdrinkapp.app.ui.common.ProfilePictures;
import androidx.activity.result.ActivityResultLauncher;

import com.uitdrinkapp.app.utils.Background;
import com.uitdrinkapp.app.utils.ThemeManager;

public class ProfileFragment extends Fragment {
    private FragmentProfileBinding binding;
    private final ActivityResultLauncher<String> pickAvatar = ProfilePictures.picker(this,
            () -> binding == null ? null : binding.tvChangeAvatar,
            () -> binding == null ? null : binding.ivProfileAvatar,
            (app, copied) -> {
                User saved = RepositoryProvider.get(app).auth().updateAvatar(copied);
                return saved == null || saved.avatarUrl.isEmpty() ? null : saved.avatarUrl;
            });

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater,
                             @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        binding = FragmentProfileBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        AuthRepository auth = RepositoryProvider.get(requireContext()).auth();
        User user = auth.getCurrentUser();
        if (user == null) {
            goToLogin();
            return;
        }

        binding.etProfileName.setText(user.fullName);
        binding.tvProfileHeaderName.setText(user.fullName);
        binding.etProfileEmail.setText(user.email);
        binding.etProfilePhone.setText(user.phone);
        ProfilePictures.show(binding.ivProfileAvatar, user.avatarUrl);
        binding.tvChangeAvatar.setOnClickListener(clicked -> pickAvatar.launch("image/*"));

        updateThemeValueText();
        binding.btnProfileTheme.setOnClickListener(clicked ->
                ThemeManager.showThemeSelectionDialog(requireContext(), this::updateThemeValueText));

        binding.btnProfileChangePassword.setOnClickListener(clicked ->
                ChangePasswordDialog.show(requireContext()));

        binding.btnProfileSave.setOnClickListener(clicked -> {
            CharSequence nameValue = binding.etProfileName.getText();
            CharSequence phoneValue = binding.etProfilePhone.getText();
            String name = nameValue == null ? "" : nameValue.toString().trim();
            String phone = phoneValue == null ? "" : phoneValue.toString().trim();

            if (name.isEmpty()) {
                binding.tilProfileName.setError(getString(R.string.vy_error_required));
                return;
            }
            binding.tilProfileName.setError(null);

            Buttons.busy(binding.btnProfileSave, true);
            Background.run(() -> auth.updateProfile(name, phone), (saved, error) -> {
                if (binding == null) return;
                Buttons.busy(binding.btnProfileSave, false);
                if (error != null) {
                    binding.tilProfileName.setError(Background.messageOf(error));
                    return;
                }
                binding.tvProfileHeaderName.setText(name);
                ((MainActivity) requireActivity()).showMessage(R.string.vy_profile_saved);
            });
        });

        binding.btnProfileLogout.setOnClickListener(clicked -> {
            auth.logout();
            goToLogin();
        });
    }

    private void updateThemeValueText() {
        if (binding == null) return;
        int mode = ThemeManager.getThemeMode(requireContext());
        binding.tvProfileThemeValue.setText(ThemeManager.getThemeModeName(mode));
    }

    private void goToLogin() {
        NavHostFragment.findNavController(this).navigate(R.id.loginFragment, null,
                new NavOptions.Builder().setPopUpTo(R.id.homeFragment, true).build());
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
    }
}
