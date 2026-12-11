package org.schabi.newpipe.info_list.holder;

import android.graphics.drawable.GradientDrawable;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import org.schabi.newpipe.R;
import org.schabi.newpipe.extractor.InfoItem;
import org.schabi.newpipe.extractor.stream.StreamInfoItem;
import org.schabi.newpipe.info_list.InfoItemBuilder;
import org.schabi.newpipe.local.history.HistoryRecordManager;
import org.schabi.newpipe.util.StreamTypeUtil;

public class StreamHeroInfoItemHolder extends StreamInfoItemHolder {
    private static final String HERO_BADGE_TEXT = "FEATURED";
    private static final int COLOR_FEATURED_TEXT = 0xFFF5F7FF;
    private static final int COLOR_LIVE_TEXT = 0xFF27C9C1;
    private static final int COLOR_LIVE_BG = 0xCC080A12;
    private static final float LIVE_CORNER_DP = 10f;
    private static final float LIVE_STROKE_DP = 1f;

    private final TextView fluxHeroBadge;
    private final TextView fluxHeroWatchNow;

    public StreamHeroInfoItemHolder(final InfoItemBuilder infoItemBuilder,
                                    final ViewGroup parent) {
        super(infoItemBuilder, R.layout.list_stream_hero_item, parent);
        fluxHeroBadge = itemView.findViewById(R.id.fluxHeroBadge);
        fluxHeroWatchNow = itemView.findViewById(R.id.fluxHeroWatchNow);

        if (fluxHeroWatchNow != null) {
            fluxHeroWatchNow.setOnClickListener(v -> itemView.performClick());
            fluxHeroWatchNow.setOnLongClickListener(v -> itemView.performLongClick());
        }
    }

    @Override
    public void updateFromItem(final InfoItem infoItem,
                               final HistoryRecordManager historyRecordManager) {
        super.updateFromItem(infoItem, historyRecordManager);

        if (!(infoItem instanceof StreamInfoItem)) {
            return;
        }
        final StreamInfoItem item = (StreamInfoItem) infoItem;
        final boolean isLive = StreamTypeUtil.isLiveStream(item.getStreamType());

        if (fluxHeroBadge != null) {
            if (isLive) {
                fluxHeroBadge.setText(R.string.duration_live);
                fluxHeroBadge.setBackground(createLiveBadgeDrawable());
                fluxHeroBadge.setTextColor(COLOR_LIVE_TEXT);
            } else {
                fluxHeroBadge.setText(HERO_BADGE_TEXT);
                fluxHeroBadge.setBackgroundResource(R.drawable.flux_hero_badge_bg);
                fluxHeroBadge.setTextColor(COLOR_FEATURED_TEXT);
            }
        }

        if (isLive) {
            itemDurationView.setVisibility(View.GONE);
        } else if (itemDurationView.getVisibility() == View.VISIBLE) {
            itemDurationView.setBackgroundResource(R.drawable.flux_glass_duration_bg);
            itemDurationView.setTextColor(COLOR_FEATURED_TEXT);
        }
    }

    private GradientDrawable createLiveBadgeDrawable() {
        final DisplayMetrics metrics = itemView.getResources().getDisplayMetrics();
        final float radiusPx = TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, LIVE_CORNER_DP, metrics);
        final int strokePx = Math.round(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, LIVE_STROKE_DP, metrics));

        final GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.RECTANGLE);
        bg.setColor(COLOR_LIVE_BG);
        bg.setCornerRadius(radiusPx);
        bg.setStroke(strokePx, COLOR_LIVE_TEXT);
        return bg;
    }
}
