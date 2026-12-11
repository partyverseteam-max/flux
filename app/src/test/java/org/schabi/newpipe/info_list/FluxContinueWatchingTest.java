package org.schabi.newpipe.info_list;

import org.junit.Test;
import org.schabi.newpipe.database.stream.model.StreamStateEntity;
import org.schabi.newpipe.extractor.stream.StreamInfoItem;
import org.schabi.newpipe.extractor.stream.StreamType;

import java.util.Collections;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class FluxContinueWatchingTest {

    @Test
    public void adapterIndexMappingWithoutHeaderOrSection() {
        assertEquals(5, InfoListAdapter.computeItemCount(5, false, false, false));
        assertEquals(6, InfoListAdapter.computeItemCount(5, false, false, true));
        assertEquals(5, InfoListAdapter.computeFooterPosition(5, false, false));
        assertEquals(0, InfoListAdapter.computeDataIndex(0, false, false));
        assertEquals(1, InfoListAdapter.computeDataIndex(1, false, false));
        assertEquals(4, InfoListAdapter.computeDataIndex(4, false, false));
    }

    @Test
    public void adapterIndexMappingWithContinueWatchingNoHeader() {
        assertEquals(6, InfoListAdapter.computeItemCount(5, false, true, false));
        assertEquals(7, InfoListAdapter.computeItemCount(5, false, true, true));
        assertEquals(1, InfoListAdapter.computeContinueWatchingPosition(false));
        assertEquals(6, InfoListAdapter.computeFooterPosition(5, false, true));
        assertEquals(0, InfoListAdapter.computeDataIndex(0, false, true));
        assertEquals(1, InfoListAdapter.computeDataIndex(2, false, true));
        assertEquals(4, InfoListAdapter.computeDataIndex(5, false, true));
    }

    @Test
    public void adapterIndexMappingWithHeaderAndContinueWatching() {
        assertEquals(7, InfoListAdapter.computeItemCount(5, true, true, false));
        assertEquals(8, InfoListAdapter.computeItemCount(5, true, true, true));
        assertEquals(2, InfoListAdapter.computeContinueWatchingPosition(true));
        assertEquals(7, InfoListAdapter.computeFooterPosition(5, true, true));
        assertEquals(0, InfoListAdapter.computeDataIndex(1, true, true));
        assertEquals(1, InfoListAdapter.computeDataIndex(3, true, true));
        assertEquals(4, InfoListAdapter.computeDataIndex(6, true, true));
    }

    @Test
    public void continueWatchingItemClampsProgressAndRemainingSeconds() {
        final StreamInfoItem stream = new StreamInfoItem(
                0, "https://example.com/watch?v=1", "Test Video", StreamType.VIDEO_STREAM);
        stream.setDuration(600L);

        final FluxContinueWatchingItem item = new FluxContinueWatchingItem(stream, 125_000L);
        assertEquals(125L, item.getProgressSeconds());
        assertEquals(475L, item.getRemainingSeconds());

        final FluxContinueWatchingItem overflow = new FluxContinueWatchingItem(stream, 900_000L);
        assertEquals(600L, overflow.getProgressSeconds());
        assertEquals(0L, overflow.getRemainingSeconds());
    }

    @Test
    public void filterAndSortHandlesNullAndEmptySafely() {
        assertTrue(FluxContinueWatchingLoader.filterAndSort(null).isEmpty());
        assertTrue(FluxContinueWatchingLoader.filterAndSort(Collections.emptyList()).isEmpty());
    }

    @Test
    public void streamStateEntityResumeContractMatchesThresholds() {
        final long duration = 180L; // 3 minutes
        final StreamStateEntity tooEarly = new StreamStateEntity(1L, 3_000L);
        final StreamStateEntity resumable = new StreamStateEntity(1L, 45_000L);
        final StreamStateEntity finished = new StreamStateEntity(1L, 140_000L);

        assertFalse(tooEarly.isValid(duration));
        assertTrue(resumable.isValid(duration) && !resumable.isFinished(duration));
        assertTrue(finished.isFinished(duration));
    }
}
