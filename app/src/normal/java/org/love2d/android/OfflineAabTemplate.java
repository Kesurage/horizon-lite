package org.love2d.android;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.*;
import java.util.zip.*;

/** Reconstructs an unsigned base bundle using the shared APK runtime. */
final class OfflineAabTemplate {
    static final String INDEX = "CODELOVE_NATIVE_LIBRARIES.tsv";
    private static final String HEADER = "CODELOVE_NATIVE_LIBRARIES\t2\t";
    private static final long MAX_BYTES = 256L * 1024 * 1024;
    private static final String[] REQUIRED = {"BundleConfig.pb", "base/manifest/AndroidManifest.xml",
        "base/resources.pb", "base/dex/classes.dex", "base/assets/game.love",
        "base/root/META-INF/CODELOVE-SOURCE.txt"};
    private static final Set<String> ABIS = new HashSet<>(Arrays.asList("arm64-v8a", "armeabi-v7a", "x86_64"));
    private OfflineAabTemplate() {}

    /** Read the build-time compressed runtime estimate without extracting the overlay. */
    static long estimateRuntimeBytes(InputStream input) throws IOException {
        try (ZipInputStream zip = new ZipInputStream(input)) {
            ZipEntry index = zip.getNextEntry();
            if (index == null || !INDEX.equals(index.getName()) || index.getSize() <= 0
                    || index.getSize() > 65536) throw new IOException("Missing AAB runtime index");
            BufferedReader reader = new BufferedReader(new InputStreamReader(zip, StandardCharsets.UTF_8));
            return parseEstimate(reader.readLine());
        }
    }

    private static long parseEstimate(String header) throws IOException {
        if (header == null || !header.startsWith(HEADER)) throw new IOException("Unsupported runtime index");
        String value = header.substring(HEADER.length());
        if (!value.matches("[0-9]{1,12}")) throw new IOException("Invalid runtime size estimate");
        long estimate = Long.parseLong(value);
        if (estimate <= 0 || estimate > MAX_BYTES * 2) throw new IOException("Runtime size estimate out of range");
        return estimate;
    }

    /** Output belongs to the caller; discard it on any exception. */
    static void reconstruct(File apkFile, File overlayFile, OutputStream output) throws IOException {
        reconstruct(apkFile, overlayFile, output, Collections.emptyMap(), null);
    }

    /** The caller preflights custom resources and the game archive. */
    static void reconstruct(File apkFile, File overlayFile, OutputStream output,
                            Map<String, byte[]> replacements, File gameFile) throws IOException {
        try (ZipFile apk = new ZipFile(apkFile); ZipFile overlay = new ZipFile(overlayFile);
             ZipFile game = gameFile == null ? null : new ZipFile(gameFile)) {
            Map<String, ZipEntry> apkEntries = files(apk);
            Map<String, ZipEntry> overlayEntries = files(overlay);
            for (String name : REQUIRED) {
                if (!overlayEntries.containsKey(name)) throw new IOException("Missing bundle entry: " + name);
            }
            for (String name : overlayEntries.keySet()) {
                if (!(name.equals(INDEX) || name.equals("BundleConfig.pb") || name.startsWith("base/")
                    || name.startsWith("BUNDLE-METADATA/")) || name.startsWith("base/lib/")) {
                    throw new IOException("Unexpected overlay entry: " + name);
                }
            }
            ZipEntry index = overlayEntries.get(INDEX);
            if (index == null || index.getSize() > 65536) throw new IOException("Missing or oversized runtime index");
            Map<String, String> hashes = new TreeMap<>();
            Set<String> abis = new HashSet<>();
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(overlay.getInputStream(index), StandardCharsets.UTF_8))) {
                String header = reader.readLine();
                parseEstimate(header);
                String line;
                int chars = header.length() + 1;
                while ((line = reader.readLine()) != null) {
                    chars += line.length() + 1;
                    if (chars > 65536) throw new IOException("Oversized runtime index");
                    String[] fields = line.split("\t", -1);
                    if (fields.length != 3 || !fields[0].matches("[a-f0-9]{64}") || !fields[1].matches("[0-9]{1,12}")
                        || !fields[2].matches("base/lib/(arm64-v8a|armeabi-v7a|x86_64)/[A-Za-z0-9_.+-]+\\.so")) {
                        throw new IOException("Invalid runtime index entry");
                    }
                    String name = fields[2];
                    ZipEntry lib = apkEntries.get(name.substring(5));
                    if (lib == null || lib.getSize() != Long.parseLong(fields[1]) || hashes.put(name, fields[0]) != null) {
                        throw new IOException("Runtime index does not match APK: " + name);
                    }
                    abis.add(name.split("/")[2]);
                }
            }
            if (!abis.equals(ABIS)) throw new IOException("Missing runtime architecture");
            for (String name : apkEntries.keySet()) {
                if (name.startsWith("lib/") && !hashes.containsKey("base/" + name)) throw new IOException("Unindexed runtime library: " + name);
            }
            // Verify provenance before writing any bytes, including template updates.
            ZipEntry revision = apkEntries.get("META-INF/CODELOVE-SOURCE.txt");
            if (revision == null || !digest(apk, revision).equals(digest(overlay, overlayEntries.get(REQUIRED[5])))) {
                throw new IOException("Runtime source revision differs");
            }
            for (Map.Entry<String, String> lib : hashes.entrySet()) {
                if (!lib.getValue().equals(digest(apk, apkEntries.get(lib.getKey().substring(5))))) {
                    throw new IOException("Runtime library digest differs: " + lib.getKey());
                }
            }
            try (ZipOutputStream bundle = new ZipOutputStream(output)) {
                for (Map.Entry<String, ZipEntry> entry : overlayEntries.entrySet()) {
                    String name = entry.getKey();
                    if (name.equals(INDEX) || (game != null && name.equals(REQUIRED[4]))) continue;
                    byte[] replacement = replacements.get(name);
                    if (replacement != null) write(bundle, name, replacement);
                    else copy(overlay, entry.getValue(), name, bundle);
                }
                for (String name : hashes.keySet()) copy(apk, apkEntries.get(name.substring(5)), name, bundle);
                if (game != null) {
                    Enumeration<? extends ZipEntry> gameEntries = game.entries();
                    while (gameEntries.hasMoreElements()) {
                        ZipEntry entry = gameEntries.nextElement();
                        if (!entry.isDirectory()) copy(game, entry, "base/assets/" + entry.getName(), bundle);
                    }
                    write(bundle, "base/root/META-INF/CODELOVE.txt", replacements.get("base/root/META-INF/CODELOVE.txt"));
                }
            }
        }
    }

    private static void write(ZipOutputStream output, String name, byte[] bytes) throws IOException {
        output.putNextEntry(new ZipEntry(name));
        output.write(bytes);
        output.closeEntry();
    }

    private static Map<String, ZipEntry> files(ZipFile archive) throws IOException {
        Map<String, ZipEntry> files = new LinkedHashMap<>();
        Set<String> names = new HashSet<>();
        long total = 0;
        Enumeration<? extends ZipEntry> entries = archive.entries();
        while (entries.hasMoreElements()) {
            ZipEntry entry = entries.nextElement();
            String name = entry.getName();
            String path = entry.isDirectory() ? name.substring(0, name.length() - 1) : name;
            if (!names.add(path) || names.size() > 20000 || name.indexOf('\\') >= 0 || name.indexOf('\0') >= 0) throw new IOException("Invalid template entry");
            for (String part : path.split("/", -1)) {
                if (part.isEmpty() || part.equals(".") || part.equals("..")) throw new IOException("Unsafe template path");
            }
            if (entry.isDirectory()) continue;
            long size = entry.getSize();
            if (size < 0 || size > MAX_BYTES - total) throw new IOException("Template exceeds size limit");
            total += size;
            files.put(name, entry);
        }
        return files;
    }

    private static String digest(ZipFile archive, ZipEntry entry) throws IOException {
        final MessageDigest hash;
        try { hash = MessageDigest.getInstance("SHA-256"); }
        catch (NoSuchAlgorithmException e) { throw new IOException("SHA-256 unavailable", e); }
        try (InputStream in = archive.getInputStream(entry)) {
            byte[] buffer = new byte[32768];
            int n;
            long count = 0;
            while ((n = in.read(buffer)) != -1) {
                count += n;
                if (count > entry.getSize()) throw new IOException("Invalid template entry size");
                hash.update(buffer, 0, n);
            }
            if (count != entry.getSize()) throw new IOException("Truncated template entry");
        }
        StringBuilder hex = new StringBuilder(64);
        for (byte b : hash.digest()) hex.append(String.format(Locale.ROOT, "%02x", b & 255));
        return hex.toString();
    }

    private static void copy(ZipFile archive, ZipEntry entry, String name, ZipOutputStream output) throws IOException {
        output.putNextEntry(new ZipEntry(name));
        try (InputStream in = archive.getInputStream(entry)) {
            byte[] buffer = new byte[32768];
            int n;
            long count = 0;
            while ((n = in.read(buffer)) != -1) {
                count += n;
                if (count > entry.getSize()) throw new IOException("Invalid template entry size");
                output.write(buffer, 0, n);
            }
            if (count != entry.getSize()) throw new IOException("Truncated template entry");
        }
        output.closeEntry();
    }
}
