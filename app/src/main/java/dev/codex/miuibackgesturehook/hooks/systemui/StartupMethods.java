package dev.codex.miuibackgesturehook.hooks.systemui;

import org.luckypray.dexkit.wrap.DexMethod;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.Arrays;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/** One cold install. Persist only method descriptors in SystemUI's device-protected cache. */
public final class StartupMethods {
    public interface Scan { Method[] run() throws Throwable; }
    public interface Check { void validate(Method[] methods) throws Throwable; }

    private final File file;
    private final String build;
    private final Properties entries = new Properties();
    private final Map<String, String> fingerprints = new HashMap<>();
    private final Map<Object, Set<String>> owners = new IdentityHashMap<>();
    private final Set<String> wanted;
    private final StringBuilder timings = new StringBuilder();
    private boolean dirty;
    private int hits, scans, errors;

    public StartupMethods(String dataDir, String build, String... targets) {
        this.build = build;
        wanted = new HashSet<>(Arrays.asList(targets));
        file = dataDir == null || dataDir.isEmpty() ? null
                : new File(dataDir, "cache/miuibackgesture-methods-v1.properties");
        try {
            if (file != null && file.isFile() && file.length() <= 65536) {
                try (InputStream in = Files.newInputStream(file.toPath())) {
                    entries.load(in);
                }
            }
        } catch (IOException | RuntimeException ignored) {
            entries.clear();
            errors++;
        }
    }

    // Each loaded DexFile is enumerated once. Keep only the four relevant class names.
    public boolean declares(Object dex, String name) throws ReflectiveOperationException {
        Set<String> found = owners.get(dex);
        if (found == null || !wanted.contains(name)) {
            found = new HashSet<>();
            Enumeration<?> all = (Enumeration<?>) dex.getClass().getMethod("entries").invoke(dex);
            if (all == null) return false;
            while (all.hasMoreElements()) {
                String candidate = (String) all.nextElement();
                if (wanted.contains(candidate) || name.equals(candidate)) found.add(candidate);
            }
            if (wanted.contains(name)) owners.put(dex, found);
        }
        return found.contains(name);
    }

    private String fingerprint(String path) throws IOException {
        if (fingerprints.containsKey(path)) return fingerprints.get(path);
        File container = new File(path);
        StringBuilder id = new StringBuilder(build).append('|').append(path)
                .append('|').append(container.length()).append('|').append(container.lastModified());
        int count = 0;
        try (ZipFile zip = new ZipFile(container)) {
            Enumeration<? extends ZipEntry> all = zip.entries();
            while (all.hasMoreElements()) {
                ZipEntry e = all.nextElement();
                if (!e.getName().endsWith(".dex")) continue;
                if (e.getCrc() < 0) throw new IOException("Missing DEX identity");
                id.append('|').append(e.getName()).append(':').append(e.getSize()).append(':').append(e.getCrc());
                count++;
            }
        }
        if (count == 0) throw new IOException("No DEX entries");
        fingerprints.put(path, id.toString());
        return id.toString();
    }

    // Reject even a partially readable properties file before resolving any descriptors.
    private static String checksum(String key, String id, String value) {
        java.util.zip.CRC32 crc = new java.util.zip.CRC32();
        crc.update((key + "|" + id + "|" + value).getBytes(java.nio.charset.StandardCharsets.UTF_8));
        return Long.toHexString(crc.getValue());
    }

    public Method[] resolve(String key, String path, ClassLoader loader, Scan scan, Check check)
            throws Throwable {
        long start = System.nanoTime();
        try {
            String id = null;
            try {
                if (file != null) id = fingerprint(path);
                if (id != null && id.equals(entries.getProperty(key + ".id"))) {
                    String value = entries.getProperty(key);
                    if (value == null || !checksum(key, id, value).equals(entries.getProperty(key + ".crc")))
                        throw new IOException("Damaged cache entry");
                    String[] descriptors = value.split("\n", -1);
                    if (descriptors.length > 128) throw new IOException("Oversized method list");
                    Method[] methods = new Method[descriptors.length];
                    for (int i = 0; i < methods.length; i++) {
                        methods[i] = new DexMethod(descriptors[i]).getMethodInstance(loader);
                        if (!descriptors[i].equals(new DexMethod(methods[i]).serialize()))
                            throw new NoSuchMethodException(key);
                    }
                    check.validate(methods);
                    hits++;
                    return methods;
                }
            } catch (Exception | LinkageError ignored) {
                errors++;
            }
            scans++;
            Method[] fresh = scan.run();
            check.validate(fresh);
            if (id != null && fresh.length > 0 && fresh.length <= 128) {
                try {
                    String[] names = new String[fresh.length];
                    for (int i = 0; i < names.length; i++) names[i] = new DexMethod(fresh[i]).serialize();
                    entries.setProperty(key, String.join("\n", names));
                    entries.setProperty(key + ".id", id);
                    entries.setProperty(key + ".crc", checksum(key, id, entries.getProperty(key)));
                    dirty = true;
                } catch (RuntimeException | LinkageError ignored) {
                    errors++;
                }
            }
            return fresh;
        } finally {
            timings.append(", ").append(key).append("Ms=").append((System.nanoTime() - start) / 1000000);
        }
    }

    /** These measurements stay out of the persisted method index. */
    public long markPhase(String name, long start) {
        long end = System.nanoTime();
        timings.append(", ").append(name).append("Us=").append((end - start) / 1000L);
        return end;
    }

    public void save() {
        if (!dirty || file == null) return;
        File temp = null;
        try {
            File dir = file.getParentFile();
            if (!dir.isDirectory() && !dir.mkdir()) throw new IOException("Cache unavailable");
            temp = File.createTempFile("mbg", ".tmp", dir);
            try (OutputStream out = Files.newOutputStream(temp.toPath())) {
                entries.store(out, null);
            }
            Files.move(temp.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE,
                    StandardCopyOption.REPLACE_EXISTING);
            temp = null;
        } catch (IOException | RuntimeException ignored) {
            errors++;
        } finally {
            if (temp != null) {
                try { temp.delete(); } catch (SecurityException ignored) { /* Best effort. */ }
            }
        }
    }

    public String summary() {
        return ", cacheHits=" + hits + ", scans=" + scans + ", cacheErrors=" + errors
                + ", dexFiles=" + owners.size() + timings;
    }
}
