package m.co.rh.id.a_news_provider.base;

import android.content.ContentValues;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;

import androidx.room.Room;
import androidx.room.testing.MigrationTestHelper;
import androidx.sqlite.db.SupportSQLiteDatabase;
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.IOException;

import m.co.rh.id.a_news_provider.base.provider.component.AppDatabase;
import m.co.rh.id.a_news_provider.base.room.DbMigration;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

@RunWith(AndroidJUnit4.class)
public class DbMigrationTest {
    private static final String TEST_DB = DbMigrationTest.class.getName()
            + "-migration-test";

    private static final long BASE_TIME = 1700000000000L;


    @Rule
    public MigrationTestHelper helper;

    public DbMigrationTest() {
        helper = new MigrationTestHelper(InstrumentationRegistry.getInstrumentation(),
                AppDatabase.class.getCanonicalName(),
                new FrameworkSQLiteOpenHelperFactory());
    }

    @Test
    public void migrateAll() throws IOException {
        // Create earliest version of the database.
        SupportSQLiteDatabase db = helper.createDatabase(TEST_DB, 1);
        db.close();

        // Open latest version of the database. Room will validate the schema
        // once all migrations execute.
        AppDatabase appDb = Room.databaseBuilder(
                InstrumentationRegistry.getInstrumentation().getTargetContext(),
                AppDatabase.class,
                TEST_DB)
                .addMigrations(DbMigration.getAll()).build();
        appDb.getOpenHelper().getWritableDatabase();
        appDb.close();
    }

    // ==================================================================================
    // MIGRATION_8_9: duplicate rss_channel merge + url canonicalization
    // ==================================================================================

    @Test
    public void migrate8to9_mergesLegacyAndCanonicalDuplicate() throws IOException {
        SupportSQLiteDatabase db = helper.createDatabase(TEST_DB, 8);
        // legacy-spelled row (id 1, keeper because it has the lowest id)
        insertRssChannel(db, 1, "Cool Feed", "https://CoolFeed.com/rss/");
        // canonical-spelled duplicate row (id 2, loser)
        insertRssChannel(db, 2, "Cool Feed II", "https://coolfeed.com/rss");
        // channel 1 items: overlapping link (read on the LEGACY item), a favorite, a plain one
        insertRssItem(db, 11, 1, "https://coolfeed.com/post-1", true, false);
        insertRssItem(db, 12, 1, "https://coolfeed.com/post-2", false, true);
        insertRssItem(db, 13, 1, "https://coolfeed.com/post-3", false, false);
        // channel 2 items: overlapping link (unread), and a loser-only favorite
        insertRssItem(db, 14, 2, "https://coolfeed.com/post-1", false, false);
        insertRssItem(db, 15, 2, "https://coolfeed.com/post-4", false, true);
        // notifications: one pointing at the loser channel (id 2), one at the keeper (id 1)
        insertAndroidNotification(db, 101, 1, "group-101", 2);
        insertAndroidNotification(db, 102, 2, "group-102", 1);
        db.close();

        SupportSQLiteDatabase migrated = helper.runMigrationsAndValidate(TEST_DB, 9,
                true, DbMigration.MIGRATION_8_9);

        try {
            // the duplicate channel row is gone, only the keeper remains
            assertEquals(1, readLong(migrated,
                    "SELECT COUNT(id) FROM rss_channel"));
            assertEquals(1, readLong(migrated,
                    "SELECT COUNT(id) FROM rss_channel WHERE id = 1"));
            // keeper keeps its feedName and gets the canonicalized url
            assertEquals("Cool Feed", readString(migrated,
                    "SELECT feed_name FROM rss_channel WHERE id = 1"));
            assertEquals("https://coolfeed.com/rss", readString(migrated,
                    "SELECT url FROM rss_channel WHERE id = 1"));
            // overlapping link: merged into the keeper's item, read state OR-ed, favorite OR-ed
            assertEquals(1, readLong(migrated,
                    "SELECT COUNT(id) FROM rss_item WHERE link = 'https://coolfeed.com/post-1'"));
            assertEquals(11, readLong(migrated,
                    "SELECT id FROM rss_item WHERE link = 'https://coolfeed.com/post-1'"));
            assertEquals(1, readLong(migrated,
                    "SELECT is_read FROM rss_item WHERE id = 11"));
            assertEquals(0, readLong(migrated,
                    "SELECT is_favorite FROM rss_item WHERE id = 11"));
            assertEquals(1, readLong(migrated,
                    "SELECT channel_id FROM rss_item WHERE id = 11"));
            // keeper's favorite item is untouched
            assertEquals(1, readLong(migrated,
                    "SELECT is_favorite FROM rss_item WHERE id = 12"));
            assertEquals(1, readLong(migrated,
                    "SELECT channel_id FROM rss_item WHERE id = 12"));
            // loser-only favorite item survived, re-pointed to the keeper channel
            assertEquals(15, readLong(migrated,
                    "SELECT id FROM rss_item WHERE link = 'https://coolfeed.com/post-4'"));
            assertEquals(1, readLong(migrated,
                    "SELECT channel_id FROM rss_item WHERE id = 15"));
            assertEquals(1, readLong(migrated,
                    "SELECT is_favorite FROM rss_item WHERE id = 15"));
            // total items = union of both channels
            assertEquals(4, readLong(migrated, "SELECT COUNT(id) FROM rss_item"));
            // notification referencing the losing channel is re-pointed to the keeper
            assertEquals(1, readLong(migrated,
                    "SELECT ref_id FROM android_notification WHERE id = 101"));
            // notification referencing the keeper channel is unchanged
            assertEquals(1, readLong(migrated,
                    "SELECT ref_id FROM android_notification WHERE id = 102"));
        } finally {
            migrated.close();
        }
    }

    @Test
    public void migrate8to9_mergesBothCanonicalDuplicatesKeeperIsLowestId() throws IOException {
        SupportSQLiteDatabase db = helper.createDatabase(TEST_DB, 8);
        // two rows stored with the exact same canonical spelling but different feed names
        insertRssChannel(db, 1, "First Feed", "https://a.com/f");
        insertRssChannel(db, 2, "Second Feed", "https://a.com/f");
        insertRssItem(db, 11, 1, "https://a.com/item-1", false, false);
        insertRssItem(db, 12, 2, "https://a.com/item-2", false, false);
        db.close();

        SupportSQLiteDatabase migrated = helper.runMigrationsAndValidate(TEST_DB, 9,
                true, DbMigration.MIGRATION_8_9);

        try {
            assertEquals(1, readLong(migrated, "SELECT COUNT(id) FROM rss_channel"));
            // keeper = lower id, name comes from the keeper
            assertEquals(1, readLong(migrated, "SELECT id FROM rss_channel"));
            assertEquals("First Feed", readString(migrated,
                    "SELECT feed_name FROM rss_channel WHERE id = 1"));
            assertEquals("https://a.com/f", readString(migrated,
                    "SELECT url FROM rss_channel WHERE id = 1"));
            // items of both channels survived under the keeper
            assertEquals(2, readLong(migrated, "SELECT COUNT(id) FROM rss_item"));
            assertEquals(1, readLong(migrated,
                    "SELECT channel_id FROM rss_item WHERE id = 11"));
            assertEquals(1, readLong(migrated,
                    "SELECT channel_id FROM rss_item WHERE id = 12"));
        } finally {
            migrated.close();
        }
    }

    @Test
    public void migrate8to9_nullUrlRowIsNeverGroupedAndStaysUntouched() throws IOException {
        SupportSQLiteDatabase db = helper.createDatabase(TEST_DB, 8);
        // a row without a url plus a duplicate pair - the null-url row must not join
        // any group and must survive untouched
        insertRssChannel(db, 1, "Null Url Feed", null);
        insertRssChannel(db, 2, "Dup Legacy", "https://B.com/rss/");
        insertRssChannel(db, 3, "Dup Canonical", "https://b.com/rss");
        insertRssItem(db, 11, 1, "https://null.com/item-1", true, false);
        insertRssItem(db, 12, 1, null, false, true);
        insertRssItem(db, 13, 2, "https://b.com/item-1", false, false);
        insertRssItem(db, 14, 3, "https://b.com/item-2", false, false);
        db.close();

        SupportSQLiteDatabase migrated = helper.runMigrationsAndValidate(TEST_DB, 9,
                true, DbMigration.MIGRATION_8_9);

        try {
            // null-url channel untouched: still present, url still null
            assertEquals(1, readLong(migrated,
                    "SELECT COUNT(id) FROM rss_channel WHERE id = 1"));
            assertNull(readString(migrated,
                    "SELECT url FROM rss_channel WHERE id = 1"));
            assertEquals("Null Url Feed", readString(migrated,
                    "SELECT feed_name FROM rss_channel WHERE id = 1"));
            // its items untouched, including the null-link one
            assertEquals(1, readLong(migrated,
                    "SELECT channel_id FROM rss_item WHERE id = 11"));
            assertEquals(1, readLong(migrated,
                    "SELECT is_read FROM rss_item WHERE id = 11"));
            assertEquals(1, readLong(migrated,
                    "SELECT channel_id FROM rss_item WHERE id = 12"));
            assertEquals(1, readLong(migrated,
                    "SELECT is_favorite FROM rss_item WHERE id = 12"));
            // the duplicate pair still merged
            assertEquals(2, readLong(migrated, "SELECT COUNT(id) FROM rss_channel"));
            assertEquals(1, readLong(migrated,
                    "SELECT COUNT(id) FROM rss_channel WHERE id = 2"));
            assertEquals("https://b.com/rss", readString(migrated,
                    "SELECT url FROM rss_channel WHERE id = 2"));
            // union of all four seeded items - none of their links overlapped
            assertEquals(4, readLong(migrated, "SELECT COUNT(id) FROM rss_item"));
        } finally {
            migrated.close();
        }
    }

    @Test
    public void migrate8to9_cleanDatabaseOnlyCanonicalizesUrl() throws IOException {
        SupportSQLiteDatabase db = helper.createDatabase(TEST_DB, 8);
        // no duplicates - only a legacy-spelled singleton that must be canonicalized
        insertRssChannel(db, 1, "Clean Feed", "https://X.com/F/");
        insertRssChannel(db, 2, "Already Canonical", "https://ok.com/feed");
        insertRssItem(db, 11, 1, "https://x.com/item-1", true, false);
        insertRssItem(db, 12, 1, "https://x.com/item-2", false, true);
        insertRssItem(db, 13, 2, "https://ok.com/item-1", false, false);
        db.close();

        SupportSQLiteDatabase migrated = helper.runMigrationsAndValidate(TEST_DB, 9,
                true, DbMigration.MIGRATION_8_9);

        try {
            assertEquals(2, readLong(migrated, "SELECT COUNT(id) FROM rss_channel"));
            // legacy spelling self-healed: scheme+host lowercased, trailing slash
            // stripped, path case preserved (UrlNormalizer semantics)
            assertEquals("https://x.com/F", readString(migrated,
                    "SELECT url FROM rss_channel WHERE id = 1"));
            assertEquals("Clean Feed", readString(migrated,
                    "SELECT feed_name FROM rss_channel WHERE id = 1"));
            // already-canonical row unchanged
            assertEquals("https://ok.com/feed", readString(migrated,
                    "SELECT url FROM rss_channel WHERE id = 2"));
            // all items untouched
            assertEquals(3, readLong(migrated, "SELECT COUNT(id) FROM rss_item"));
            assertEquals(1, readLong(migrated,
                    "SELECT channel_id FROM rss_item WHERE id = 11"));
            assertEquals(1, readLong(migrated,
                    "SELECT is_read FROM rss_item WHERE id = 11"));
            assertEquals(1, readLong(migrated,
                    "SELECT is_favorite FROM rss_item WHERE id = 12"));
        } finally {
            migrated.close();
        }
    }

    @Test
    public void migrate8to9_threeRowGroupCollapsesToOne() throws IOException {
        SupportSQLiteDatabase db = helper.createDatabase(TEST_DB, 8);
        // three spellings of the same feed - all normalize to "https://c.com/feed"
        insertRssChannel(db, 1, "Group Feed", "https://c.com/feed");
        insertRssChannel(db, 2, "Group Feed Upper", "HTTPS://C.COM/feed");
        insertRssChannel(db, 3, "Group Feed Slashes", "https://c.com/feed///");
        // a link present in all three rows with different states to exercise the OR-merge
        insertRssItem(db, 11, 1, "https://c.com/shared", false, false);
        insertRssItem(db, 12, 2, "https://c.com/shared", true, false);
        insertRssItem(db, 13, 3, "https://c.com/shared", false, true);
        // loser-only items
        insertRssItem(db, 14, 2, "https://c.com/two", false, false);
        insertRssItem(db, 15, 3, "https://c.com/three", false, false);
        db.close();

        SupportSQLiteDatabase migrated = helper.runMigrationsAndValidate(TEST_DB, 9,
                true, DbMigration.MIGRATION_8_9);

        try {
            assertEquals(1, readLong(migrated, "SELECT COUNT(id) FROM rss_channel"));
            assertEquals(1, readLong(migrated, "SELECT id FROM rss_channel"));
            assertEquals("Group Feed", readString(migrated,
                    "SELECT feed_name FROM rss_channel WHERE id = 1"));
            assertEquals("https://c.com/feed", readString(migrated,
                    "SELECT url FROM rss_channel WHERE id = 1"));
            // shared link collapsed into the keeper's item with states OR-ed together
            assertEquals(1, readLong(migrated,
                    "SELECT COUNT(id) FROM rss_item WHERE link = 'https://c.com/shared'"));
            assertEquals(11, readLong(migrated,
                    "SELECT id FROM rss_item WHERE link = 'https://c.com/shared'"));
            assertEquals(1, readLong(migrated,
                    "SELECT is_read FROM rss_item WHERE id = 11"));
            assertEquals(1, readLong(migrated,
                    "SELECT is_favorite FROM rss_item WHERE id = 11"));
            // loser-only items re-pointed to the keeper
            assertEquals(1, readLong(migrated,
                    "SELECT channel_id FROM rss_item WHERE id = 14"));
            assertEquals(1, readLong(migrated,
                    "SELECT channel_id FROM rss_item WHERE id = 15"));
            // total = one shared + two loser-only items
            assertEquals(3, readLong(migrated, "SELECT COUNT(id) FROM rss_item"));
            assertTrue(readLong(migrated,
                    "SELECT COUNT(id) FROM rss_item WHERE channel_id = 1") == 3);
        } finally {
            migrated.close();
        }
    }

    // ==================================================================================
    // MIGRATION_9_10: rss_channel.is_paused column for the pause/mute feature
    // ==================================================================================

    @Test
    public void migrate9to10_addsIsPausedDefaultingToZero() throws IOException {
        SupportSQLiteDatabase db = helper.createDatabase(TEST_DB, 9);
        // seeded using the exact version-9 rss_channel column list (no is_paused yet)
        insertRssChannel(db, 1, "Pause Candidate", "https://p.com/feed");
        db.close();

        SupportSQLiteDatabase migrated = helper.runMigrationsAndValidate(TEST_DB, 10,
                true, DbMigration.MIGRATION_9_10);

        try {
            // every migrated channel row defaults to not paused
            assertEquals(1, readLong(migrated,
                    "SELECT COUNT(id) FROM rss_channel WHERE id = 1"));
            assertEquals(0, readLong(migrated,
                    "SELECT is_paused FROM rss_channel WHERE id = 1"));
            // the new column is writable: pausing and unpausing round-trips
            migrated.execSQL("UPDATE rss_channel SET is_paused = 1 WHERE id = 1");
            assertEquals(1, readLong(migrated,
                    "SELECT is_paused FROM rss_channel WHERE id = 1"));
            migrated.execSQL("UPDATE rss_channel SET is_paused = 0 WHERE id = 1");
            assertEquals(0, readLong(migrated,
                    "SELECT is_paused FROM rss_channel WHERE id = 1"));
        } finally {
            migrated.close();
        }
    }

    // ==================================================================================
    // MIGRATION_10_11: rss_item.categories column for feed-provided categories
    // ==================================================================================

    @Test
    public void migrate10to11_addsNullableCategoriesColumn() throws IOException {
        SupportSQLiteDatabase db = helper.createDatabase(TEST_DB, 10);
        // seeded using the exact version-10 rss_item column list (no categories yet)
        insertRssChannel(db, 1, "Categorized Feed", "https://cat.com/feed");
        insertRssItem(db, 11, 1, "https://cat.com/post-1", false, false);
        db.close();

        SupportSQLiteDatabase migrated = helper.runMigrationsAndValidate(TEST_DB, 11,
                true, DbMigration.MIGRATION_10_11);

        try {
            // every migrated item row starts out with no categories
            assertNull(readString(migrated,
                    "SELECT categories FROM rss_item WHERE id = 11"));
            // the new column is writable: joined category terms round-trip
            String storedCategories = "Tech" + ((char) 0x1F) + "News";
            migrated.execSQL("UPDATE rss_item SET categories = ? WHERE id = 11",
                    new Object[]{storedCategories});
            assertEquals(storedCategories, readString(migrated,
                    "SELECT categories FROM rss_item WHERE id = 11"));
            // a second row without categories keeps storing null fine
            migrated.execSQL("UPDATE rss_item SET title = 'renamed' WHERE id = 11");
            assertEquals("renamed", readString(migrated,
                    "SELECT title FROM rss_item WHERE id = 11"));
        } finally {
            migrated.close();
        }
    }

    // ==================================================================================
    // MIGRATION_11_12: index_rss_item_link index for cross-feed dedup queries
    // ==================================================================================

    @Test
    public void migrate11to12_createsLinkIndex() throws IOException {
        SupportSQLiteDatabase db = helper.createDatabase(TEST_DB, 11);
        // seeded using the exact version-11 schema: same columns as version 10,
        // no link index yet - duplicate links across channels are legal rows
        insertRssChannel(db, 1, "Feed A", "https://a.com/feed");
        insertRssChannel(db, 2, "Feed B", "https://b.com/feed");
        insertRssItem(db, 11, 1, "https://shared.com/post-1", false, false);
        insertRssItem(db, 12, 2, "https://shared.com/post-1", true, false);
        insertRssItem(db, 13, 2, null, false, false);
        db.close();

        SupportSQLiteDatabase migrated = helper.runMigrationsAndValidate(TEST_DB, 12,
                true, DbMigration.MIGRATION_11_12);

        try {
            // the index exists under Room's default name - runMigrationsAndValidate
            // already verified it matches the exported schema, this names it explicitly
            assertEquals(1, readLong(migrated,
                    "SELECT COUNT(name) FROM sqlite_master " +
                            "WHERE type = 'index' AND name = 'index_rss_item_link'"));
            // the index is on the link column of rss_item
            assertEquals(1, readLong(migrated,
                    "SELECT COUNT(name) FROM sqlite_master " +
                            "WHERE type = 'index' AND name = 'index_rss_item_link' " +
                            "AND tbl_name = 'rss_item'"));
            // the index is non-unique: the duplicate-link rows above still coexist
            assertEquals(2, readLong(migrated,
                    "SELECT COUNT(id) FROM rss_item WHERE link = 'https://shared.com/post-1'"));
            // data survived the migration untouched
            assertEquals(3, readLong(migrated, "SELECT COUNT(id) FROM rss_item"));
            assertEquals(1, readLong(migrated,
                    "SELECT is_read FROM rss_item WHERE id = 12"));
        } finally {
            migrated.close();
        }
    }

    // ==================================================================================
    // MIGRATION_12_13: rss_item.dedup_key column + index for the title-similarity
    // duplicate collapse (issue #45 phase 2)
    // ==================================================================================

    @Test
    public void migrate12to13_addsNullableDedupKeyColumnWithIndex() throws IOException {
        // createDatabase builds the EXACT version-12 schema from the exported
        // 12.json (v11 columns + the link index; no dedup_key yet)
        SupportSQLiteDatabase db = helper.createDatabase(TEST_DB, 12);
        insertRssChannel(db, 1, "Feed A", "https://a.com/feed");
        insertRssChannel(db, 2, "Feed B", "https://b.com/feed");
        insertRssItem(db, 11, 1, "https://shared.com/post-1", false, false);
        insertRssItem(db, 12, 2, "https://shared.com/post-1", true, false);
        insertRssItem(db, 13, 2, null, false, false);
        db.close();

        SupportSQLiteDatabase migrated = helper.runMigrationsAndValidate(TEST_DB, 13,
                true, DbMigration.MIGRATION_12_13);

        try {
            // pre-existing rows keep NULL dedup_key: the key is assigned at sync
            // time only, there is no backfill
            assertNull(readString(migrated,
                    "SELECT dedup_key FROM rss_item WHERE id = 11"));
            assertNull(readString(migrated,
                    "SELECT dedup_key FROM rss_item WHERE id = 12"));
            assertNull(readString(migrated,
                    "SELECT dedup_key FROM rss_item WHERE id = 13"));
            // the index exists under Room's default name - runMigrationsAndValidate
            // already verified it matches the exported 13.json, this names it explicitly
            assertEquals(1, readLong(migrated,
                    "SELECT COUNT(name) FROM sqlite_master " +
                            "WHERE type = 'index' AND name = 'index_rss_item_dedup_key'"));
            assertEquals(1, readLong(migrated,
                    "SELECT COUNT(name) FROM sqlite_master " +
                            "WHERE type = 'index' AND name = 'index_rss_item_dedup_key' " +
                            "AND tbl_name = 'rss_item'"));
            // the new column is writable: cluster keys round-trip
            migrated.execSQL("UPDATE rss_item SET dedup_key = 'story-k' WHERE id = 11");
            assertEquals("story-k", readString(migrated,
                    "SELECT dedup_key FROM rss_item WHERE id = 11"));
            // data survived the migration untouched
            assertEquals(3, readLong(migrated, "SELECT COUNT(id) FROM rss_item"));
            assertEquals(1, readLong(migrated,
                    "SELECT is_read FROM rss_item WHERE id = 12"));
            // the duplicate-link rows above still coexist (non-unique index,
            // non-unique keys by design)
            assertEquals(2, readLong(migrated,
                    "SELECT COUNT(id) FROM rss_item WHERE link = 'https://shared.com/post-1'"));
        } finally {
            migrated.close();
        }
    }

    // ==================================================================================
    // MIGRATION_13_14: article_content table for the in-app article reader cache
    // (issue #28 phase 1)
    // ==================================================================================

    @Test
    public void migrate13to14_createsArticleContentTable() throws IOException {
        SupportSQLiteDatabase db = helper.createDatabase(TEST_DB, 13);
        insertRssChannel(db, 1, "Feed A", "https://a.com/feed");
        insertRssItem(db, 11, 1, "https://a.com/post-1", false, false);
        insertRssItem(db, 12, 1, "https://a.com/post-2", true, false);
        db.close();

        // runMigrationsAndValidate already checks the migrated schema against
        // the exported 14.json (which the Room compiler regenerates on build),
        // so a matching table shape is a precondition of reaching these asserts
        SupportSQLiteDatabase migrated = helper.runMigrationsAndValidate(TEST_DB, 14,
                true, DbMigration.MIGRATION_13_14);

        try {
            // the brand-new table starts empty; existing data is untouched
            assertEquals(0, readLong(migrated,
                    "SELECT COUNT(link) FROM article_content"));
            assertEquals(2, readLong(migrated, "SELECT COUNT(id) FROM rss_item"));
            assertEquals(1, readLong(migrated,
                    "SELECT is_read FROM rss_item WHERE id = 12"));
            // content rows round-trip through the new table
            migrated.execSQL("INSERT INTO article_content " +
                            "(link, content, fetched_date_time) VALUES (?, ?, ?)",
                    new Object[]{"https://a.com/post-1", "<p>full text</p>", BASE_TIME});
            assertEquals("<p>full text</p>", readString(migrated,
                    "SELECT content FROM article_content WHERE link = 'https://a.com/post-1'"));
            assertEquals(BASE_TIME, readLong(migrated,
                    "SELECT fetched_date_time FROM article_content WHERE link = 'https://a.com/post-1'"));
            // the link is the primary key: a REPLACE insert upserts by link,
            // mirroring the DAO's OnConflictStrategy.REPLACE
            migrated.execSQL("INSERT OR REPLACE INTO article_content " +
                            "(link, content, fetched_date_time) VALUES (?, ?, ?)",
                    new Object[]{"https://a.com/post-1", "<p>refreshed</p>", BASE_TIME + 1});
            assertEquals(1, readLong(migrated,
                    "SELECT COUNT(link) FROM article_content"));
            assertEquals("<p>refreshed</p>", readString(migrated,
                    "SELECT content FROM article_content WHERE link = 'https://a.com/post-1'"));
        } finally {
            migrated.close();
        }
    }

    // ==================================================================================
    // MIGRATION_14_15: rss_item.media_audio column for podcast audio playback
    // (issue #69 phase 1)
    // ==================================================================================

    @Test
    public void migrate14to15_addsNullableMediaAudioColumn() throws IOException {
        // createDatabase builds the EXACT version-14 schema from the exported
        // 14.json (no media_audio yet)
        SupportSQLiteDatabase db = helper.createDatabase(TEST_DB, 14);
        insertRssChannel(db, 1, "Podcast Feed", "https://pod.com/feed");
        insertRssItem(db, 11, 1, "https://pod.com/episode-1", false, false);
        insertRssItem(db, 12, 1, "https://pod.com/episode-2", true, false);
        db.close();

        SupportSQLiteDatabase migrated = helper.runMigrationsAndValidate(TEST_DB, 15,
                true, DbMigration.MIGRATION_14_15);

        try {
            // every migrated item row starts out with no audio: the URL arrives
            // with the channel's next feed sync, there is no backfill
            assertNull(readString(migrated,
                    "SELECT media_audio FROM rss_item WHERE id = 11"));
            assertNull(readString(migrated,
                    "SELECT media_audio FROM rss_item WHERE id = 12"));
            // the new column is writable: an audio enclosure URL round-trips
            migrated.execSQL("UPDATE rss_item SET media_audio = ? WHERE id = 11",
                    new Object[]{"https://pod.com/episode-1.mp3"});
            assertEquals("https://pod.com/episode-1.mp3", readString(migrated,
                    "SELECT media_audio FROM rss_item WHERE id = 11"));
            // a second row without audio keeps storing null fine
            migrated.execSQL("UPDATE rss_item SET title = 'renamed' WHERE id = 12");
            assertEquals("renamed", readString(migrated,
                    "SELECT title FROM rss_item WHERE id = 12"));
            // pre-existing data survived the migration untouched
            assertEquals(2, readLong(migrated, "SELECT COUNT(id) FROM rss_item"));
            assertEquals(1, readLong(migrated,
                    "SELECT is_read FROM rss_item WHERE id = 12"));
        } finally {
            migrated.close();
        }
    }

    // ==================================================================================
    // MIGRATION_15_16: rss_channel per-feed sync-health columns for the sync
    // backoff and the feed-health dashboard (issue #50)
    // ==================================================================================

    @Test
    public void migrate15to16_addsSyncHealthColumnsDefaultedAndNullable() throws IOException {
        // createDatabase builds the EXACT version-15 schema from the exported
        // 15.json (no sync-health columns yet)
        SupportSQLiteDatabase db = helper.createDatabase(TEST_DB, 15);
        insertRssChannel(db, 1, "Flaky Feed", "https://flaky.com/feed");
        insertRssChannel(db, 2, "Healthy Feed", "https://healthy.com/feed");
        insertRssItem(db, 11, 1, "https://flaky.com/post-1", false, false);
        db.close();

        SupportSQLiteDatabase migrated = helper.runMigrationsAndValidate(TEST_DB, 16,
                true, DbMigration.MIGRATION_15_16);

        try {
            // every migrated channel starts healthy: the failure counter is
            // defaulted to 0, the observability columns have never seen an
            // attempt (NULL - no backfill by convention)
            assertEquals(0, readLong(migrated,
                    "SELECT consecutive_failures FROM rss_channel WHERE id = 1"));
            assertNull(readString(migrated,
                    "SELECT last_http_status FROM rss_channel WHERE id = 1"));
            assertNull(readString(migrated,
                    "SELECT last_sync_attempt_date_time FROM rss_channel WHERE id = 1"));
            assertNull(readString(migrated,
                    "SELECT last_error FROM rss_channel WHERE id = 1"));
            // old data survived the migration untouched
            assertEquals("Flaky Feed", readString(migrated,
                    "SELECT feed_name FROM rss_channel WHERE id = 1"));
            assertEquals("https://flaky.com/feed", readString(migrated,
                    "SELECT url FROM rss_channel WHERE id = 1"));
            assertEquals(0, readLong(migrated,
                    "SELECT is_paused FROM rss_channel WHERE id = 1"));
            assertEquals(1, readLong(migrated, "SELECT COUNT(id) FROM rss_item"));
            assertEquals(0, readLong(migrated,
                    "SELECT is_read FROM rss_item WHERE id = 11"));
            // the new columns are writable: a failure record round-trips,
            // including a non-null HTTP status and the attempt stamp
            migrated.execSQL("UPDATE rss_channel SET consecutive_failures = 3, " +
                    "last_http_status = 503, last_error = ?, " +
                    "last_sync_attempt_date_time = ? WHERE id = 1",
                    new Object[]{"HTTP 503: service unavailable", BASE_TIME});
            assertEquals(3, readLong(migrated,
                    "SELECT consecutive_failures FROM rss_channel WHERE id = 1"));
            assertEquals(503, readLong(migrated,
                    "SELECT last_http_status FROM rss_channel WHERE id = 1"));
            assertEquals("HTTP 503: service unavailable", readString(migrated,
                    "SELECT last_error FROM rss_channel WHERE id = 1"));
            assertEquals(BASE_TIME, readLong(migrated,
                    "SELECT last_sync_attempt_date_time FROM rss_channel WHERE id = 1"));
            // a failure without an HTTP status (timeout/network/parse error)
            // stores a null status fine
            migrated.execSQL("UPDATE rss_channel SET last_http_status = NULL, " +
                    "last_error = ? WHERE id = 2", new Object[]{"timeout"});
            assertNull(readString(migrated,
                    "SELECT last_http_status FROM rss_channel WHERE id = 2"));
            assertEquals("timeout", readString(migrated,
                    "SELECT last_error FROM rss_channel WHERE id = 2"));
            // reset on success: the failure state clears back to the defaults
            migrated.execSQL("UPDATE rss_channel SET consecutive_failures = 0, " +
                    "last_http_status = NULL, last_error = NULL WHERE id = 1");
            assertEquals(0, readLong(migrated,
                    "SELECT consecutive_failures FROM rss_channel WHERE id = 1"));
            assertNull(readString(migrated,
                    "SELECT last_http_status FROM rss_channel WHERE id = 1"));
            assertNull(readString(migrated,
                    "SELECT last_error FROM rss_channel WHERE id = 1"));
        } finally {
            migrated.close();
        }
    }

    // ==================================================================================
    // MIGRATION_16_17: article_translation table for the offline translation
    // cache (issue #72)
    // ==================================================================================

    @Test
    public void migrate16to17_createsArticleTranslationTable() throws IOException {
        // createDatabase builds the EXACT version-16 schema from the exported
        // 16.json (no article_translation yet)
        SupportSQLiteDatabase db = helper.createDatabase(TEST_DB, 16);
        insertRssChannel(db, 1, "Feed A", "https://a.com/feed");
        insertRssItem(db, 11, 1, "https://a.com/post-1", false, false);
        insertRssItem(db, 12, 1, "https://a.com/post-2", true, false);
        db.close();

        // runMigrationsAndValidate already checks the migrated schema against
        // the exported 17.json (which the Room compiler regenerates on build),
        // so a matching table shape is a precondition of reaching these asserts
        SupportSQLiteDatabase migrated = helper.runMigrationsAndValidate(TEST_DB, 17,
                true, DbMigration.MIGRATION_16_17);

        try {
            // the brand-new table starts empty; existing data is untouched
            assertEquals(0, readLong(migrated,
                    "SELECT COUNT(link) FROM article_translation"));
            assertEquals(2, readLong(migrated, "SELECT COUNT(id) FROM rss_item"));
            assertEquals(1, readLong(migrated,
                    "SELECT is_read FROM rss_item WHERE id = 12"));
            // translation rows round-trip through the new table
            migrated.execSQL("INSERT INTO article_translation " +
                            "(link, target_language, translated_text, created_at) " +
                            "VALUES (?, ?, ?, ?)",
                    new Object[]{"https://a.com/post-1", "de", "Hallo Welt", BASE_TIME});
            assertEquals("Hallo Welt", readString(migrated,
                    "SELECT translated_text FROM article_translation " +
                            "WHERE link = 'https://a.com/post-1'"));
            assertEquals(BASE_TIME, readLong(migrated,
                    "SELECT created_at FROM article_translation " +
                            "WHERE link = 'https://a.com/post-1'"));
            // the link is the primary key: a REPLACE insert upserts by link,
            // mirroring the DAO's OnConflictStrategy.REPLACE (one row = latest
            // translation per link)
            migrated.execSQL("INSERT OR REPLACE INTO article_translation " +
                            "(link, target_language, translated_text, created_at) " +
                            "VALUES (?, ?, ?, ?)",
                    new Object[]{"https://a.com/post-1", "de", "Hallo neue Welt", BASE_TIME + 1});
            assertEquals(1, readLong(migrated,
                    "SELECT COUNT(link) FROM article_translation"));
            assertEquals("Hallo neue Welt", readString(migrated,
                    "SELECT translated_text FROM article_translation " +
                            "WHERE link = 'https://a.com/post-1'"));
        } finally {
            migrated.close();
        }
    }

    // ==================================================================================
    // MIGRATION_17_18: rss_channel.notify_enabled column for the per-feed notify
    // opt-out (issue #52)
    // ==================================================================================

    @Test
    public void migrate17to18_addsNotifyEnabledDefaultingToOne() throws IOException {
        // createDatabase builds the EXACT version-17 schema from the exported
        // 17.json (no notify_enabled yet)
        SupportSQLiteDatabase db = helper.createDatabase(TEST_DB, 17);
        // seeded using the version-17 rss_channel columns; the post-15 columns
        // (is_paused, consecutive_failures, ...) all carry defaults or are nullable
        insertRssChannel(db, 1, "Quiet Feed", "https://q.com/feed");
        db.close();

        SupportSQLiteDatabase migrated = helper.runMigrationsAndValidate(TEST_DB, 18,
                true, DbMigration.MIGRATION_17_18);

        try {
            // every migrated channel row defaults to notifications enabled
            assertEquals(1, readLong(migrated,
                    "SELECT COUNT(id) FROM rss_channel WHERE id = 1"));
            assertEquals(1, readLong(migrated,
                    "SELECT notify_enabled FROM rss_channel WHERE id = 1"));
            // old data survived the migration untouched
            assertEquals("Quiet Feed", readString(migrated,
                    "SELECT feed_name FROM rss_channel WHERE id = 1"));
            assertEquals("https://q.com/feed", readString(migrated,
                    "SELECT url FROM rss_channel WHERE id = 1"));
            assertEquals(0, readLong(migrated,
                    "SELECT is_paused FROM rss_channel WHERE id = 1"));
            // the new column is writable: opting out and back in round-trips
            migrated.execSQL("UPDATE rss_channel SET notify_enabled = 0 WHERE id = 1");
            assertEquals(0, readLong(migrated,
                    "SELECT notify_enabled FROM rss_channel WHERE id = 1"));
            migrated.execSQL("UPDATE rss_channel SET notify_enabled = 1 WHERE id = 1");
            assertEquals(1, readLong(migrated,
                    "SELECT notify_enabled FROM rss_channel WHERE id = 1"));
        } finally {
            migrated.close();
        }
    }

    // ==================================================================================
    // helpers: seed rows using the exact version-8 schema, read values after migration
    // ==================================================================================

    private void insertRssChannel(SupportSQLiteDatabase db, long id, String feedName,
                                  String url) {
        ContentValues values = new ContentValues();
        values.put("id", id);
        values.put("feed_name", feedName);
        if (url == null) {
            values.putNull("url");
        } else {
            values.put("url", url);
        }
        values.put("title", "Title " + id);
        values.put("link", "https://channel-" + id + ".example");
        values.put("description", "Description " + id);
        values.putNull("image_url");
        values.put("created_date_time", BASE_TIME + id);
        values.put("updated_date_time", BASE_TIME + id);
        assertEquals(id, db.insert("rss_channel", SQLiteDatabase.CONFLICT_FAIL, values));
    }

    private void insertRssItem(SupportSQLiteDatabase db, long id, long channelId,
                               String link, boolean isRead, boolean isFavorite) {
        ContentValues values = new ContentValues();
        values.put("id", id);
        values.put("channel_id", channelId);
        values.put("title", "Item " + id);
        if (link == null) {
            values.putNull("link");
        } else {
            values.put("link", link);
        }
        values.put("description", "Description " + id);
        values.put("pub_date", BASE_TIME + id);
        values.putNull("media_image");
        values.putNull("media_video");
        values.put("is_read", isRead ? 1 : 0);
        values.put("is_favorite", isFavorite ? 1 : 0);
        values.put("created_date_time", BASE_TIME + id);
        values.put("updated_date_time", BASE_TIME + id);
        assertEquals(id, db.insert("rss_item", SQLiteDatabase.CONFLICT_FAIL, values));
    }

    private void insertAndroidNotification(SupportSQLiteDatabase db, long id, int requestId,
                                           String groupKey, long refId) {
        ContentValues values = new ContentValues();
        values.put("id", id);
        values.put("request_id", requestId);
        values.put("group_key", groupKey);
        values.put("ref_id", refId);
        assertEquals(id, db.insert("android_notification",
                SQLiteDatabase.CONFLICT_FAIL, values));
    }

    private long readLong(SupportSQLiteDatabase db, String sql) {
        Cursor cursor = db.query(sql);
        try {
            assertTrue("expected a row for: " + sql, cursor.moveToFirst());
            return cursor.getLong(0);
        } finally {
            cursor.close();
        }
    }

    private String readString(SupportSQLiteDatabase db, String sql) {
        Cursor cursor = db.query(sql);
        try {
            assertTrue("expected a row for: " + sql, cursor.moveToFirst());
            return cursor.isNull(0) ? null : cursor.getString(0);
        } finally {
            cursor.close();
        }
    }
}
