package com.uitdrinkapp.app.ui.seller.banner;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.RecyclerView;
import com.bumptech.glide.Glide;
import com.uitdrinkapp.app.R;
import com.uitdrinkapp.app.data.model.Banner;
import com.uitdrinkapp.app.databinding.ItemSellerBannerBinding;
import com.uitdrinkapp.app.ui.common.LocalImages;
import java.util.ArrayList;
import java.util.List;

/** RecyclerView adapter rendering seller banners with edit, delete, and active toggle actions. */
final class SellerBannerAdapter extends RecyclerView.Adapter<SellerBannerAdapter.Holder> {
    interface Listener {
        void onEdit(Banner banner);
        void onDelete(Banner banner);
        void onToggleActive(Banner banner);
    }

    private final List<Banner> items = new ArrayList<>();
    private final Listener listener;

    SellerBannerAdapter(Listener listener) {
        this.listener = listener;
    }

    void submitList(List<Banner> banners) {
        items.clear();
        if (banners != null) {
            items.addAll(banners);
        }
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        return new Holder(ItemSellerBannerBinding.inflate(
                LayoutInflater.from(parent.getContext()), parent, false));
    }

    @Override
    public void onBindViewHolder(@NonNull Holder holder, int position) {
        Banner banner = items.get(position);
        Context context = holder.binding.getRoot().getContext();
        holder.binding.tvSellerBannerTitle.setText(banner.getTitle());

        String subtitle = banner.getSubtitle();
        holder.binding.tvSellerBannerSubtitle.setVisibility(subtitle.isEmpty() ? View.GONE : View.VISIBLE);
        holder.binding.tvSellerBannerSubtitle.setText(subtitle);

        boolean active = banner.isActive();
        holder.binding.tvSellerBannerStatus.setText(
                active ? R.string.khang_banner_status_active : R.string.khang_banner_status_inactive);
        holder.binding.tvSellerBannerStatus.setTextColor(ContextCompat.getColor(context,
                active ? R.color.home_green : R.color.seller_text_secondary));

        holder.binding.btnSellerBannerToggle.setText(
                active ? R.string.khang_banner_toggle_on : R.string.khang_banner_toggle_off);
        holder.binding.btnSellerBannerToggle.setBackgroundResource(
                active ? R.drawable.bg_khang_toggle_active : R.drawable.bg_khang_toggle_inactive);
        holder.binding.btnSellerBannerToggle.setTextColor(ContextCompat.getColor(context,
                active ? R.color.white : R.color.seller_text_secondary));

        LocalImages.load(Glide.with(holder.binding.ivSellerBannerThumb), banner.getImageKey())
                .centerCrop()
                .into(holder.binding.ivSellerBannerThumb);

        holder.binding.btnSellerBannerToggle.setOnClickListener(v -> listener.onToggleActive(banner));
        holder.binding.btnSellerBannerEdit.setOnClickListener(v -> listener.onEdit(banner));
        holder.binding.btnSellerBannerDelete.setOnClickListener(v -> listener.onDelete(banner));
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    static final class Holder extends RecyclerView.ViewHolder {
        final ItemSellerBannerBinding binding;

        Holder(ItemSellerBannerBinding binding) {
            super(binding.getRoot());
            this.binding = binding;
        }
    }
}
