package org.schabi.newpipe.info_list;

import android.content.Context;
import android.os.Parcelable;
import android.text.TextUtils;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import org.schabi.newpipe.databinding.PignateFooterBinding;
import org.schabi.newpipe.extractor.InfoItem;
import org.schabi.newpipe.extractor.channel.ChannelInfoItem;
import org.schabi.newpipe.extractor.comments.CommentsInfoItem;
import org.schabi.newpipe.extractor.playlist.PlaylistInfoItem;
import org.schabi.newpipe.extractor.stream.StreamInfoItem;
import org.schabi.newpipe.info_list.holder.ChannelCardInfoItemHolder;
import org.schabi.newpipe.info_list.holder.ChannelGridInfoItemHolder;
import org.schabi.newpipe.info_list.holder.ChannelInfoItemHolder;
import org.schabi.newpipe.info_list.holder.ChannelMiniInfoItemHolder;
import org.schabi.newpipe.info_list.holder.CommentInfoItemHolder;
import org.schabi.newpipe.info_list.holder.FluxHorizontalSectionHolder;
import org.schabi.newpipe.info_list.holder.InfoItemHolder;
import org.schabi.newpipe.info_list.holder.PlaylistCardInfoItemHolder;
import org.schabi.newpipe.info_list.holder.PlaylistGridInfoItemHolder;
import org.schabi.newpipe.info_list.holder.PlaylistInfoItemHolder;
import org.schabi.newpipe.info_list.holder.PlaylistMiniInfoItemHolder;
import org.schabi.newpipe.info_list.holder.StreamCardInfoItemHolder;
import org.schabi.newpipe.info_list.holder.StreamFluxCardInfoItemHolder;
import org.schabi.newpipe.info_list.holder.StreamFluxEditorialInfoItemHolder;
import org.schabi.newpipe.info_list.holder.StreamGridInfoItemHolder;
import org.schabi.newpipe.info_list.holder.StreamHeroInfoItemHolder;
import org.schabi.newpipe.info_list.holder.StreamInfoItemHolder;
import org.schabi.newpipe.info_list.holder.StreamMiniInfoItemHolder;
import org.schabi.newpipe.local.history.HistoryRecordManager;
import org.schabi.newpipe.util.FallbackViewHolder;
import org.schabi.newpipe.util.OnClickGesture;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.Supplier;

/*
 * Created by Christian Schabesberger on 01.08.16.
 *
 * Copyright (C) Christian Schabesberger 2016 <chris.schabesberger@mailbox.org>
 * InfoListAdapter.java is part of NewPipe.
 *
 * NewPipe is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * NewPipe is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with NewPipe.  If not, see <http://www.gnu.org/licenses/>.
 */

public class InfoListAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {
    private static final String TAG = InfoListAdapter.class.getSimpleName();
    private static final boolean DEBUG = false;
    private static final String CONTINUE_WATCHING_TITLE = "Continue Watching";

    private static final int HEADER_TYPE = 0;
    private static final int FOOTER_TYPE = 1;

    private static final int MINI_STREAM_HOLDER_TYPE = 0x100;
    private static final int STREAM_HOLDER_TYPE = 0x101;
    private static final int GRID_STREAM_HOLDER_TYPE = 0x102;
    private static final int CARD_STREAM_HOLDER_TYPE = 0x103;
    private static final int HERO_STREAM_HOLDER_TYPE = 0x104;
    private static final int FLUX_LANDSCAPE_STREAM_HOLDER_TYPE = 0x105;
    private static final int FLUX_EDITORIAL_STREAM_HOLDER_TYPE = 0x106;
    private static final int FLUX_CONTINUE_WATCHING_SECTION_TYPE = 0x107;
    private static final int FLUX_LANDSCAPE_CADENCE = 3;
    private static final int MINI_CHANNEL_HOLDER_TYPE = 0x200;
    private static final int CHANNEL_HOLDER_TYPE = 0x201;
    private static final int GRID_CHANNEL_HOLDER_TYPE = 0x202;
    private static final int CARD_CHANNEL_HOLDER_TYPE = 0x203;
    private static final int MINI_PLAYLIST_HOLDER_TYPE = 0x300;
    private static final int PLAYLIST_HOLDER_TYPE = 0x301;
    private static final int GRID_PLAYLIST_HOLDER_TYPE = 0x302;
    private static final int CARD_PLAYLIST_HOLDER_TYPE = 0x303;
    private static final int COMMENT_HOLDER_TYPE = 0x400;

    private final LayoutInflater layoutInflater;
    private final InfoItemBuilder infoItemBuilder;
    private final List<InfoItem> infoItemList;
    private final HistoryRecordManager recordManager;
    private final List<FluxContinueWatchingItem> continueWatchingItems = new ArrayList<>();
    private final RecyclerView.RecycledViewPool horizontalSectionViewPool =
            new RecyclerView.RecycledViewPool();

    private boolean useMiniVariant = false;
    private boolean featuredHeroEnabled = false;
    private boolean fluxCinematicFeedEnabled = false;
    private boolean showFooter = false;

    private ItemViewMode itemMode = ItemViewMode.LIST;

    private Supplier<View> headerSupplier = null;
    @Nullable
    private Parcelable continueWatchingScrollState = null;

    public InfoListAdapter(final Context context) {
        layoutInflater = LayoutInflater.from(context);
        recordManager = new HistoryRecordManager(context);
        infoItemBuilder = new InfoItemBuilder(context);
        infoItemList = new ArrayList<>();
    }

    public void setOnStreamSelectedListener(final OnClickGesture<StreamInfoItem> listener) {
        infoItemBuilder.setOnStreamSelectedListener(listener);
    }

    public void setOnChannelSelectedListener(final OnClickGesture<ChannelInfoItem> listener) {
        infoItemBuilder.setOnChannelSelectedListener(listener);
    }

    public void setOnPlaylistSelectedListener(final OnClickGesture<PlaylistInfoItem> listener) {
        infoItemBuilder.setOnPlaylistSelectedListener(listener);
    }

    public void setOnCommentsSelectedListener(final OnClickGesture<CommentsInfoItem> listener) {
        infoItemBuilder.setOnCommentsSelectedListener(listener);
    }

    public void setUseMiniVariant(final boolean useMiniVariant) {
        this.useMiniVariant = useMiniVariant;
    }

    public void setFeaturedHeroEnabled(final boolean enabled) {
        if (this.featuredHeroEnabled != enabled) {
            this.featuredHeroEnabled = enabled;
            notifyDataSetChanged();
        }
    }

    public void setFluxCinematicFeedEnabled(final boolean enabled) {
        if (this.fluxCinematicFeedEnabled != enabled) {
            this.fluxCinematicFeedEnabled = enabled;
            notifyDataSetChanged();
        }
    }

    public void setContinueWatchingItems(@Nullable final List<FluxContinueWatchingItem> items) {
        final List<FluxContinueWatchingItem> safeItems =
                items == null ? Collections.emptyList() : items;
        if (hasSameContinueWatchingContent(safeItems)) {
            return;
        }
        final boolean hadSection = hasContinueWatchingSection();
        continueWatchingItems.clear();
        continueWatchingItems.addAll(safeItems);
        final boolean nowHasSection = hasContinueWatchingSection();
        if (hadSection || nowHasSection) {
            notifyDataSetChanged();
        }
    }

    private boolean hasSameContinueWatchingContent(
            @NonNull final List<FluxContinueWatchingItem> newItems) {
        if (continueWatchingItems.size() != newItems.size()) {
            return false;
        }
        for (int i = 0; i < continueWatchingItems.size(); i++) {
            final FluxContinueWatchingItem oldEntry = continueWatchingItems.get(i);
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

    public void setItemViewMode(final ItemViewMode itemViewMode) {
        this.itemMode = itemViewMode;
    }

    public void addInfoItemList(@Nullable final List<? extends InfoItem> data) {
        if (data == null) {
            return;
        }
        if (DEBUG) {
            Log.d(TAG, "addInfoItemList() before > infoItemList.size() = "
                    + infoItemList.size() + ", data.size() = " + data.size());
        }

        final boolean hadContinueWatching = hasContinueWatchingSection();
        final int offsetStart = sizeConsideringHeaderAndSectionOffsets();
        infoItemList.addAll(data);
        final boolean nowHasContinueWatching = hasContinueWatchingSection();

        if (hadContinueWatching != nowHasContinueWatching) {
            notifyDataSetChanged();
            return;
        }

        if (DEBUG) {
            Log.d(TAG, "addInfoItemList() after > offsetStart = " + offsetStart + ", "
                    + "infoItemList.size() = " + infoItemList.size() + ", "
                    + "hasHeader = " + hasHeader() + ", "
                    + "showFooter = " + showFooter);
        }
        notifyItemRangeInserted(offsetStart, data.size());

        if (showFooter) {
            final int footerNow = sizeConsideringHeaderAndSectionOffsets();
            notifyItemMoved(offsetStart, footerNow);

            if (DEBUG) {
                Log.d(TAG, "addInfoItemList() footer from " + offsetStart
                        + " to " + footerNow);
            }
        }
    }

    public void clearStreamItemList() {
        if (infoItemList.isEmpty()) {
            return;
        }
        infoItemList.clear();
        notifyDataSetChanged();
    }

    public void setHeaderSupplier(@Nullable final Supplier<View> headerSupplier) {
        final boolean changed = headerSupplier != this.headerSupplier;
        this.headerSupplier = headerSupplier;
        if (changed) {
            notifyDataSetChanged();
        }
    }

    protected boolean hasHeader() {
        return this.headerSupplier != null;
    }

    private boolean hasContinueWatchingSection() {
        return fluxCinematicFeedEnabled
                && !infoItemList.isEmpty()
                && !continueWatchingItems.isEmpty();
    }

    public void showFooter(final boolean show) {
        if (DEBUG) {
            Log.d(TAG, "showFooter() called with: show = [" + show + "]");
        }
        if (show == showFooter) {
            return;
        }

        showFooter = show;
        if (show) {
            notifyItemInserted(sizeConsideringHeaderAndSectionOffsets());
        } else {
            notifyItemRemoved(sizeConsideringHeaderAndSectionOffsets());
        }
    }

    private int sizeConsideringHeaderAndSectionOffsets() {
        final int i = computeFooterPosition(
                infoItemList.size(), hasHeader(), hasContinueWatchingSection());
        if (DEBUG) {
            Log.d(TAG, "sizeConsideringHeaderAndSectionOffsets() called → " + i);
        }
        return i;
    }

    static int computeItemCount(final int dataSize,
                                final boolean hasHeader,
                                final boolean hasContinueWatching,
                                final boolean showFooter) {
        int count = dataSize;
        if (hasHeader) {
            count++;
        }
        if (hasContinueWatching) {
            count++;
        }
        if (showFooter) {
            count++;
        }
        return count;
    }

    static int computeContinueWatchingPosition(final boolean hasHeader) {
        return (hasHeader ? 1 : 0) + 1;
    }

    static int computeFooterPosition(final int dataSize,
                                     final boolean hasHeader,
                                     final boolean hasContinueWatching) {
        return dataSize + (hasHeader ? 1 : 0) + (hasContinueWatching ? 1 : 0);
    }

    static int computeDataIndex(final int adapterPosition,
                                final boolean hasHeader,
                                final boolean hasContinueWatching) {
        int index = adapterPosition;
        if (hasHeader) {
            index--;
        }
        if (hasContinueWatching
                && adapterPosition > computeContinueWatchingPosition(hasHeader)) {
            index--;
        }
        return index;
    }

    public List<InfoItem> getItemsList() {
        return infoItemList;
    }

    @Override
    public int getItemCount() {
        final int count = computeItemCount(
                infoItemList.size(), hasHeader(), hasContinueWatchingSection(), showFooter);

        if (DEBUG) {
            Log.d(TAG, "getItemCount() called with: "
                    + "count = " + count + ", infoItemList.size() = " + infoItemList.size() + ", "
                    + "hasHeader = " + hasHeader() + ", "
                    + "hasContinueWatching = " + hasContinueWatchingSection() + ", "
                    + "showFooter = " + showFooter);
        }
        return count;
    }

    private int getStreamOrdinal(final int dataIndex) {
        int ordinal = 0;
        for (int i = 0; i < dataIndex; i++) {
            if (infoItemList.get(i).getInfoType() == InfoItem.InfoType.STREAM) {
                ordinal++;
            }
        }
        return ordinal;
    }

    @Override
    public int getItemViewType(final int position) {
        if (DEBUG) {
            Log.d(TAG, "getItemViewType() called with: position = [" + position + "]");
        }

        final boolean headerPresent = hasHeader();
        final boolean continueWatchingPresent = hasContinueWatchingSection();

        if (headerPresent && position == 0) {
            return HEADER_TYPE;
        }
        if (showFooter && position == sizeConsideringHeaderAndSectionOffsets()) {
            return FOOTER_TYPE;
        }
        if (continueWatchingPresent
                && position == computeContinueWatchingPosition(headerPresent)) {
            return FLUX_CONTINUE_WATCHING_SECTION_TYPE;
        }

        final int dataIndex = computeDataIndex(position, headerPresent, continueWatchingPresent);
        final InfoItem item = infoItemList.get(dataIndex);
        switch (item.getInfoType()) {
            case STREAM:
                if (featuredHeroEnabled || fluxCinematicFeedEnabled) {
                    final int streamOrdinal = getStreamOrdinal(dataIndex);
                    if (featuredHeroEnabled && streamOrdinal == 0) {
                        return HERO_STREAM_HOLDER_TYPE;
                    }
                    if (fluxCinematicFeedEnabled) {
                        if (useMiniVariant) {
                            return FLUX_EDITORIAL_STREAM_HOLDER_TYPE;
                        }
                        if (streamOrdinal % FLUX_LANDSCAPE_CADENCE == 0) {
                            return FLUX_LANDSCAPE_STREAM_HOLDER_TYPE;
                        }
                        return FLUX_EDITORIAL_STREAM_HOLDER_TYPE;
                    }
                }
                if (itemMode == ItemViewMode.CARD) {
                    return CARD_STREAM_HOLDER_TYPE;
                } else if (itemMode == ItemViewMode.GRID) {
                    return GRID_STREAM_HOLDER_TYPE;
                } else if (useMiniVariant) {
                    return MINI_STREAM_HOLDER_TYPE;
                } else {
                    return STREAM_HOLDER_TYPE;
                }
            case CHANNEL:
                if (itemMode == ItemViewMode.CARD) {
                    return CARD_CHANNEL_HOLDER_TYPE;
                } else if (itemMode == ItemViewMode.GRID) {
                    return GRID_CHANNEL_HOLDER_TYPE;
                } else if (useMiniVariant) {
                    return MINI_CHANNEL_HOLDER_TYPE;
                } else {
                    return CHANNEL_HOLDER_TYPE;
                }
            case PLAYLIST:
                if (itemMode == ItemViewMode.CARD) {
                    return CARD_PLAYLIST_HOLDER_TYPE;
                } else if (itemMode == ItemViewMode.GRID) {
                    return GRID_PLAYLIST_HOLDER_TYPE;
                } else if (useMiniVariant) {
                    return MINI_PLAYLIST_HOLDER_TYPE;
                } else {
                    return PLAYLIST_HOLDER_TYPE;
                }
            case COMMENT:
                return COMMENT_HOLDER_TYPE;
            default:
                return -1;
        }
    }

    @NonNull
    @Override
    public RecyclerView.ViewHolder onCreateViewHolder(@NonNull final ViewGroup parent,
                                                      final int type) {
        if (DEBUG) {
            Log.d(TAG, "onCreateViewHolder() called with: "
                    + "parent = [" + parent + "], type = [" + type + "]");
        }
        switch (type) {
            // #4475 and #3368
            // Always create a new instance otherwise the same instance
            // is sometimes reused which causes a crash
            case HEADER_TYPE:
                return new HFHolder(headerSupplier.get());
            case FOOTER_TYPE:
                return new HFHolder(PignateFooterBinding
                        .inflate(layoutInflater, parent, false)
                        .getRoot()
                );
            case MINI_STREAM_HOLDER_TYPE:
                return new StreamMiniInfoItemHolder(infoItemBuilder, parent);
            case STREAM_HOLDER_TYPE:
                return new StreamInfoItemHolder(infoItemBuilder, parent);
            case GRID_STREAM_HOLDER_TYPE:
                return new StreamGridInfoItemHolder(infoItemBuilder, parent);
            case CARD_STREAM_HOLDER_TYPE:
                return new StreamCardInfoItemHolder(infoItemBuilder, parent);
            case HERO_STREAM_HOLDER_TYPE:
                return new StreamHeroInfoItemHolder(infoItemBuilder, parent);
            case FLUX_LANDSCAPE_STREAM_HOLDER_TYPE:
                return new StreamFluxCardInfoItemHolder(infoItemBuilder, parent);
            case FLUX_EDITORIAL_STREAM_HOLDER_TYPE:
                return new StreamFluxEditorialInfoItemHolder(infoItemBuilder, parent);
            case FLUX_CONTINUE_WATCHING_SECTION_TYPE:
                return new FluxHorizontalSectionHolder(
                        infoItemBuilder, parent, horizontalSectionViewPool);
            case MINI_CHANNEL_HOLDER_TYPE:
                return new ChannelMiniInfoItemHolder(infoItemBuilder, parent);
            case CHANNEL_HOLDER_TYPE:
                return new ChannelInfoItemHolder(infoItemBuilder, parent);
            case CARD_CHANNEL_HOLDER_TYPE:
                return new ChannelCardInfoItemHolder(infoItemBuilder, parent);
            case GRID_CHANNEL_HOLDER_TYPE:
                return new ChannelGridInfoItemHolder(infoItemBuilder, parent);
            case MINI_PLAYLIST_HOLDER_TYPE:
                return new PlaylistMiniInfoItemHolder(infoItemBuilder, parent);
            case PLAYLIST_HOLDER_TYPE:
                return new PlaylistInfoItemHolder(infoItemBuilder, parent);
            case GRID_PLAYLIST_HOLDER_TYPE:
                return new PlaylistGridInfoItemHolder(infoItemBuilder, parent);
            case CARD_PLAYLIST_HOLDER_TYPE:
                return new PlaylistCardInfoItemHolder(infoItemBuilder, parent);
            case COMMENT_HOLDER_TYPE:
                return new CommentInfoItemHolder(infoItemBuilder, parent);
            default:
                return new FallbackViewHolder(new View(parent.getContext()));
        }
    }

    @Override
    public void onBindViewHolder(@NonNull final RecyclerView.ViewHolder holder,
                                 final int position) {
        if (DEBUG) {
            Log.d(TAG, "onBindViewHolder() called with: "
                    + "holder = [" + holder.getClass().getSimpleName() + "], "
                    + "position = [" + position + "]");
        }
        if (holder instanceof FluxHorizontalSectionHolder) {
            ((FluxHorizontalSectionHolder) holder).bind(
                    CONTINUE_WATCHING_TITLE,
                    continueWatchingItems,
                    useMiniVariant,
                    continueWatchingScrollState);
        } else if (holder instanceof InfoItemHolder) {
            final int dataIndex = computeDataIndex(
                    position, hasHeader(), hasContinueWatchingSection());
            ((InfoItemHolder) holder).updateFromItem(
                    infoItemList.get(dataIndex), recordManager);
        }
    }

    @Override
    public void onViewRecycled(@NonNull final RecyclerView.ViewHolder holder) {
        if (holder instanceof FluxHorizontalSectionHolder) {
            continueWatchingScrollState =
                    ((FluxHorizontalSectionHolder) holder).saveScrollState();
        }
        super.onViewRecycled(holder);
    }

    public GridLayoutManager.SpanSizeLookup getSpanSizeLookup(final int spanCount) {
        return new GridLayoutManager.SpanSizeLookup() {
            @Override
            public int getSpanSize(final int position) {
                final int type = getItemViewType(position);
                return type == HEADER_TYPE || type == FOOTER_TYPE
                        || type == HERO_STREAM_HOLDER_TYPE
                        || type == FLUX_LANDSCAPE_STREAM_HOLDER_TYPE
                        || type == FLUX_EDITORIAL_STREAM_HOLDER_TYPE
                        || type == FLUX_CONTINUE_WATCHING_SECTION_TYPE ? spanCount : 1;
            }
        };
    }

    static class HFHolder extends RecyclerView.ViewHolder {
        HFHolder(final View v) {
            super(v);
        }
    }
}
