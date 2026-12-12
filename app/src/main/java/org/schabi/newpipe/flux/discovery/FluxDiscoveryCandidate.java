package org.schabi.newpipe.flux.discovery;

import androidx.annotation.NonNull;

import org.schabi.newpipe.extractor.stream.StreamInfoItem;

public final class FluxDiscoveryCandidate {
    public enum Source {
        SUBSCRIPTION_FEED,
        SEARCH_DISCOVERY
    }

    @NonNull
    private final StreamInfoItem item;
    @NonNull
    private final Source source;
    private final long discoveredAtMillis;

    public FluxDiscoveryCandidate(@NonNull final StreamInfoItem item,
                                  @NonNull final Source source,
                                  final long discoveredAtMillis) {
        this.item = item;
        this.source = source;
        this.discoveredAtMillis = discoveredAtMillis;
    }

    @NonNull
    public StreamInfoItem getItem() {
        return item;
    }

    @NonNull
    public Source getSource() {
        return source;
    }

    public long getDiscoveredAtMillis() {
        return discoveredAtMillis;
    }
}
