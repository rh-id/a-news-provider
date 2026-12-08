package m.co.rh.id.a_news_provider.app.provider.component.notifier;


import java.util.List;
import java.util.Optional;

import io.reactivex.rxjava3.core.BackpressureStrategy;
import io.reactivex.rxjava3.core.Flowable;
import io.reactivex.rxjava3.subjects.PublishSubject;
import m.co.rh.id.a_news_provider.base.entity.RssChannel;
import m.co.rh.id.a_news_provider.base.entity.RssItem;
import m.co.rh.id.a_news_provider.base.model.RssModel;
import m.co.rh.id.a_news_provider.base.model.SyncResult;

/**
 * A hub for RSS change events. Emits events when RSS models are added, synced, or updated,
 * when RSS items are marked as read (user-initiated via
 * {@link #itemsMarkedRead(Long)} or auto-aged by the unread retention window via
 * {@link #itemsMarkedReadAuto(Long)}), when the read-item retention window prunes
 * the archive (auto, via {@link #itemsPrunedAuto(Long)}), when an article's
 * full-text content was fetched and cached (issue #28, via
 * {@link #articleContentUpdated(String)}), when an article's on-device
 * translation was produced and cached (issue #72, via
 * {@link #articleTranslationUpdated(String)}), and when a sync run ends with a
 * per-channel success/failure summary (issue #50, via {@link #syncSummary(SyncResult)}).
 */
public class RssChangeNotifier {
    private final PublishSubject<Optional<RssModel>> mAddedRssModelPublishSubject;
    private final PublishSubject<Optional<RssChannel>> mUpdatedRssChannelPublishSubject;
    private final PublishSubject<List<RssModel>> mSyncedRssModelPublishSubject;
    private final PublishSubject<RssItem> mUpdatedRssItemSubject;
    private final PublishSubject<Optional<RssChannel>> mDeletedRssChannelPublishSubject;
    private final PublishSubject<Optional<Long>> mItemsMarkedReadSubject;
    private final PublishSubject<Optional<Long>> mItemsMarkedReadAutoSubject;
    private final PublishSubject<Optional<Long>> mItemsPrunedAutoSubject;
    private final PublishSubject<String> mArticleContentUpdatedSubject;
    private final PublishSubject<String> mArticleTranslationUpdatedSubject;
    private final PublishSubject<SyncResult> mSyncSummarySubject;

    public RssChangeNotifier() {
        mAddedRssModelPublishSubject = PublishSubject.create();
        mUpdatedRssChannelPublishSubject = PublishSubject.create();
        mSyncedRssModelPublishSubject = PublishSubject.create();
        mUpdatedRssItemSubject = PublishSubject.create();
        mDeletedRssChannelPublishSubject = PublishSubject.create();
        mItemsMarkedReadSubject = PublishSubject.create();
        mItemsMarkedReadAutoSubject = PublishSubject.create();
        mItemsPrunedAutoSubject = PublishSubject.create();
        mArticleContentUpdatedSubject = PublishSubject.create();
        mArticleTranslationUpdatedSubject = PublishSubject.create();
        mSyncSummarySubject = PublishSubject.create();
    }

    /**
     * Emits a new RSS model that was successfully added.
     *
     * @param rssModel the new RSS model
     */
    public void liveNewRssModel(RssModel rssModel) {
        mAddedRssModelPublishSubject.onNext(Optional.ofNullable(rssModel));
    }

    /**
     * Emits RSS models that were synced.
     *
     * @param rssModels the synced RSS models
     */
    public void liveSyncedRssModel(List<RssModel> rssModels) {
        mSyncedRssModelPublishSubject.onNext(rssModels);
    }

    /**
     * Emits an RSS channel update event.
     *
     * @param rssChannel the updated channel
     */
    public void updatedRssChannel(RssChannel rssChannel) {
        mUpdatedRssChannelPublishSubject.onNext(Optional.ofNullable(rssChannel));
    }

    /**
     * Emits an RSS item update event.
     *
     * @param rssItem the updated item
     */
    public void updatedRssItem(RssItem rssItem) {
        mUpdatedRssItemSubject.onNext(rssItem);
    }

    /**
     * Emits an RSS channel deletion event.
     *
     * @param rssChannel the deleted channel
     */
    public void deletedRssChannel(RssChannel rssChannel) {
        mDeletedRssChannelPublishSubject.onNext(Optional.ofNullable(rssChannel));
    }

    /**
     * Emits a user-initiated items marked as read event (e.g. "mark all read").
     * Consumers that show user-facing feedback (HomePage toast) subscribe to this
     * event only; auto-aging emits on {@link #itemsMarkedReadAuto(Long)} instead.
     *
     * @param channelId the channel id of the marked items, null for all channels
     */
    public void itemsMarkedRead(Long channelId) {
        mItemsMarkedReadSubject.onNext(Optional.ofNullable(channelId));
    }

    /**
     * Emits an auto mark-read event raised by the unread retention window
     * (unread items older than the configured days aged to read at the end of a sync).
     * Kept separate from the user-initiated {@link #itemsMarkedRead(Long)} so user-facing
     * feedback (HomePage toast) is never triggered by background aging, while list-refresh
     * consumers subscribe to both events.
     *
     * @param channelId the channel id of the auto-marked items, null for all channels
     */
    public void itemsMarkedReadAuto(Long channelId) {
        mItemsMarkedReadAutoSubject.onNext(Optional.ofNullable(channelId));
    }

    /**
     * Emits an auto-prune event raised by the read-item retention window
     * (issue #37: read, non-favorite items that fell out of their feed are deleted
     * at the end of a sync once older than the configured keep-read-items days).
     * Kept separate from the mark-read events so each background maintenance pass
     * has its own stream. Deleting read items cannot change unread counts, so no
     * unread-count refresh is wired - only open list windows showing read items
     * need reloading, and they subscribe to this event.
     *
     * @param channelId the channel id of the pruned items, null for all channels
     */
    public void itemsPrunedAuto(Long channelId) {
        mItemsPrunedAutoSubject.onNext(Optional.ofNullable(channelId));
    }

    /**
     * Emits an article-content-updated event: the full-text body of the article
     * with the given link was fetched, extracted and cached in the
     * article_content table (issue #28 phase 1). Raised by
     * FetchArticleContentCmd after its successful cache write; an open detail
     * page for that link subscribes to switch into reader mode. Deliberately a
     * SEPARATE subject from the rss-item update stream: item updates mean
     * feed-sync state changes (reload list windows), while this event is a
     * page-scoped content delivery that no list view may react to.
     *
     * @param link the link of the article whose content became available
     */
    public void articleContentUpdated(String link) {
        mArticleContentUpdatedSubject.onNext(link);
    }

    /**
     * Emits an article-translation-updated event: the on-device translation of
     * the article with the given link was produced and cached in the
     * article_translation table (issue #72). Raised by TranslateArticleCmd
     * after its successful cache write; an open detail page for that link
     * subscribes to show the translated body (Stage C). Deliberately a
     * SEPARATE subject from the article-content stream: fetching content and
     * translating it are different stages with different consumers, and the
     * translation event must not re-trigger reader-mode logic.
     *
     * @param link the link of the article whose translation became available
     */
    public void articleTranslationUpdated(String link) {
        mArticleTranslationUpdatedSubject.onNext(link);
    }

    /**
     * Emits the per-channel success/failure summary of one finished sync run
     * (issue #50). Raised directly by RssSyncWorker at the end of doWork()
     * (worker-emits-directly, same precedent as the auto mark-read event the
     * worker raises via {@code autoMarkOldItemsRead}) so UI consumers can show
     * honest sync feedback - the old unconditional "Feed sync success" toast
     * fired even when every channel failed. Nothing is emitted for an empty
     * run (no channel attempted): the worker simply never calls this.
     *
     * @param syncResult the summary of the finished sync run
     */
    public void syncSummary(SyncResult syncResult) {
        mSyncSummarySubject.onNext(syncResult);
    }

    /**
     * Provides a Flowable stream of new RSS model events.
     *
     * @return Flowable that emits optional RSS models
     */
    public Flowable<Optional<RssModel>> liveNewRssModel() {
        return Flowable.fromObservable(mAddedRssModelPublishSubject, BackpressureStrategy.BUFFER);
    }

    /**
     * Provides a Flowable stream of updated RSS channel events.
     *
     * @return Flowable that emits optional updated RSS channels
     */
    public Flowable<Optional<RssChannel>> updatedRssChannel() {
        return Flowable.fromObservable(mUpdatedRssChannelPublishSubject, BackpressureStrategy.BUFFER);
    }

    /**
     * Provides a Flowable stream of synced RSS model events.
     *
     * @return Flowable that emits lists of synced RSS models
     */
    public Flowable<List<RssModel>> liveSyncedRssModel() {
        return Flowable.fromObservable(mSyncedRssModelPublishSubject, BackpressureStrategy.BUFFER);
    }

    /**
     * Provides a Flowable stream of updated RSS item events.
     *
     * @return Flowable that emits updated RSS items
     */
    public Flowable<RssItem> getUpdatedRssItem() {
        return Flowable.fromObservable(mUpdatedRssItemSubject, BackpressureStrategy.BUFFER);
    }

    /**
     * Provides a Flowable stream of deleted RSS channel events.
     *
     * @return Flowable that emits optional deleted RSS channels
     */
    public Flowable<Optional<RssChannel>> deletedRssChannel() {
        return Flowable.fromObservable(mDeletedRssChannelPublishSubject, BackpressureStrategy.BUFFER);
    }

    /**
     * Provides a Flowable stream of items marked as read events.
     *
     * @return Flowable that emits the optional channel id of the marked items, empty for all channels
     */
    public Flowable<Optional<Long>> getItemsMarkedRead() {
        return Flowable.fromObservable(mItemsMarkedReadSubject, BackpressureStrategy.BUFFER);
    }

    /**
     * Provides a Flowable stream of auto mark-read events (unread retention window).
     *
     * @return Flowable that emits the optional channel id of the auto-marked items, empty for all channels
     */
    public Flowable<Optional<Long>> getItemsMarkedReadAuto() {
        return Flowable.fromObservable(mItemsMarkedReadAutoSubject, BackpressureStrategy.BUFFER);
    }

    /**
     * Provides a Flowable stream of auto-prune events (read-item retention window).
     *
     * @return Flowable that emits the optional channel id of the pruned items, empty for all channels
     */
    public Flowable<Optional<Long>> getItemsPrunedAuto() {
        return Flowable.fromObservable(mItemsPrunedAutoSubject, BackpressureStrategy.BUFFER);
    }

    /**
     * Provides a Flowable stream of article-content-updated events.
     *
     * @return Flowable that emits the link of the article whose full-text
     * content was fetched and cached
     */
    public Flowable<String> getArticleContentUpdated() {
        return Flowable.fromObservable(mArticleContentUpdatedSubject, BackpressureStrategy.BUFFER);
    }

    /**
     * Provides a Flowable stream of article-translation-updated events (issue #72).
     *
     * @return Flowable that emits the link of the article whose on-device
     * translation was produced and cached
     */
    public Flowable<String> getArticleTranslationUpdated() {
        return Flowable.fromObservable(mArticleTranslationUpdatedSubject, BackpressureStrategy.BUFFER);
    }

    /**
     * Provides a Flowable stream of sync summary events (issue #50).
     *
     * @return Flowable that emits the {@link SyncResult} of each finished sync
     * run that attempted at least one channel
     */
    public Flowable<SyncResult> liveSyncSummary() {
        return Flowable.fromObservable(mSyncSummarySubject, BackpressureStrategy.BUFFER);
    }
}
