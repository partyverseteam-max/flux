package org.schabi.newpipe.info_list.holder;

import android.os.Parcelable;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import org.schabi.newpipe.R;
import org.schabi.newpipe.info_list.FluxContinueWatchingItem;
import org.schabi.newpipe.info_list.InfoItemBuilder;

import java.util.List;

public class FluxHorizontalSectionHolder extends RecyclerView.ViewHolder {
    private static final float NORMAL_TOP_DP = 8f;
    private static final float NORMAL_BOTTOM_DP = 10f;
    private static final float COMPACT_TOP_DP = 4f;
    private static final float COMPACT_BOTTOM_DP = 6f;

    private final View sectionContainer;
    private final TextView sectionTitleView;
    private final TextView sectionSubtitleView;
    private final LinearLayoutManager horizontalLayoutManager;
    private final FluxContinueWatchingAdapter carouselAdapter;

    public FluxHorizontalSectionHolder(@NonNull final InfoItemBuilder infoItemBuilder,
                                       @NonNull final ViewGroup parent,
                                       @Nullable final RecyclerView.RecycledViewPool viewPool) {
        super(LayoutInflater.from(parent.getContext())
                .inflate(R.layout.list_flux_horizontal_section, parent, false));

        sectionContainer = itemView.findViewById(R.id.fluxSectionContainer);
        sectionTitleView = itemView.findViewById(R.id.fluxSectionTitleView);
        sectionSubtitleView = itemView.findViewById(R.id.fluxSectionSubtitleView);

        final RecyclerView recyclerView = itemView.findViewById(R.id.fluxSectionRecyclerView);
        horizontalLayoutManager = new LinearLayoutManager(
                parent.getContext(), RecyclerView.HORIZONTAL, false);
        recyclerView.setLayoutManager(horizontalLayoutManager);
        recyclerView.setHasFixedSize(true);
        if (viewPool != null) {
            recyclerView.setRecycledViewPool(viewPool);
        }

        carouselAdapter = new FluxContinueWatchingAdapter(infoItemBuilder);
        recyclerView.setAdapter(carouselAdapter);
    }

    public void bind(@NonNull final String title,
                     @NonNull final List<FluxContinueWatchingItem> items,
                     final boolean compactMode,
                     @Nullable final Parcelable savedScrollState) {
        sectionTitleView.setText(title);
        sectionSubtitleView.setVisibility(View.GONE);
        applySpacing(compactMode);
        carouselAdapter.setItems(items);

        if (savedScrollState != null) {
            horizontalLayoutManager.onRestoreInstanceState(savedScrollState);
        }
    }

    @Nullable
    public Parcelable saveScrollState() {
        return horizontalLayoutManager.onSaveInstanceState();
    }

    private void applySpacing(final boolean compactMode) {
        final DisplayMetrics metrics = itemView.getResources().getDisplayMetrics();
        final int topPx = Math.round(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP,
                compactMode ? COMPACT_TOP_DP : NORMAL_TOP_DP,
                metrics));
        final int bottomPx = Math.round(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP,
                compactMode ? COMPACT_BOTTOM_DP : NORMAL_BOTTOM_DP,
                metrics));
        sectionContainer.setPadding(
                sectionContainer.getPaddingLeft(),
                topPx,
                sectionContainer.getPaddingRight(),
                bottomPx);
    }
}
