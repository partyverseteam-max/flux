package org.schabi.newpipe.flux.discovery;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.grack.nanojson.JsonArray;
import com.grack.nanojson.JsonObject;
import com.grack.nanojson.JsonParser;
import com.grack.nanojson.JsonStringWriter;
import com.grack.nanojson.JsonWriter;

import org.schabi.newpipe.extractor.Image;
import org.schabi.newpipe.extractor.stream.StreamInfoItem;
import org.schabi.newpipe.extractor.stream.StreamType;
import org.schabi.newpipe.util.image.ImageStrategy;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public final class FluxDiscoveryCacheStore {
    public static final long MIN_TTL_MILLIS = 4L * 60L * 60L * 1000L;
    public static final long DEFAULT_TTL_MILLIS = 5L * 60L * 60L * 1000L;
    public static final long MAX_TTL_MILLIS = 6L * 60L * 60L * 1000L;

    private static final String KEY_SERVICE_ID = "serviceId";
    private static final String KEY_SAVED_AT = "savedAtMillis";
    private static final String KEY_ITEMS = "items";
    private static final String KEY_URL = "url";
    private static final String KEY_NAME = "name";
    private static final String KEY_STREAM_TYPE = "streamType";
    private static final String KEY_DURATION = "duration";
    private static final String KEY_UPLOADER_NAME = "uploaderName";
    private static final String KEY_UPLOADER_URL = "uploaderUrl";
    private static final String KEY_THUMBNAIL_URL = "thumbnailUrl";
    private static final String KEY_VIEW_COUNT = "viewCount";
    private static final String KEY_TEXTUAL_UPLOAD_DATE = "textualUploadDate";
    private static final String KEY_SOURCE = "source";
    private static final String KEY_DISCOVERED_AT = "discoveredAtMillis";

    public interface ThumbnailCodec {
        @Nullable
        String encode(@Nullable List<Image> thumbnails);

        @NonNull
        List<Image> decode(@Nullable String serialized);
    }

    public static final ThumbnailCodec ANDROID_THUMBNAIL_CODEC = new ThumbnailCodec() {
        @Nullable
        @Override
        public String encode(@Nullable final List<Image> thumbnails) {
            if (thumbnails == null || thumbnails.isEmpty()) {
                return null;
            }
            return ImageStrategy.imageListToDbUrl(thumbnails);
        }

        @NonNull
        @Override
        public List<Image> decode(@Nullable final String serialized) {
            if (serialized == null || serialized.isEmpty()) {
                return Collections.emptyList();
            }
            return ImageStrategy.dbUrlToImageList(serialized);
        }
    };

    public static final class CacheSnapshot {
        private final int serviceId;
        private final long savedAtMillis;
        @NonNull
        private final List<FluxDiscoveryCandidate> candidates;

        public CacheSnapshot(final int serviceId,
                             final long savedAtMillis,
                             @NonNull final List<FluxDiscoveryCandidate> candidates) {
            this.serviceId = serviceId;
            this.savedAtMillis = savedAtMillis;
            this.candidates = Collections.unmodifiableList(new ArrayList<>(candidates));
        }

        public int getServiceId() {
            return serviceId;
        }

        public long getSavedAtMillis() {
            return savedAtMillis;
        }

        @NonNull
        public List<FluxDiscoveryCandidate> getCandidates() {
            return candidates;
        }
    }

    @NonNull
    private final File cacheFile;
    private final long ttlMillis;
    @NonNull
    private final ThumbnailCodec thumbnailCodec;

    public FluxDiscoveryCacheStore(@NonNull final File cacheFile) {
        this(cacheFile, DEFAULT_TTL_MILLIS, ANDROID_THUMBNAIL_CODEC);
    }

    public FluxDiscoveryCacheStore(@NonNull final File cacheFile,
                                   final long ttlMillis,
                                   @NonNull final ThumbnailCodec thumbnailCodec) {
        this.cacheFile = cacheFile;
        this.ttlMillis = clampTtl(ttlMillis);
        this.thumbnailCodec = thumbnailCodec;
    }

    public static long clampTtl(final long requestedTtlMillis) {
        if (requestedTtlMillis < MIN_TTL_MILLIS) {
            return MIN_TTL_MILLIS;
        }
        if (requestedTtlMillis > MAX_TTL_MILLIS) {
            return MAX_TTL_MILLIS;
        }
        return requestedTtlMillis;
    }

    public long getTtlMillis() {
        return ttlMillis;
    }

    @Nullable
    public synchronized CacheSnapshot readValid(final int serviceId, final long nowMillis) {
        final CacheSnapshot snapshot = readRaw();
        if (snapshot == null || snapshot.getServiceId() != serviceId) {
            return null;
        }
        final long ageMillis = nowMillis - snapshot.getSavedAtMillis();
        if (ageMillis < 0L || ageMillis > ttlMillis) {
            return null;
        }
        return snapshot;
    }

    public synchronized void write(final int serviceId,
                                   final long savedAtMillis,
                                   @NonNull final List<FluxDiscoveryCandidate> candidates) {
        final File parent = cacheFile.getParentFile();
        if (parent != null && !parent.exists()) {
            parent.mkdirs();
        }
        final String json = serialize(serviceId, savedAtMillis, candidates);
        try {
            Files.writeString(cacheFile.toPath(), json, StandardCharsets.UTF_8);
        } catch (final IOException ignored) {
            // Cache persistence is best-effort and must not fail discovery.
        }
    }

    public synchronized void clear() {
        if (cacheFile.exists()) {
            cacheFile.delete();
        }
    }

    @Nullable
    private CacheSnapshot readRaw() {
        if (!cacheFile.exists()) {
            return null;
        }
        try {
            final String content = Files.readString(cacheFile.toPath(), StandardCharsets.UTF_8);
            if (content.isEmpty()) {
                return null;
            }
            final JsonObject root = JsonParser.object().from(content);
            final int serviceId = root.getInt(KEY_SERVICE_ID, -1);
            final long savedAtMillis = root.getLong(KEY_SAVED_AT, 0L);
            final JsonArray array = root.getArray(KEY_ITEMS);
            if (serviceId < 0 || savedAtMillis <= 0L || array == null) {
                return null;
            }
            final List<FluxDiscoveryCandidate> candidates = new ArrayList<>(array.size());
            for (int i = 0; i < array.size(); i++) {
                final JsonObject obj = array.getObject(i);
                final FluxDiscoveryCandidate candidate = deserializeCandidate(obj, serviceId);
                if (candidate != null) {
                    candidates.add(candidate);
                }
            }
            return new CacheSnapshot(serviceId, savedAtMillis, candidates);
        } catch (final Exception ignored) {
            clear();
            return null;
        }
    }

    @NonNull
    private String serialize(final int serviceId,
                             final long savedAtMillis,
                             @NonNull final List<FluxDiscoveryCandidate> candidates) {
        final JsonStringWriter writer = JsonWriter.string();
        writer.object()
                .value(KEY_SERVICE_ID, serviceId)
                .value(KEY_SAVED_AT, savedAtMillis)
                .array(KEY_ITEMS);

        for (final FluxDiscoveryCandidate candidate : candidates) {
            final StreamInfoItem item = candidate.getItem();
            if (item.getUrl() == null || item.getUrl().trim().isEmpty()) {
                continue;
            }
            writer.object()
                    .value(KEY_SERVICE_ID, item.getServiceId())
                    .value(KEY_URL, item.getUrl())
                    .value(KEY_NAME, item.getName() != null ? item.getName() : "")
                    .value(KEY_STREAM_TYPE, item.getStreamType() != null
                            ? item.getStreamType().name() : StreamType.VIDEO_STREAM.name())
                    .value(KEY_DURATION, item.getDuration())
                    .value(KEY_UPLOADER_NAME, item.getUploaderName())
                    .value(KEY_UPLOADER_URL, item.getUploaderUrl())
                    .value(KEY_THUMBNAIL_URL, thumbnailCodec.encode(item.getThumbnails()))
                    .value(KEY_VIEW_COUNT, item.getViewCount())
                    .value(KEY_TEXTUAL_UPLOAD_DATE, item.getTextualUploadDate())
                    .value(KEY_SOURCE, candidate.getSource().name())
                    .value(KEY_DISCOVERED_AT, candidate.getDiscoveredAtMillis())
                    .end();
        }

        return writer.end().end().done();
    }

    @Nullable
    private FluxDiscoveryCandidate deserializeCandidate(@Nullable final JsonObject obj,
                                                        final int fallbackServiceId) {
        if (obj == null) {
            return null;
        }
        final String url = obj.getString(KEY_URL);
        if (url == null || url.trim().isEmpty()) {
            return null;
        }
        final int itemServiceId = obj.getInt(KEY_SERVICE_ID, fallbackServiceId);
        final String name = obj.getString(KEY_NAME, "");
        final StreamType streamType = parseStreamType(obj.getString(KEY_STREAM_TYPE));
        final StreamInfoItem item = new StreamInfoItem(itemServiceId, url, name, streamType);
        item.setDuration(obj.getLong(KEY_DURATION, -1L));
        item.setUploaderName(obj.getString(KEY_UPLOADER_NAME));
        item.setUploaderUrl(obj.getString(KEY_UPLOADER_URL));
        item.setThumbnails(thumbnailCodec.decode(obj.getString(KEY_THUMBNAIL_URL)));
        item.setViewCount(obj.getLong(KEY_VIEW_COUNT, -1L));
        item.setTextualUploadDate(obj.getString(KEY_TEXTUAL_UPLOAD_DATE));

        final FluxDiscoveryCandidate.Source source = parseSource(obj.getString(KEY_SOURCE));
        final long discoveredAtMillis = obj.getLong(KEY_DISCOVERED_AT, 0L);
        return new FluxDiscoveryCandidate(item, source, discoveredAtMillis);
    }

    @NonNull
    private static StreamType parseStreamType(@Nullable final String raw) {
        if (raw == null || raw.isEmpty()) {
            return StreamType.VIDEO_STREAM;
        }
        try {
            return StreamType.valueOf(raw);
        } catch (final IllegalArgumentException ignored) {
            return StreamType.VIDEO_STREAM;
        }
    }

    @NonNull
    private static FluxDiscoveryCandidate.Source parseSource(@Nullable final String raw) {
        if (raw == null || raw.isEmpty()) {
            return FluxDiscoveryCandidate.Source.SEARCH_DISCOVERY;
        }
        try {
            return FluxDiscoveryCandidate.Source.valueOf(raw);
        } catch (final IllegalArgumentException ignored) {
            return FluxDiscoveryCandidate.Source.SEARCH_DISCOVERY;
        }
    }
}
