package m.co.rh.id.a_news_provider.base.room;

import android.database.Cursor;

import androidx.room.migration.Migration;
import androidx.sqlite.db.SupportSQLiteDatabase;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import m.co.rh.id.a_news_provider.base.util.UrlNormalizer;

public class DbMigration {
    public static Migration[] getAll() {
        return new Migration[]{MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4,
                MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9,
                MIGRATION_9_10, MIGRATION_10_11, MIGRATION_11_12, MIGRATION_12_13,
                MIGRATION_13_14, MIGRATION_14_15, MIGRATION_15_16, MIGRATION_16_17,
                MIGRATION_17_18};
    }

    public static final Migration MIGRATION_1_2 = new Migration(1, 2) {
        @Override
        public void migrate(SupportSQLiteDatabase database) {
            database.execSQL("ALTER TABLE `rss_item` ADD COLUMN pub_date INTEGER");
        }
    };

    public static final Migration MIGRATION_2_3 = new Migration(2, 3) {
        @Override
        public void migrate(SupportSQLiteDatabase database) {
            database.execSQL("ALTER TABLE `rss_channel` ADD COLUMN image_url TEXT");
        }
    };

    public static final Migration MIGRATION_3_4 = new Migration(3, 4) {
        @Override
        public void migrate(SupportSQLiteDatabase database) {
            // cleanup android notification that are not deleted due to bug
            database.execSQL("DELETE FROM `android_notification`");
        }
    };

    public static final Migration MIGRATION_4_5 = new Migration(4, 5) {
        @Override
        public void migrate(SupportSQLiteDatabase database) {
            database.execSQL("ALTER TABLE `rss_item` ADD COLUMN media_image TEXT");
        }
    };

    public static final Migration MIGRATION_5_6 = new Migration(5, 6) {
        @Override
        public void migrate(SupportSQLiteDatabase database) {
            database.execSQL("ALTER TABLE `rss_item` ADD COLUMN media_video TEXT");
        }
    };

    public static final Migration MIGRATION_6_7 = new Migration(6, 7) {
        @Override
        public void migrate(SupportSQLiteDatabase database) {
            database.execSQL("CREATE INDEX IF NOT EXISTS `index_rss_item_channel_id` ON `rss_item` (`channel_id`)");
        }
    };

    public static final Migration MIGRATION_7_8 = new Migration(7, 8) {
        @Override
        public void migrate(SupportSQLiteDatabase database) {
            database.execSQL("ALTER TABLE `rss_item` ADD COLUMN `is_favorite` INTEGER NOT NULL DEFAULT 0");
        }
    };

    /**
     * Proper fix for the duplicate rss_channel rows created before URL normalization
     * existed (issue #43 residual): channels whose stored URLs differ only by spelling
     * (trailing slashes, scheme/host casing, surrounding whitespace) are merged into
     * the oldest row (lowest id, the user's original feedName/createdDateTime), and
     * every stored channel URL is rewritten to its normalized spelling.
     * <p>
     * Item merging per duplicate group: an item of a losing channel whose link already
     * exists in the keeper channel is deleted while its is_read/is_favorite state is
     * OR-ed into the keeper item; any other item (including items with a null link,
     * which are never deduplicated) is re-pointed to the keeper channel with all its
     * columns preserved. android_notification rows referencing a losing channel are
     * re-pointed to the keeper so they are not orphaned. After the items and
     * notifications are handled the losing channel row is deleted.
     * <p>
     * Room 2.7.2 does not wrap {@link Migration#migrate(SupportSQLiteDatabase)} in a
     * transaction, so the transaction is created explicitly to keep the merge atomic.
     */
    public static final Migration MIGRATION_8_9 = new Migration(8, 9) {
        @Override
        public void migrate(SupportSQLiteDatabase db) {
            db.beginTransaction();
            try {
                mergeDuplicateChannels(db);
                db.setTransactionSuccessful();
            } finally {
                db.endTransaction();
            }
        }
    };

    /**
     * Adds the is_paused column to rss_channel. A paused channel keeps its history
     * but is skipped by RssSyncWorker (no sync, no notifications). All existing
     * channels default to not paused.
     */
    public static final Migration MIGRATION_9_10 = new Migration(9, 10) {
        @Override
        public void migrate(SupportSQLiteDatabase database) {
            database.execSQL("ALTER TABLE `rss_channel` ADD COLUMN `is_paused` INTEGER NOT NULL DEFAULT 0");
        }
    };

    /**
     * Adds the categories column to rss_item. It stores the feed-provided category
     * terms joined with the unit-separator delimiter (see
     * {@link m.co.rh.id.a_news_provider.base.util.RssItemCategories}). The column
     * is nullable with no default: rows created before this migration (and items of
     * paused channels) simply have no categories until their next feed sync.
     */
    public static final Migration MIGRATION_10_11 = new Migration(10, 11) {
        @Override
        public void migrate(SupportSQLiteDatabase database) {
            database.execSQL("ALTER TABLE `rss_item` ADD COLUMN `categories` TEXT");
        }
    };

    /**
     * Adds the index_rss_item_link index to rss_item.link. link is the join key of
     * the whole cross-feed duplicate story (issue #45): read/favorite state syncs by
     * link (updateRssItemsIsReadByLink etc.), the grouped all-channels list queries
     * GROUP BY link, and findRssItemsByLink backs the row's "also in N feeds"
     * expansion - all of these ran full table scans before. The index name must be
     * exactly Room's default (index_&lt;table&gt;_&lt;column&gt;) because the entity's
     * {@code @Index(value = {"link"})} is validated against the migrated schema and
     * any other name fails the schema check. It is a plain non-unique index: null
     * and empty links are legal (many rows may share them) and the duplicate state
     * they represent must keep storing fine.
     */
    public static final Migration MIGRATION_11_12 = new Migration(11, 12) {
        @Override
        public void migrate(SupportSQLiteDatabase database) {
            database.execSQL("CREATE INDEX IF NOT EXISTS `index_rss_item_link` ON `rss_item` (`link`)");
        }
    };

    /**
     * Adds the dedup_key column to rss_item, the cross-feed near-duplicate story
     * cluster key of the title-similarity collapse (issue #45 phase 2): rows
     * sharing a non-null, non-empty key are the same story (same link, or similar
     * normalized title at or above RssTitleNormalizer.JACCARD_THRESHOLD) and
     * collapse into one row in the all-channels grouped list. The key is assigned
     * by RssRepository at sync time only, so the column is nullable with no
     * default (same rationale as MIGRATION_10_11's categories): rows created
     * before this migration - and items of channels that never sync again (paused
     * or removed feeds) - simply have no key and keep the phase-1 exact-link
     * grouping until their channel's next sync; there is deliberately NO backfill.
     * <p>
     * The second statement creates the index under the EXACT Room-default name
     * (index_&lt;table&gt;_&lt;column&gt;, the same rule as MIGRATION_11_12's
     * link index) because the entity's {@code @Index(value = {"dedup_key"})} is
     * validated against the migrated schema and any other name fails the schema
     * check. It is a plain non-unique index: null and empty keys are legal and
     * numerous (every not-yet-re-synced row holds NULL), and the queries never
     * rely on uniqueness - the key is an opaque cluster label, not an identity.
     */
    public static final Migration MIGRATION_12_13 = new Migration(12, 13) {
        @Override
        public void migrate(SupportSQLiteDatabase database) {
            database.execSQL("ALTER TABLE `rss_item` ADD COLUMN `dedup_key` TEXT");
            database.execSQL("CREATE INDEX IF NOT EXISTS `index_rss_item_dedup_key` ON `rss_item` (`dedup_key`)");
        }
    };

    /**
     * Creates the article_content table for the in-app article reader (issue #28
     * phase 1): a link-keyed cache of extracted full-text article bodies that a
     * summary-only feed item can fetch on demand. The CREATE TABLE follows the
     * exact SQL Room generates for {@link m.co.rh.id.a_news_provider.base.entity.ArticleContent}:
     * every column is NOT NULL (link and content are &#64;NonNull Strings, the
     * fetch stamp is a primitive long) and the primary key is the link itself
     * (no autogenerate - the link is the identity, mirroring the by-link state
     * sync of rss_item). No index beyond the primary key: lookups are exact
     * link matches served by the PK. It is a brand-new table, so existing data
     * is untouched and no backfill exists (content is fetched lazily on demand).
     */
    public static final Migration MIGRATION_13_14 = new Migration(13, 14) {
        @Override
        public void migrate(SupportSQLiteDatabase database) {
            database.execSQL("CREATE TABLE IF NOT EXISTS `article_content` (`link` TEXT NOT NULL, `content` TEXT NOT NULL, `fetched_date_time` INTEGER NOT NULL, PRIMARY KEY(`link`))");
        }
    };

    /**
     * Adds the media_audio column to rss_item (issue #69 podcast audio phase 1):
     * the URL of an audio-classified media:content or enclosure element. The
     * column is nullable with no default: rows created before this migration
     * (and items of paused channels) simply have no audio until their next feed
     * sync (same rationale as MIGRATION_10_11's categories - no backfill).
     */
    public static final Migration MIGRATION_14_15 = new Migration(14, 15) {
        @Override
        public void migrate(SupportSQLiteDatabase database) {
            database.execSQL("ALTER TABLE `rss_item` ADD COLUMN `media_audio` TEXT");
        }
    };

    /**
     * Adds the per-feed sync-health columns to rss_channel (issue #50),
     * backing the sync backoff skip window and the future feed-health dashboard
     * (issue #42). Defaults and nullability follow this file's per-migration
     * convention: the failure counter is NOT NULL DEFAULT 0 so every migrated
     * channel starts healthy (same shape as MIGRATION_9_10's is_paused), while
     * the observability columns (last HTTP status, last attempt time, last
     * error) are nullable with no default - rows migrated before this migration
     * simply have no recorded attempt yet, and their next real sync stamps
     * them; there is deliberately NO backfill (same rationale as
     * MIGRATION_10_11's categories).
     * <p>
     * Room 2.7.2 does not wrap {@link Migration#migrate(SupportSQLiteDatabase)}
     * in a transaction, so the transaction is created explicitly to keep the
     * four column additions atomic (same pattern as MIGRATION_8_9).
     */
    public static final Migration MIGRATION_15_16 = new Migration(15, 16) {
        @Override
        public void migrate(SupportSQLiteDatabase db) {
            db.beginTransaction();
            try {
                db.execSQL("ALTER TABLE `rss_channel` ADD COLUMN `consecutive_failures` INTEGER NOT NULL DEFAULT 0");
                db.execSQL("ALTER TABLE `rss_channel` ADD COLUMN `last_http_status` INTEGER");
                db.execSQL("ALTER TABLE `rss_channel` ADD COLUMN `last_sync_attempt_date_time` INTEGER");
                db.execSQL("ALTER TABLE `rss_channel` ADD COLUMN `last_error` TEXT");
                db.setTransactionSuccessful();
            } finally {
                db.endTransaction();
            }
        }
    };

    /**
     * Creates the article_translation table for the offline translation feature
     * (issue #72): a link-keyed cache of on-device article translations, one row
     * per link holding the LATEST translated body. The CREATE TABLE follows the
     * exact SQL Room generates for
     * {@link m.co.rh.id.a_news_provider.base.entity.ArticleTranslation}: every
     * column is NOT NULL (link, target_language and translated_text are
     * &#64;NonNull Strings, the creation stamp is a primitive long) and the
     * primary key is the link itself (no autogenerate - the link is the
     * identity, same shape as the article_content table of MIGRATION_13_14).
     * No index beyond the primary key: lookups are exact link matches served by
     * the PK. It is a brand-new table, so existing data is untouched and no
     * backfill exists (articles are translated lazily on demand).
     */
    public static final Migration MIGRATION_16_17 = new Migration(16, 17) {
        @Override
        public void migrate(SupportSQLiteDatabase database) {
            database.execSQL("CREATE TABLE IF NOT EXISTS `article_translation` (`link` TEXT NOT NULL, `target_language` TEXT NOT NULL, `translated_text` TEXT NOT NULL, `created_at` INTEGER NOT NULL, PRIMARY KEY(`link`))");
        }
    };

    /**
     * Adds the notify_enabled column to rss_channel (issue #52 per-feed notify
     * opt-out). A notify-disabled channel still syncs and keeps its history,
     * only the notification pass (RssSyncNotificationWorker) skips it - unlike
     * a paused channel which is skipped by RssSyncWorker entirely. All existing
     * channels default to notifications enabled (same shape as
     * MIGRATION_9_10's is_paused).
     */
    public static final Migration MIGRATION_17_18 = new Migration(17, 18) {
        @Override
        public void migrate(SupportSQLiteDatabase database) {
            database.execSQL("ALTER TABLE `rss_channel` ADD COLUMN `notify_enabled` INTEGER NOT NULL DEFAULT 1");
        }
    };

    private static void mergeDuplicateChannels(SupportSQLiteDatabase db) {
        // group channel ids by normalized url; the ORDER BY id ASC makes the first row
        // of every group the keeper (lowest id = the user's original feed)
        Map<String, List<Long>> groupsByNormalizedUrl = new LinkedHashMap<>();
        Cursor cursor = db.query("SELECT id, url FROM rss_channel ORDER BY id ASC");
        try {
            int idIndex = cursor.getColumnIndexOrThrow("id");
            int urlIndex = cursor.getColumnIndexOrThrow("url");
            while (cursor.moveToNext()) {
                long channelId = cursor.getLong(idIndex);
                String url = cursor.isNull(urlIndex) ? null : cursor.getString(urlIndex);
                if (url == null) {
                    // rows without a url are never grouped - each stays untouched
                    continue;
                }
                String normalizedUrl = new UrlNormalizer().normalizeUrl(url);
                List<Long> group = groupsByNormalizedUrl.get(normalizedUrl);
                if (group == null) {
                    group = new ArrayList<>();
                    groupsByNormalizedUrl.put(normalizedUrl, group);
                }
                group.add(channelId);
            }
        } finally {
            cursor.close();
        }
        // cursor is closed before any modification - safe to update and delete here
        for (Map.Entry<String, List<Long>> groupEntry : groupsByNormalizedUrl.entrySet()) {
            List<Long> channelIds = groupEntry.getValue();
            long keeperChannelId = channelIds.get(0);
            // canonicalize the keeper's url - also self-heals singleton groups whose
            // stored spelling was legacy (casing, whitespace, trailing slashes)
            db.execSQL("UPDATE rss_channel SET url = ? WHERE id = ?",
                    new Object[]{groupEntry.getKey(), keeperChannelId});
            for (int i = 1; i < channelIds.size(); i++) {
                long loserChannelId = channelIds.get(i);
                mergeRssItems(db, loserChannelId, keeperChannelId);
                // notifications referencing the losing channel are re-pointed to the
                // keeper, otherwise the orphaned ref_id self-deletes them on tap
                db.execSQL("UPDATE android_notification SET ref_id = ? WHERE ref_id = ?",
                        new Object[]{keeperChannelId, loserChannelId});
                // all loser items are deleted or re-pointed by now
                db.execSQL("DELETE FROM rss_channel WHERE id = ?", new Object[]{loserChannelId});
            }
        }
    }

    private static void mergeRssItems(SupportSQLiteDatabase db, long loserChannelId,
                                      long keeperChannelId) {
        // read all loser items first and close the cursor before modifying the table
        List<LoserRssItem> loserRssItems = new ArrayList<>();
        Cursor cursor = db.query(
                "SELECT id, link, is_read, is_favorite FROM rss_item WHERE channel_id = ?",
                new Object[]{loserChannelId});
        try {
            int idIndex = cursor.getColumnIndexOrThrow("id");
            int linkIndex = cursor.getColumnIndexOrThrow("link");
            int isReadIndex = cursor.getColumnIndexOrThrow("is_read");
            int isFavoriteIndex = cursor.getColumnIndexOrThrow("is_favorite");
            while (cursor.moveToNext()) {
                loserRssItems.add(new LoserRssItem(
                        cursor.getLong(idIndex),
                        cursor.isNull(linkIndex) ? null : cursor.getString(linkIndex),
                        cursor.getInt(isReadIndex) != 0,
                        cursor.getInt(isFavoriteIndex) != 0));
            }
        } finally {
            cursor.close();
        }
        for (LoserRssItem loserRssItem : loserRssItems) {
            if (loserRssItem.link == null) {
                // null-link items can never match a keeper item - always re-point
                repointRssItem(db, loserRssItem.id, keeperChannelId);
                continue;
            }
            long keeperItemId = -1;
            boolean keeperIsRead = false;
            boolean keeperIsFavorite = false;
            Cursor keeperCursor = db.query(
                    "SELECT id, is_read, is_favorite FROM rss_item WHERE channel_id = ? AND link = ?",
                    new Object[]{keeperChannelId, loserRssItem.link});
            try {
                if (keeperCursor.moveToFirst()) {
                    keeperItemId = keeperCursor.getLong(0);
                    keeperIsRead = keeperCursor.getInt(1) != 0;
                    keeperIsFavorite = keeperCursor.getInt(2) != 0;
                }
            } finally {
                keeperCursor.close();
            }
            if (keeperItemId == -1) {
                // no counterpart in the keeper channel - re-point with all columns preserved
                repointRssItem(db, loserRssItem.id, keeperChannelId);
            } else {
                // duplicate link - OR the states so no read/favorite state is lost
                db.execSQL("UPDATE rss_item SET is_read = ?, is_favorite = ? WHERE id = ?",
                        new Object[]{loserRssItem.isRead || keeperIsRead,
                                loserRssItem.isFavorite || keeperIsFavorite, keeperItemId});
                db.execSQL("DELETE FROM rss_item WHERE id = ?", new Object[]{loserRssItem.id});
            }
        }
    }

    private static void repointRssItem(SupportSQLiteDatabase db, long rssItemId,
                                       long keeperChannelId) {
        db.execSQL("UPDATE rss_item SET channel_id = ? WHERE id = ?",
                new Object[]{keeperChannelId, rssItemId});
    }

    private static final class LoserRssItem {
        private final long id;
        private final String link;
        private final boolean isRead;
        private final boolean isFavorite;

        private LoserRssItem(long id, String link, boolean isRead, boolean isFavorite) {
            this.id = id;
            this.link = link;
            this.isRead = isRead;
            this.isFavorite = isFavorite;
        }
    }
}
