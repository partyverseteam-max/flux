package org.schabi.newpipe.info_list.holder;

import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import org.schabi.newpipe.R;
import org.schabi.newpipe.extractor.stream.StreamInfoItem;
import org.schabi.newpipe.info_list.FluxContinueWatchingItem;
import org.schabi.newpipe.info_list.InfoItemBuilder;
import org.schabi.newpipe.util.Localization;
import org.schabi.newpipe.util.image.CoilHelper;

import java.util.ArrayList;
import java.util.List;

public class FluxContinueWatchingAdapter
        extends RecyclerView.Adapter<FluxContinueWatchingAdapter.CardViewHolder> {

    private final InfoItemBuilder infoItemBuilder;
    private final List<FluxContinueWatchingItem> items = new ArrayList<>();

    public FluxContinueWatchingAdapter(@NonNull final InfoItemBuilder infoItemBuilder) {
        this.infoItemBuilder = infoItemBuilder;
    }

    public void setItems(@NonNull final List<FluxContinueWatchingItem> newItems) {
        if (hasSameContent(newItems)) {
            return;
        }
        items.clear();
        items.addAll(newItems);
        notifyDataSetChanged();
    }

    private boolean hasSameContent(@NonNull final List<FluxContinueWatchingItem> newItems) {
        if (items.size() != newItems.size()) {
            return false;
        }
        for (int i = 0; i < items.size(); i++) {
            final FluxContinueWatchingItem oldEntry = items.get(i);
            final FluxContinueWatchingItem newEntry = newItems.get(i);
            final StreamInfoItem oldItem = oldEntry.getStreamInfoItem();
            final StreamInfoItem newItem = newEntry.getStreamInfoItem();

            if (oldItem.getServiceId() != newItem.getServiceId()
                    || !TextUtils.equals(oldItem.getUrl(), newItem.getUrl())
                    || !TextUtils.equals(oldItem.getName(), newItem.getName())
                    || oldItem.getDuration() != newItem.getDuration()
                    || oldEntry.getProgressMillis() != newEntry.getProgressMillis()) {
                return false;
            }
        }
        return true;
    }

    @NonNull
    @Override
    public CardViewHolder onCreateViewHolder(@NonNull final ViewGroup parent, final int viewType) {
        final View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_flux_continue_watching_card, parent, false);
        return new CardViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull final CardViewHolder holder, final int position) {
        holder.bind(items.get(position), infoItemBuilder);
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    static class CardViewHolder extends RecyclerView.ViewHolder {
        private final ImageView itemThumbnailView;
        private final TextView itemVideoTitleView;
        private final TextView itemUploaderView;
        private final TextView itemRemainingDurationView;
        private final ProgressBar itemProgressView;

        CardViewHolder(@NonNull final View itemView) {
            super(itemView);
            itemThumbnailView = itemView.findViewById(R.id.itemThumbnailView);
            itemVideoTitleView = itemView.findViewById(R.id.itemVideoTitleView);
            itemUploaderView = itemView.findViewById(R.id.itemUploaderView);
            itemRemainingDurationView = itemView.findViewById(R.id.itemRemainingDurationView);
            itemProgressView = itemView.findViewById(R.id.itemProgressView);
        }

        void bind(@NonNull final FluxContinueWatchingItem entry,
                  @NonNull final InfoItemBuilder infoItemBuilder) {
            final StreamInfoItem item = entry.getStreamInfoItem();

            itemVideoTitleView.setText(item.getName());
            itemUploaderView.setText(item.getUploaderName());

            final long duration = item.getDuration();
            final long progressSeconds = entry.getProgressSeconds();
            final long remainingSeconds = entry.getRemainingSeconds();

            if (duration > 0L) {
                itemProgressView.setVisibility(View.VISIBLE);
                itemProgressView.setMax((int) Math.min(duration, Integer.MAX_VALUE));
                itemProgressView.setProgress((int) Math.min(progressSeconds, Integer.MAX_VALUE));
            } else {
                itemProgressView.setVisibility(View.GONE);
            }

            if (remainingSeconds > 0L) {
                itemRemainingDurationView.setText(
                        "-" + Localization.getDurationString(remainingSeconds));
                itemRemainingDurationView.setVisibility(View.VISIBLE);
            } else {
                itemRemainingDurationView.setVisibility(View.GONE);
            }

            CoilHelper.INSTANCE.loadThumbnail(itemThumbnailView, item.getThumbnails());

            itemView.setOnClickListener(view -> {
                if (infoItemBuilder.getOnStreamSelectedListener() != null) {
                    infoItemBuilder.getOnStreamSelectedListener().selected(item);
                }
            });

            switch (item.getStreamType()) {
                case AUDIO_STREAM:
                case VIDEO_STREAM:
                case LIVE_STREAM:
                case AUDIO_LIVE_STREAM:
                case POST_LIVE_STREAM:
                case POST_LIVE_AUDIO_STREAM:
                    itemView.setLongClickable(true);
                    itemView.setOnLongClickListener(view -> {
                        if (infoItemBuilder.getOnStreamSelectedListener() != null) {
                            infoItemBuilder.getOnStreamSelectedListener().held(item);
                        }
                        return true;
                    });
                    break;
                case NONE:
                default:
                    itemView.setLongClickable(false);
                    itemView.setOnLongClickListener(null);
                    break;
            }
        }
    }
}
