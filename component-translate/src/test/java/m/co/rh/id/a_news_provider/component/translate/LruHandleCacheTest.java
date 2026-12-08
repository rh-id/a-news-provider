package m.co.rh.id.a_news_provider.component.translate;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

/**
 * JVM unit tests for the {@link LruHandleCache} eviction policy behind the
 * engine's cap (audit P2-1: {@link BergamotTranslationEngine#MAX_OPEN_MODELS},
 * currently 3; the cache itself defaults to
 * {@link LruHandleCache#DEFAULT_MAX_ENTRIES}). The max-handles cap is a
 * constructor parameter, so every test pins an explicit cap. The cache never
 * touches the native library itself — the closer is injected, and the
 * package-private {@link ModelHandle} constructor accepts arbitrary handle
 * longs, so the eviction order can be asserted without a device.
 */
public class LruHandleCacheTest {

    /** Records every closed handle; never calls the real (native) close. */
    private static final class RecordingCloser
            implements java.util.function.Consumer<ModelHandle> {
        final List<ModelHandle> closed = new ArrayList<>();

        @Override
        public void accept(ModelHandle handle) {
            closed.add(handle);
        }
    }

    /**
     * Deterministic wall clock: every read advances by one tick, so LRU
     * order equals access order (wall-clock millis could tie).
     */
    private static final class TickClock implements java.util.function.LongSupplier {
        long tick = 0;

        @Override
        public long getAsLong() {
            return ++tick;
        }
    }

    private static ModelHandle handle(String pairKey) {
        // package-private ctor, same package: no native library involved
        return new ModelHandle(1L, pairKey, "base-memory");
    }

    private static LruHandleCache cache(int maxEntries, RecordingCloser closer,
                                        TickClock clock) {
        return new LruHandleCache(maxEntries, closer, clock);
    }

    @Test
    public void putBeyondCap_evictsLeastRecentlyUsed() {
        RecordingCloser closer = new RecordingCloser();
        TickClock clock = new TickClock();
        LruHandleCache cache = cache(2, closer, clock);

        cache.put("en-de|base-memory", handle("en-de"));
        cache.put("en-fr|base-memory", handle("en-fr"));
        cache.put("en-et|base-memory", handle("en-et"));

        assertEquals(2, cache.size());
        assertEquals("the oldest INSERTED handle (never re-used) is evicted",
                1, closer.closed.size());
        assertEquals("en-de", closer.closed.get(0).getPairKey());
        assertNull("en-de|base-memory", cache.get("en-de|base-memory"));
        assertNotNull(cache.get("en-fr|base-memory"));
        assertNotNull(cache.get("en-et|base-memory"));
    }

    @Test
    public void getRefreshesRecency_soOtherEntryIsEvicted() {
        RecordingCloser closer = new RecordingCloser();
        TickClock clock = new TickClock();
        LruHandleCache cache = cache(2, closer, clock);

        cache.put("en-de|base-memory", handle("en-de"));
        cache.put("en-fr|base-memory", handle("en-fr"));
        // USE the first handle: it becomes the most recently used
        assertNotNull(cache.get("en-de|base-memory"));
        cache.put("en-et|base-memory", handle("en-et"));

        assertEquals(2, cache.size());
        assertEquals("en-fr", closer.closed.get(0).getPairKey());
        assertNotNull("the touched handle survives", cache.get("en-de|base-memory"));
        assertNotNull(cache.get("en-et|base-memory"));
    }

    // NOTE: the "handle closed elsewhere is treated as absent" branch is
    // covered by the device suite — ModelHandle.close() needs the native
    // library and cannot run on the JVM.

    @Test
    public void closeAll_closesAndClears() {
        RecordingCloser closer = new RecordingCloser();
        TickClock clock = new TickClock();
        LruHandleCache cache = cache(2, closer, clock);
        cache.put("en-de|base-memory", handle("en-de"));
        cache.put("en-fr|base-memory", handle("en-fr"));

        cache.closeAll();

        assertEquals(0, cache.size());
        assertEquals(2, closer.closed.size());
        assertNull(cache.get("en-de|base-memory"));
        assertNull(cache.get("en-fr|base-memory"));
    }

    @Test
    public void capBelowOne_isClampedToOne() {
        RecordingCloser closer = new RecordingCloser();
        TickClock clock = new TickClock();
        LruHandleCache cache = cache(0, closer, clock);
        cache.put("en-de|base-memory", handle("en-de"));
        cache.put("en-fr|base-memory", handle("en-fr"));
        assertEquals("cap clamps to 1: only the newest handle is held",
                1, cache.size());
        assertTrue(closer.closed.size() >= 1);
        assertNotNull(cache.get("en-fr|base-memory"));
    }

    @Test
    public void parameterizedCap_threeEntriesFit_fourthEvictsLru() {
        // the engine raises the cap to MAX_OPEN_MODELS (3): verify a
        // constructor-built cache with a DIFFERENT cap holds three handles
        // without eviction and evicts the least-recently-USED one on the 4th
        RecordingCloser closer = new RecordingCloser();
        TickClock clock = new TickClock();
        LruHandleCache cache = cache(3, closer, clock);

        cache.put("en-de|base-memory", handle("en-de"));
        cache.put("en-fr|base-memory", handle("en-fr"));
        cache.put("en-et|base-memory", handle("en-et"));
        assertEquals("cap 3 holds three handles without eviction",
                3, cache.size());
        assertEquals("nothing evicted within the cap", 0, closer.closed.size());

        // touch en-de so en-fr becomes the least-recently-used
        assertNotNull(cache.get("en-de|base-memory"));
        cache.put("en-es|base-memory", handle("en-es"));

        assertEquals(3, cache.size());
        assertEquals("the untouched middle handle is evicted",
                1, closer.closed.size());
        assertEquals("en-fr", closer.closed.get(0).getPairKey());
        assertNotNull("the touched handle survives", cache.get("en-de|base-memory"));
        assertNotNull(cache.get("en-et|base-memory"));
        assertNotNull(cache.get("en-es|base-memory"));
    }

    @Test
    public void convenienceCtor_usesDefaultCapOfTwo() {
        RecordingCloser closer = new RecordingCloser();
        TickClock clock = new TickClock();
        LruHandleCache cache = new LruHandleCache(closer, clock);

        cache.put("en-de|base-memory", handle("en-de"));
        cache.put("en-fr|base-memory", handle("en-fr"));
        cache.put("en-et|base-memory", handle("en-et"));

        assertEquals("the no-cap ctor applies DEFAULT_MAX_ENTRIES (2)",
                2, cache.size());
        assertEquals(1, closer.closed.size());
        assertEquals("en-de", closer.closed.get(0).getPairKey());
    }
}
