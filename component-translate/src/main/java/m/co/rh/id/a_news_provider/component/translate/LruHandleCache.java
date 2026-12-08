package m.co.rh.id.a_news_provider.component.translate;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.LongSupplier;

/**
 * Thread-safe LRU cache for open native {@link ModelHandle}s (audit P2-1):
 * bounded at {@code maxEntries} (a constructor parameter; the engine passes
 * {@link BergamotTranslationEngine#MAX_OPEN_MODELS}); on overflow the
 * LEAST-RECENTLY-USED entry (last used, not last inserted) is evicted and
 * closed. A hit refreshes the entry's recency; a handle closed elsewhere is
 * treated as absent.
 * <p>
 * Package-private: an engine-internal detail, extracted so the eviction
 * policy is unit-testable on the JVM (the real close path touches the
 * native library, so the closer is injected — as is the clock, since
 * wall-clock millis can tie within one millisecond).
 */
final class LruHandleCache {

    /** Historical (audit P2-1) default cap, preserved for constructors
     * without an explicit cap; the engine deliberately overrides it with
     * {@link BergamotTranslationEngine#MAX_OPEN_MODELS}. */
    static final int DEFAULT_MAX_ENTRIES = 2;

    private final int mMaxEntries;
    private final Consumer<ModelHandle> mCloser;
    private final LongSupplier mClock;
    private final Object mLock = new Object();
    private final Map<String, ModelHandle> mHandles = new HashMap<>();
    private final Map<String, Long> mLastUsedMillis = new HashMap<>();

    LruHandleCache(Consumer<ModelHandle> closer) {
        this(closer, System::currentTimeMillis);
    }

    LruHandleCache(Consumer<ModelHandle> closer, LongSupplier clock) {
        this(DEFAULT_MAX_ENTRIES, closer, clock);
    }

    LruHandleCache(int maxEntries, Consumer<ModelHandle> closer) {
        this(maxEntries, closer, System::currentTimeMillis);
    }

    LruHandleCache(int maxEntries, Consumer<ModelHandle> closer, LongSupplier clock) {
        mMaxEntries = Math.max(1, maxEntries);
        mCloser = closer;
        mClock = clock;
    }

    private long now() {
        return mClock.getAsLong();
    }

    /**
     * Returns the live handle for {@code key}, refreshing its recency; null
     * when absent or closed elsewhere (the dead entry is dropped).
     */
    ModelHandle get(String key) {
        synchronized (mLock) {
            ModelHandle handle = mHandles.get(key);
            if (handle == null) {
                return null;
            }
            if (handle.isClosed()) {
                // closeAll() raced a pending translate — drop the dead handle
                mHandles.remove(key);
                mLastUsedMillis.remove(key);
                return null;
            }
            mLastUsedMillis.put(key, now());
            return handle;
        }
    }

    /**
     * Inserts {@code handle} under {@code key}, closing least-recently-used
     * entries until the cache fits within {@code maxEntries} (the incoming
     * key is inserted AFTER the eviction pass, so it never evicts itself).
     */
    void put(String key, ModelHandle handle) {
        List<ModelHandle> evicted = new ArrayList<>();
        synchronized (mLock) {
            while (mHandles.size() >= mMaxEntries) {
                String lruKey = null;
                long oldestMillis = Long.MAX_VALUE;
                for (Map.Entry<String, Long> entry : mLastUsedMillis.entrySet()) {
                    if (entry.getValue() < oldestMillis) {
                        oldestMillis = entry.getValue();
                        lruKey = entry.getKey();
                    }
                }
                if (lruKey == null) {
                    break;
                }
                ModelHandle removed = mHandles.remove(lruKey);
                mLastUsedMillis.remove(lruKey);
                if (removed != null) {
                    evicted.add(removed);
                }
            }
            mHandles.put(key, handle);
            mLastUsedMillis.put(key, now());
        }
        // close OUTSIDE the lock: close() joins the native-side translation
        // serialization and must not block cache readers longer than needed
        for (ModelHandle closed : evicted) {
            mCloser.accept(closed);
        }
    }

    /**
     * Closes every cached handle and clears the cache. Safe to call
     * multiple times; returns the closed handles (the engine reopens
     * transparently on next use).
     */
    void closeAll() {
        List<ModelHandle> closed;
        synchronized (mLock) {
            closed = new ArrayList<>(mHandles.values());
            mHandles.clear();
            mLastUsedMillis.clear();
        }
        for (ModelHandle handle : closed) {
            mCloser.accept(handle);
        }
    }

    int size() {
        synchronized (mLock) {
            return mHandles.size();
        }
    }
}
