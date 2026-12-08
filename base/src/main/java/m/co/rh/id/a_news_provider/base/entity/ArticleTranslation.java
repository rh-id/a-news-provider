package m.co.rh.id.a_news_provider.base.entity;

import androidx.annotation.NonNull;
import androidx.room.ColumnInfo;
import androidx.room.Entity;
import androidx.room.PrimaryKey;

/**
 * Cached on-device translation of an rss_item's article body, keyed by the
 * item's link (issue #72, offline translation). One row per link holds the
 * LATEST translation: a re-translate into the same language overwrites the
 * row (REPLACE upsert), a translate into another language overwrites it too -
 * the table caches what the detail page shows last, not a history (a history
 * per (link, language) would grow unbounded for zero user value today).
 * <p>
 * Deliberately a SEPARATE table (not a column on rss_item), mirroring the
 * {@link ArticleContent} design: the sync upsert {@code upsertRssItemsForChannel}
 * overwrites the feed-provided fields of matched rows on every sync, so a
 * translation column on rss_item would be clobbered after each sync and the
 * article would re-translate on every open. Being link-keyed and untouched by
 * syncs, a finished translation survives feed updates indefinitely; rows whose
 * link no longer exists on any rss_item are removed by
 * {@code ArticleTranslationDao.deleteOrphanArticleTranslation()} at the end of
 * a sync prune and after channel deletion (the same two sweeps that clean the
 * article_content cache).
 */
@Entity(tableName = "article_translation")
public class ArticleTranslation {

    /**
     * The rss_item link this translation belongs to. Primary key with NO
     * autogenerate: the link IS the identity (one latest translation per
     * link), mirroring the by-link keying of ArticleContent and the read/
     * favorite state sync of rss_item.
     */
    @NonNull
    @PrimaryKey
    @ColumnInfo(name = "link")
    public String link;

    /**
     * The target language of the stored translation, as a BCP-47 pair code
     * (normalized by TranslationLocales, e.g. {@code de}, {@code zh_hant}).
     * Stored so the translate command can short-circuit when the cached row
     * already carries a translation into the requested language (a cache row
     * for a DIFFERENT target language is stale and gets re-translated).
     */
    @NonNull
    @ColumnInfo(name = "target_language")
    public String targetLanguage;

    /**
     * The full translated article body, paragraphs separated by blank lines
     * ({@code \n\n}), ready to render into the detail page's text view.
     */
    @NonNull
    @ColumnInfo(name = "translated_text")
    public String translatedText;

    /**
     * When the translation was produced, in epoch millis. Informational only
     * today (no staleness policy is applied yet), kept for future refresh
     * decisions (same rationale as ArticleContent.fetchedDateTime).
     */
    @ColumnInfo(name = "created_at")
    public long createdAt;

    public ArticleTranslation(@NonNull String link, @NonNull String targetLanguage,
                              @NonNull String translatedText, long createdAt) {
        this.link = link;
        this.targetLanguage = targetLanguage;
        this.translatedText = translatedText;
        this.createdAt = createdAt;
    }

    @NonNull
    @Override
    public String toString() {
        return "ArticleTranslation{" +
                "link='" + link + '\'' +
                ", targetLanguage='" + targetLanguage + '\'' +
                ", translatedText length=" + translatedText.length() +
                ", createdAt=" + createdAt +
                '}';
    }
}
