package org.schabi.newpipe.info_list.holder;

import android.graphics.drawable.GradientDrawable;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;

import org.schabi.newpipe.R;
import org.schabi.newpipe.extractor.InfoItem;
import org.schabi.newpipe.extractor.stream.StreamInfoItem;
import org.schabi.newpipe.info_list.InfoItemBuilder;
import org.schabi.newpipe.local.history.HistoryRecordManager;
import org.schabi.newpipe.util.StreamTypeUtil;

public class StreamFluxCardInfoItemHolder extends StreamInfoItemHolder {
    private static final int COLOR_DURATION_TEXT = 0xFFF5F7FF;
    private static final int COLOR_LIVE_TEXT = 0xFF27C9C1;
    private static final int COLOR_LIVE_BG = 0xCC080A12;
    private static final float LIVE_CORNER_DP = 10f;
    private static final float LIVE_STROKE_DP = 1f;

    public StreamFluxCardInfoItemHolder(final InfoItemBuilder infoItemBuilder,
                                        final ViewGroup parent) {
        this(infoItemBuilder, R.layout.list_stream_flux_card_item, parent);
    }

    protected StreamFluxCardInfoItemHolder(final InfoItemBuilder infoItemBuilder,
                                           final int layoutId,
                                           final ViewGroup parent) {
        super(infoItemBuilder, layoutId, parent);
    }

    @Override
    public void updateFromItem(final InfoItem infoItem,
                               final HistoryRecordManager historyRecordManager) {
        super.updateFromItem(infoItem, historyRecordManager);

        if (!(infoItem instanceof StreamInfoItem)) {
            return;
        }
        final StreamInfoItem item = (StreamInfoItem) infoItem;

        if (itemDurationView.getVisibility() == View.VISIBLE) {
            if (StreamTypeUtil.isLiveStream(item.getStreamType())) {
                itemDurationView.setBackground(createLiveBadgeDrawable());
                itemDurationView.setTextColor(COLOR_LIVE_TEXT);
            } else {
                itemDurationView.setBackgroundResource(R.drawable.flux_glass_duration_bg);
                itemDurationView.setTextColor(COLOR_DURATION_TEXT);
            }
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
