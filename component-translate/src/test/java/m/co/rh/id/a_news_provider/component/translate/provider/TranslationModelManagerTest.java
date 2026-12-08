package m.co.rh.id.a_news_provider.component.translate.provider;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.io.ByteArrayOutputStream;
import java.io.Closeable;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.zip.GZIPOutputStream;

import m.co.rh.id.a_news_provider.component.translate.model.BergamotModelRegistry;
import m.co.rh.id.a_news_provider.component.translate.model.ModelFile;
import m.co.rh.id.a_news_provider.component.translate.model.ModelVariant;
import m.co.rh.id.alogger.ILogger;

/**
 * JVM unit tests for {@link TranslationModelManager}'s download core
 * (audit P2-6), driven against a local {@link com.sun.net.httpserver.HttpServer}
 * fixture so the HttpURLConnection path is real. The native-library gate of
 * {@link TranslationModelManager#obtainModelSync(String, String)} is
 * JVM-hostile (no bergamot .so on the JVM), so the tests drive the
 * package-private file-preparation seam directly; the full orchestration is
 * covered on-device.
 * <p>
 * Covered: gunzip success → files + config.yml written; sha256 mismatch →
 * error, partial removed, NO config; metered network with missing files →
 * {@link UnmeteredNetworkRequiredException} and no download; fully cached +
 * hash-verified files → config written even on a "metered" network (the
 * offline promise, audit P1-2).
 */
public class TranslationModelManagerTest {

    private static final String MODEL_GZ_PATH = "models/xx/model.bin.gz";
    private static final String LEX_GZ_PATH = "models/xx/lex.bin.gz";
    private static final String VOCAB_GZ_PATH = "models/xx/vocab.bin.gz";

    private MiniHttpServer mServer;
    private File mTempRoot;
    private TranslationModelManager mManager;

    /** Hand-written no-op logger (no Mockito in :component-translate tests). */
    private static final class NoopLogger implements ILogger {
        @Override public void setLogLevel(int i) {
        }
        @Override public void v(String tag, String message) {
        }
        @Override public void v(String tag, String message, Throwable throwable) {
        }
        @Override public void d(String tag, String message) {
        }
        @Override public void d(String tag, String message, Throwable throwable) {
        }
        @Override public void i(String tag, String message) {
        }
        @Override public void i(String tag, String message, Throwable throwable) {
        }
        @Override public void w(String tag, String message) {
        }
        @Override public void w(String tag, String message, Throwable throwable) {
        }
        @Override public void e(String tag, String message) {
        }
        @Override public void e(String tag, String message, Throwable throwable) {
        }
    }

    @Before
    public void setUp() throws Exception {
        mTempRoot = Files.createTempDirectory("tmm-test").toFile();
        mServer = new MiniHttpServer();
        mServer.start();
    }

    @After
    public void tearDown() throws Exception {
        if (mServer != null) {
            mServer.close();
        }
        deleteRecursively(mTempRoot);
    }

    /** Serves one gzip payload for every request to the registry paths. */
    private void serve(byte[] gzippedPayload) {
        mServer.serve(gzippedPayload);
    }

    /**
     * Minimal HTTP/1.1 fixture (no external dependency, matching the
     * module's hand-written-stubs convention): responds 200 + the fixed
     * payload to every request on any path and closes the connection.
     * Enough for HttpURLConnection GETs; nothing else.
     */
    private static final class MiniHttpServer implements Closeable {
        private ServerSocket mServerSocket;
        private Thread mAcceptThread;
        private ExecutorService mConnectionPool = Executors.newCachedThreadPool();
        private final AtomicInteger mRequests = new AtomicInteger();
        private volatile byte[] mPayload = new byte[0];

        void start() throws IOException {
            mServerSocket = new ServerSocket(0);
            mAcceptThread = new Thread(() -> {
                while (!mServerSocket.isClosed()) {
                    try {
                        Socket socket = mServerSocket.accept();
                        mConnectionPool.execute(() -> handle(socket));
                    } catch (IOException e) {
                        return; // closed
                    }
                }
            }, "MiniHttpServer-accept");
            mAcceptThread.setDaemon(true);
            mAcceptThread.start();
        }

        int getPort() {
            return mServerSocket.getLocalPort();
        }

        int getRequestCount() {
            return mRequests.get();
        }

        void serve(byte[] payload) {
            mPayload = payload;
        }

        private void handle(Socket socket) {
            try (Socket s = socket) {
                // drain the request head (headers end at a blank line)
                InputStream input = s.getInputStream();
                StringBuilder head = new StringBuilder();
                int c;
                while ((c = input.read()) >= 0) {
                    head.append((char) c);
                    if (head.length() >= 4 && head.substring(head.length() - 4)
                            .equals("\r\n\r\n")) {
                        break;
                    }
                }
                mRequests.incrementAndGet();
                byte[] payload = mPayload;
                OutputStream output = s.getOutputStream();
                output.write(("HTTP/1.1 200 OK\r\n"
                        + "Content-Type: application/octet-stream\r\n"
                        + "Content-Length: " + payload.length + "\r\n"
                        + "Connection: close\r\n"
                        + "\r\n").getBytes(StandardCharsets.US_ASCII));
                output.write(payload);
                output.flush();
            } catch (IOException ignored) {
                // client gave up - irrelevant for the fixture
            }
        }

        @Override
        public void close() throws IOException {
            mServerSocket.close();
            mConnectionPool.shutdownNow();
        }
    }

    private BergamotModelRegistry mRegistry;

    private void buildManager(boolean unmetered, String modelHash) {
        // one real gzipped payload serves all three files of the fake pair
        mRegistry = BergamotModelRegistry.fromJson(registryJson(modelHash));
        mManager = new TranslationModelManager(
                mRegistry,
                Executors.newSingleThreadExecutor(),
                new NoopLogger(),
                mTempRoot,
                () -> unmetered);
    }

    private String registryJson(String modelHash) {
        String hashLine = modelHash == null ? "" : (",\"uncompressedHash\":\"" + modelHash + "\"");
        return "{"
                + "\"generated\":\"test\","
                + "\"baseUrl\":\"http://localhost:" + mServer.getPort() + "/\","
                + "\"models\":{"
                + "\"en-de\":[{"
                + "  \"architecture\":\"base-memory\","
                + "  \"releaseStatus\":\"Release\","
                + "  \"files\":{"
                + "    \"model\":{\"path\":\"" + MODEL_GZ_PATH + "\",\"uncompressedSize\":11"
                + hashLine + "},"
                + "    \"lexicalShortlist\":{\"path\":\"" + LEX_GZ_PATH + "\"},"
                + "    \"vocab\":{\"path\":\"" + VOCAB_GZ_PATH + "\"}"
                + "  }"
                + "}]"
                + "}}";
    }

    private ModelVariant variant() {
        return mRegistry.getVariants("en-de").get(0);
    }

    private File modelDir() {
        return new File(mTempRoot, "en-de" + File.separator + "base-memory");
    }

    private static byte[] gzip(String content) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (GZIPOutputStream gzip = new GZIPOutputStream(bytes)) {
            gzip.write(content.getBytes(StandardCharsets.UTF_8));
        }
        return bytes.toByteArray();
    }

    private static void deleteRecursively(File file) {
        File[] children = file.listFiles();
        if (children != null) {
            for (File child : children) {
                deleteRecursively(child);
            }
        }
        //noinspection ResultOfMethodCallIgnored
        file.delete();
    }

    @Test
    public void gunzipSuccess_writesFilesAndConfig() throws Exception {
        String content = "hello world";
        serve(gzip(content));
        buildManager(true, shaHexOf(content));
        ModelVariant variant = variant();
        File dir = modelDir();
        assertTrue(dir.mkdirs() || dir.isDirectory());

        mManager.ensureModelFiles("en-de", "base-memory", variant, dir);
        File config = mManager.writeConfig("en-de", "base-memory", variant, dir);

        assertTrue("model file extracted on disk",
                new File(dir, "model.bin").isFile());
        assertEquals("gunzipped content matches",
                content, new String(Files.readAllBytes(new File(dir, "model.bin").toPath()),
                        StandardCharsets.UTF_8));
        assertNotNull(config);
        assertTrue(config.isFile());
        String yaml = new String(Files.readAllBytes(config.toPath()), StandardCharsets.UTF_8);
        assertTrue("config references the model file",
                yaml.contains("model.bin"));
        assertTrue("config references the vocab file",
                yaml.contains("vocab.bin"));
        assertTrue("config references the shortlist file",
                yaml.contains("lex.bin"));
    }

    @Test
    public void sha256Mismatch_throwsAndWritesNoConfig() throws Exception {
        serve(gzip("corrupted payload"));
        buildManager(true, shaHexOf("expected content"));
        ModelVariant variant = variant();
        File dir = modelDir();
        assertTrue(dir.mkdirs() || dir.isDirectory());

        try {
            mManager.ensureModelFiles("en-de", "base-memory", variant, dir);
            fail("expected IOException for the hash mismatch");
        } catch (IOException expected) {
            // ignored
        }
        assertFalse("no config must exist when verification fails",
                new File(dir, "config.yml").exists());
        assertFalse("the mismatched content must not land on the final path",
                new File(dir, "model.bin").exists());
    }

    @Test
    public void meteredNetwork_withMissingFiles_refusesAndDownloadsNothing() throws Exception {
        serve(gzip("hello world"));
        buildManager(false, shaHexOf("hello world"));
        ModelVariant variant = variant();
        File dir = modelDir();

        try {
            mManager.ensureModelFiles("en-de", "base-memory", variant, dir);
            fail("expected UnmeteredNetworkRequiredException on a metered network");
        } catch (UnmeteredNetworkRequiredException expected) {
            // ignored
        }
        assertEquals("no file may be requested on a metered network",
                0, mServer.getRequestCount());
        assertFalse("no config on refusal", new File(dir, "config.yml").exists());
    }

    @Test
    public void cachedVerifiedFiles_proceedEvenOnMeteredNetwork() throws Exception {
        // no server context at all: any download attempt would 404-fail loudly
        buildManager(false, shaHexOf("hello world"));
        ModelVariant variant = variant();
        File dir = modelDir();
        assertTrue(dir.mkdirs() || dir.isDirectory());
        // pre-place all three files with the EXACT expected names + content
        for (ModelFile file : new ModelFile[]{variant.getModel(),
                variant.getLexicalShortlist(), variant.getVocab()}) {
            Files.write(new File(dir, file.getLocalFileName()).toPath(),
                    "hello world".getBytes(StandardCharsets.UTF_8));
        }

        mManager.ensureModelFiles("en-de", "base-memory", variant, dir);
        File config = mManager.writeConfig("en-de", "base-memory", variant, dir);

        assertNotNull(config);
        assertTrue(config.isFile());
        assertEquals("the offline cache path never hits the network",
                0, mServer.getRequestCount());
    }

    private static String shaHexOf(String content) throws Exception {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        byte[] hash = digest.digest(content.getBytes(StandardCharsets.UTF_8));
        StringBuilder hex = new StringBuilder();
        for (byte b : hash) {
            hex.append(String.format("%02x", b));
        }
        return hex.toString();
    }
}
