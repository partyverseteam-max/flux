package org.schabi.newpipe.info_list;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.schabi.newpipe.database.stream.StreamStatisticsEntry;
import org.schabi.newpipe.database.stream.model.StreamStateEntity;
import org.schabi.newpipe.extractor.stream.StreamInfoItem;
import org.schabi.newpipe.local.history.HistoryRecordManager;
import org.schabi.newpipe.util.StreamTypeUtil;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import io.reactivex.rxjava3.core.Flowable;

public final class FluxContinueWatchingLoader {
    public static final int MAX_ITEMS = 12;

    private FluxContinueWatchingLoader() {
    }

    @NonNull
    public static Flowable<List<FluxContinueWatchingItem>> observeContinueWatching(
            @NonNull final HistoryRecordManager historyRecordManager) {
        return historyRecordManager.getStreamStatistics()
                .map(FluxContinueWatchingLoader::filterAndSort);
    }

    @NonNull
    public static List<FluxContinueWatchingItem> filterAndSort(
            @Nullable final List<StreamStatisticsEntry> entries) {
        if (entries == null || entries.isEmpty()) {
            return Collections.emptyList();
        }

        final List<StreamStatisticsEntry> sorted = new ArrayList<>(entries);
        sorted.sort((first, second) -> compareAccessDateDesc(
                first.getLatestAccessDate(), second.getLatestAccessDate()));

        final List<FluxContinueWatchingItem> result = new ArrayList<>();
        final Set<String> seenKeys = new HashSet<>();

        for (final StreamStatisticsEntry entry : sorted) {
            if (result.size() >= MAX_ITEMS) {
                break;
            }
            if (entry == null) {
                continue;
            }

            final long progressMillis = entry.getProgressMillis();
            if (progressMillis <= 0L) {
                continue;
            }

            final StreamInfoItem item = entry.toStreamInfoItem();
            final long duration = item.getDuration();
            if (duration <= 0L || StreamTypeUtil.isLiveStream(item.getStreamType())) {
                continue;
            }

            final StreamStateEntity state =
                    new StreamStateEntity(entry.getStreamId(), progressMillis);
            if (!state.isValid(duration) || state.isFinished(duration)) {
                continue;
            }

            final String url = item.getUrl();
            if (url == null || url.isEmpty()) {
                continue;
            }

            final String dedupKey = item.getServiceId() + "|" + url;
            if (!seenKeys.add(dedupKey)) {
                continue;
            }

            result.add(new FluxContinueWatchingItem(item, progressMillis));
        }

        return result;
    }

    private static int compareAccessDateDesc(@Nullable final OffsetDateTime first,
                                             @Nullable final OffsetDateTime second) {
        if (first == null && second == null) {
            return 0;
        }
        if (first == null) {
            return 1;
        }
        if (second == null) {
            return -1;
        }
        return second.compareTo(first);
    }
}
