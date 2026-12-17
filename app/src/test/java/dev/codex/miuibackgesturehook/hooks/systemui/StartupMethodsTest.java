package dev.codex.miuibackgesturehook.hooks.systemui;

import org.junit.Test;
import org.junit.Rule;
import org.junit.rules.TemporaryFolder;
import java.io.File;
import java.io.FileOutputStream;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.util.*;
import java.util.zip.*;
import static org.junit.Assert.*;

public class StartupMethodsTest {
    @Rule public TemporaryFolder tmp = new TemporaryFolder();
    private int scans;
    private File container;
    private final ClassLoader loader = getClass().getClassLoader();

    public void target(boolean flag, int[] data) {}
    private Method target() throws Exception {
        return getClass().getDeclaredMethod("target", boolean.class, int[].class);
    }
    private void zip(int value) throws Exception {
        container = new File(tmp.getRoot(), "shell.jar");
        try (ZipOutputStream out = new ZipOutputStream(new FileOutputStream(container))) {
            out.putNextEntry(new ZipEntry("classes.dex"));
            out.write(value);
        }
        assertTrue(container.setLastModified(1700000000000L));
    }

    private StartupMethods boot(String version) throws Throwable {
        StartupMethods cache = new StartupMethods(tmp.getRoot().getPath(), version);
        query(cache);
        return cache;
    }

    private void query(StartupMethods cache) throws Throwable {
        Method[] result = cache.resolve("direction", container.getPath(), loader,
                () -> { scans++; return new Method[]{target()}; },
                m -> { if (!target().equals(m[0])) throw new NoSuchMethodException(); });
        assertEquals(target(), result[0]);
        cache.save();
    }

    @Test public void coldWarmAndBuildChange() throws Throwable {
        zip(1);
        boot("a");
        assertTrue(boot("a").summary().contains("cacheHits=1"));
        assertEquals(1, scans);
        boot("b");
        assertEquals(2, scans);
    }

    @Test public void sameTimestampAndSizeButNewDex() throws Throwable {
        zip(1);
        boot("a");
        long size = container.length();
        zip(2);
        assertEquals(size, container.length());
        boot("a");
        assertEquals(2, scans);
    }

    @Test public void brokenCacheRecovers() throws Throwable {
        zip(1);
        boot("a");
        File file = new File(tmp.getRoot(), "cache/miuibackgesture-methods-v1.properties");
        Files.write(file.toPath(), new byte[]{92,117,88});
        boot("a");
        boot("a");
        assertEquals(2, scans);
    }

    @Test public void deniedCacheStillResolves() throws Throwable {
        zip(1);
        tmp.newFile("cache");
        assertTrue(boot("a").summary().contains("cacheErrors=1"));
        boot("a");
        assertEquals(2, scans);
    }

    @Test public void failedValidationRequeries() throws Throwable {
        zip(1);
        boot("a");
        StartupMethods cache = new StartupMethods(tmp.getRoot().getPath(), "a");
        int[] checks = {0};
        cache.resolve("direction", container.getPath(), loader,
                () -> { scans++; return new Method[]{target()}; },
                m -> { if (++checks[0] == 1) throw new NoSuchMethodException(); });
        assertEquals(2, scans);
        assertEquals(2, checks[0]);
    }

    public static class FakeDex {
        int calls;
        public Enumeration<String> entries() {
            calls++;
            return Collections.enumeration(Arrays.asList("A", "B", "unused"));
        }
    }
    @Test public void indexesEachDexOnce() throws Exception {
        StartupMethods cache = new StartupMethods(null, "a", "A", "B", "C");
        FakeDex dex = new FakeDex();
        assertTrue(cache.declares(dex, "A"));
        assertTrue(cache.declares(dex, "B"));
        assertFalse(cache.declares(dex, "C"));
        assertEquals(1, dex.calls);
    }
}
