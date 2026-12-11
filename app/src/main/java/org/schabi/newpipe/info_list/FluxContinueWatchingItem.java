package org.schabi.newpipe.info_list;

import androidx.annotation.NonNull;

import org.schabi.newpipe.extractor.stream.StreamInfoItem;

import java.util.concurrent.TimeUnit;

public final class FluxContinueWatchingItem {
    private final StreamInfoItem streamInfoItem;
    private final long progressMillis;

    public FluxContinueWatchingItem(@NonNull final StreamInfoItem streamInfoItem,
                                    final long progressMillis) {
        this.streamInfoItem = streamInfoItem;
        this.progressMillis = Math.max(0L, progressMillis);
    }

    @NonNull
    public StreamInfoItem getStreamInfoItem() {
        return streamInfoItem;
    }

    public long getProgressMillis() {
        return progressMillis;
    }

    public long getProgressSeconds() {
        final long duration = streamInfoItem.getDuration();
        final long progressSeconds = TimeUnit.MILLISECONDS.toSeconds(progressMillis);
        if (duration <= 0) {
            return 0L;
        }
        return Math.min(progressSeconds, duration);
    }

    public long getRemainingSeconds() {
        final long duration = streamInfoItem.getDuration();
        if (duration <= 0) {
            return 0L;
        }
        return Math.max(0L, duration - getProgressSeconds());
    }
}
