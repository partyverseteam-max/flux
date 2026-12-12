/*
 * SPDX-FileCopyrightText: 2017-2024 NewPipe contributors <https://newpipe.net>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package org.schabi.newpipe.fragments.list.kiosk;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.MenuInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.ActionBar;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;

import com.evernote.android.state.State;

import org.schabi.newpipe.R;
import org.schabi.newpipe.error.ErrorInfo;
import org.schabi.newpipe.error.UserAction;
import org.schabi.newpipe.extractor.ListExtractor;
import org.schabi.newpipe.extractor.NewPipe;
import org.schabi.newpipe.extractor.ServiceList;
import org.schabi.newpipe.extractor.StreamingService;
import org.schabi.newpipe.extractor.exceptions.ExtractionException;
import org.schabi.newpipe.extractor.kiosk.KioskInfo;
import org.schabi.newpipe.extractor.linkhandler.ListLinkHandlerFactory;
import org.schabi.newpipe.extractor.localization.ContentCountry;
import org.schabi.newpipe.extractor.services.media_ccc.extractors.MediaCCCLiveStreamKiosk;
import org.schabi.newpipe.extractor.stream.StreamInfoItem;
import org.schabi.newpipe.fragments.list.BaseListInfoFragment;
import org.schabi.newpipe.info_list.FluxContinueWatchingLoader;
import org.schabi.newpipe.local.history.HistoryRecordManager;
import org.schabi.newpipe.util.DependentPreferenceHelper;
import org.schabi.newpipe.util.ExtractorHelper;
import org.schabi.newpipe.util.KioskTranslator;
import org.schabi.newpipe.util.Localization;

import java.util.Collections;

import io.reactivex.rxjava3.android.schedulers.AndroidSchedulers;
import io.reactivex.rxjava3.core.Single;
import io.reactivex.rxjava3.disposables.Disposable;

public class KioskFragment extends BaseListInfoFragment<StreamInfoItem, KioskInfo> {
    private static final int COLOR_FLUX_ACCENT = 0xFF9270FF;

    @State
    String kioskId = "";
    String kioskTranslatedName;
    @State
    ContentCountry contentCountry;

    private HistoryRecordManager historyRecordManager;
    private Disposable continueWatchingDisposable;
    @Nullable
    private SwipeRefreshLayout swipeRefreshLayout;

    /*//////////////////////////////////////////////////////////////////////////
    // Views
    //////////////////////////////////////////////////////////////////////////*/

    public static KioskFragment getInstance(final int serviceId) throws ExtractionException {
        return getInstance(serviceId, NewPipe.getService(serviceId)
                .getKioskList().getDefaultKioskId());
    }

    public static KioskFragment getInstance(final int serviceId, final String kioskId)
            throws ExtractionException {
        final KioskFragment instance = new KioskFragment();
        final StreamingService service = NewPipe.getService(serviceId);
        final ListLinkHandlerFactory kioskLinkHandlerFactory = service.getKioskList()
                .getListLinkHandlerFactoryByType(kioskId);
        instance.setInitialData(serviceId,
                kioskLinkHandlerFactory.fromId(kioskId).getUrl(), kioskId);
        instance.kioskId = kioskId;
        return instance;
    }

    public KioskFragment() {
        super(UserAction.REQUESTED_KIOSK);
    }

    /*//////////////////////////////////////////////////////////////////////////
    // LifeCycle
    //////////////////////////////////////////////////////////////////////////*/

    @Override
    protected boolean isFluxCinematicHomeEnabled() {
        return useAsFrontPage;
    }

    @Override
    public void onCreate(final Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        kioskTranslatedName = KioskTranslator.getTranslatedKioskName(kioskId, activity);
        name = kioskTranslatedName;
        contentCountry = Localization.getPreferredContentCountry(requireContext());
    }

    @Override
    protected void initViews(final View rootView, final Bundle savedInstanceState) {
        super.initViews(rootView, savedInstanceState);

        swipeRefreshLayout = rootView.findViewById(R.id.flux_home_swipe_refresh);
        if (swipeRefreshLayout != null) {
            final boolean enablePullToRefresh = isFluxCinematicHomeEnabled();
            swipeRefreshLayout.setEnabled(enablePullToRefresh);
            if (enablePullToRefresh) {
                swipeRefreshLayout.setColorSchemeColors(COLOR_FLUX_ACCENT);
                swipeRefreshLayout.setOnRefreshListener(() -> {
                    if (isLoading.get()) {
                        stopSwipeRefresh();
                        return;
                    }
                    reloadContent();
                });
            }
        }
    }

    @Override
    public void onResume() {
        super.onResume();
        if (!Localization.getPreferredContentCountry(requireContext()).equals(contentCountry)) {
            reloadContent();
        }
        if (useAsFrontPage && activity != null) {
            try {
                setTitle(kioskTranslatedName);
            } catch (final Exception e) {
                showSnackBarError(new ErrorInfo(e, UserAction.UI_ERROR, "Setting kiosk title"));
            }
        }
        startObservingContinueWatching();
    }

    @Override
    public void onPause() {
        stopSwipeRefresh();
        stopObservingContinueWatching();
        super.onPause();
    }

    @Override
    public void onDestroyView() {
        stopSwipeRefresh();
        if (swipeRefreshLayout != null) {
            swipeRefreshLayout.setOnRefreshListener(null);
            swipeRefreshLayout = null;
        }
        super.onDestroyView();
    }

    @Override
    public void onDestroy() {
        stopObservingContinueWatching();
        super.onDestroy();
    }

    private void stopSwipeRefresh() {
        if (swipeRefreshLayout != null && swipeRefreshLayout.isRefreshing()) {
            swipeRefreshLayout.setRefreshing(false);
        }
    }

    private void startObservingContinueWatching() {
        stopObservingContinueWatching();
        if (!isFluxCinematicHomeEnabled() || infoListAdapter == null || getContext() == null) {
            return;
        }
        if (!DependentPreferenceHelper.getPositionsInListsEnabled(requireContext())) {
            infoListAdapter.setContinueWatchingItems(Collections.emptyList());
            return;
        }
        if (historyRecordManager == null) {
            historyRecordManager = new HistoryRecordManager(requireContext());
        }
        continueWatchingDisposable = FluxContinueWatchingLoader
                .observeContinueWatching(historyRecordManager)
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe(
                        items -> {
                            if (infoListAdapter != null) {
                                infoListAdapter.setContinueWatchingItems(items);
                            }
                        },
                        throwable -> {
                            if (infoListAdapter != null) {
                                infoListAdapter.setContinueWatchingItems(Collections.emptyList());
                            }
                        }
                );
    }

    private void stopObservingContinueWatching() {
        if (continueWatchingDisposable != null) {
            continueWatchingDisposable.dispose();
            continueWatchingDisposable = null;
        }
    }

    @Override
    public View onCreateView(@NonNull final LayoutInflater inflater,
                             @Nullable final ViewGroup container,
                             @Nullable final Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_kiosk, container, false);
    }

    /*//////////////////////////////////////////////////////////////////////////
    // Menu
    //////////////////////////////////////////////////////////////////////////*/

    @Override
    public void onCreateOptionsMenu(@NonNull final Menu menu,
                                    @NonNull final MenuInflater inflater) {
        super.onCreateOptionsMenu(menu, inflater);
        final ActionBar supportActionBar = activity.getSupportActionBar();
        if (supportActionBar != null && useAsFrontPage) {
            supportActionBar.setDisplayHomeAsUpEnabled(false);
        }
    }

    /*//////////////////////////////////////////////////////////////////////////
    // Load and handle
    //////////////////////////////////////////////////////////////////////////*/

    @Override
    public Single<KioskInfo> loadResult(final boolean forceReload) {
        contentCountry = Localization.getPreferredContentCountry(requireContext());
        return ExtractorHelper.getKioskInfo(serviceId, url, forceReload);
    }

    @Override
    public Single<ListExtractor.InfoItemsPage<StreamInfoItem>> loadMoreItemsLogic() {
        return ExtractorHelper.getMoreKioskItems(serviceId, url, currentNextPage);
    }

    /*//////////////////////////////////////////////////////////////////////////
    // Contract
    //////////////////////////////////////////////////////////////////////////*/

    @Override
    public void showLoading() {
        if (swipeRefreshLayout != null && swipeRefreshLayout.isRefreshing()) {
            if (emptyStateView != null) {
                emptyStateView.setVisibility(View.GONE);
            }
            hideErrorPanel();
            return;
        }
        super.showLoading();
    }

    @Override
    public void hideLoading() {
        stopSwipeRefresh();
        super.hideLoading();
    }

    @Override
    public void handleResult(@NonNull final KioskInfo result) {
        super.handleResult(result);

        name = kioskTranslatedName;
        setTitle(kioskTranslatedName);
    }

    @Override
    public void showEmptyState() {
        // show "no live streams" for live stream kiosk
        stopSwipeRefresh();
        super.showEmptyState();
        if (currentInfo != null
                && MediaCCCLiveStreamKiosk.KIOSK_ID.equals(currentInfo.getId())
                && ServiceList.MediaCCC.getServiceId() == currentInfo.getServiceId()) {
            setEmptyStateMessage(R.string.no_live_streams);
        }
    }

    @Override
    public void handleError() {
        stopSwipeRefresh();
        super.handleError();
    }
}
