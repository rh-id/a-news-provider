package m.co.rh.id.a_news_provider.base.provider.component.dao;

import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;

import m.co.rh.id.a_news_provider.base.entity.ArticleTranslation;

@Dao
public abstract class ArticleTranslationDao {

    /**
     * Inserts or replaces the translation of one link. REPLACE (not plain
     * INSERT) so a re-translate overwrites the previous row - the table keeps
     * exactly the LATEST translation per link (see
     * {@link ArticleTranslation}).
     * This method must be called on a background thread.
     *
     * @param articleTranslation the translation row to upsert, keyed by link
     */
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    public abstract void upsertArticleTranslation(ArticleTranslation articleTranslation);

    /**
     * Finds the latest translation of the given link, whatever its target
     * language (the caller checks {@code ArticleTranslation.targetLanguage}
     * against the requested one).
     * This method must be called on a background thread.
     *
     * @param link the item link to look up
     * @return the latest translation, or null when the link was never translated
     */
    @Query("SELECT * FROM article_translation WHERE link = :link")
    public abstract ArticleTranslation findArticleTranslationByLink(String link);

    /**
     * Deletes every translation whose link no longer exists on any rss_item
     * row. Runs AFTER item deletion (the keep-read-items prune at the end of
     * a sync, and channel deletion), mirroring
     * {@code ArticleContentDao.deleteOrphanArticleContent()}: the translation
     * cache is link-keyed and untouched by sync upserts, so item rows can
     * disappear while their translation rows survive - those rows are garbage
     * nobody can ever open again (no rss_item carries the link anymore, so no
     * detail page can reference them).
     * <p>
     * The subquery mirrors the link-validity rules used everywhere else in the
     * codebase ({@code link IS NOT NULL AND link != ''}): rows with a null or
     * empty link can never be translation keys anyway
     * ({@code ArticleTranslation.link} is a NOT NULL primary key that is only
     * ever written from a validated non-empty item link), so excluding them
     * from the IN-subquery is safe and keeps all-null-link edge cases from
     * wiping the whole table. Returns the number of deleted rows so callers
     * can log it.
     * This method must be called on a background thread.
     *
     * @return the number of orphaned translation rows deleted
     */
    @Query("DELETE FROM article_translation WHERE link NOT IN " +
            "(SELECT DISTINCT link FROM rss_item WHERE link IS NOT NULL AND link != '')")
    public abstract int deleteOrphanArticleTranslation();
}
