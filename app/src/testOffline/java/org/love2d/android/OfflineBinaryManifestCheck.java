package org.love2d.android;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

/** Minimal valid UTF-8 Android binary XML string-pool fixture. */
public final class OfflineBinaryManifestCheck {
    public static void main(String[] args) throws Exception {
        checkRenderers(rendererFixture(1));
        rejectRenderer(rendererFixture(0), 0);
        rejectRenderer(rendererFixture(2), 0);
        byte[] valid = fixture("game");
        String[] strings = OfflineBinaryManifest.readStrings(valid);
        if (strings.length != 1 || !"game".equals(strings[0])) {
            throw new AssertionError("Manifest string not decoded");
        }
        byte[] utf16 = utf16Fixture("Jogo");
        if (!"Jogo".equals(OfflineBinaryManifest.readStrings(utf16)[0])) {
            throw new AssertionError("UTF-16 manifest string not decoded");
        }
        byte[] brokenUtf16 = utf16.clone();
        brokenUtf16[50] = 1;
        reject(brokenUtf16);
        if (OfflineBinaryManifest.chunkTypes(valid).length != 1
                || OfflineBinaryManifest.chunkTypes(valid)[0] != 1) {
            throw new AssertionError("Unexpected binary XML chunk stream");
        }
        byte[] badChunk = valid.clone();
        badChunk[12] = 0; // String pool chunk size becomes invalid.
        rejectChunks(badChunk);
        byte[] badHeader = valid.clone();
        badHeader[0] = 0;
        reject(badHeader);
        byte[] badLength = valid.clone();
        badLength[40] = 5; // UTF-16 length must be four, not five.
        reject(badLength);
        byte[] badTerminator = valid.clone();
        badTerminator[46] = 1;
        reject(badTerminator);
        if (args.length == 1) {
            try (java.util.zip.ZipFile apk = new java.util.zip.ZipFile(args[0])) {
                java.util.zip.ZipEntry entry = apk.getEntry("AndroidManifest.xml");
                if (entry == null || entry.getSize() > 4 * 1024 * 1024) {
                    throw new AssertionError("Missing or oversized real Android manifest");
                }
                byte[] real;
                try (java.io.InputStream input = apk.getInputStream(entry);
                     java.io.ByteArrayOutputStream output = new java.io.ByteArrayOutputStream()) {
                    byte[] buffer = new byte[8192];
                    int n;
                    while ((n = input.read(buffer)) != -1) {
                        output.write(buffer, 0, n);
                        if (output.size() > 4 * 1024 * 1024) {
                            throw new AssertionError("Manifest exceeds limit");
                        }
                    }
                    real = output.toByteArray();
                }
                checkGameOptions(real);
                if (OfflineBinaryManifest.readRenderer(real) != OfflineBinaryManifest.RENDERER_OPENGL)
                    throw new AssertionError("Template must default to OpenGL");
                checkRenderers(real);
                checkReceiverPermission(real);
                int[] chunks = OfflineBinaryManifest.chunkTypes(real);
                if (chunks.length < 2) {
                    throw new AssertionError("Real manifest lacks XML element chunks");
                }
                System.out.println("Real template manifest chunks validated: " + chunks.length);
                String[] decoded = OfflineBinaryManifest.readStrings(real);
                if (decoded.length == 0) {
                    throw new AssertionError("Real Android manifest has no strings");
                }
                System.out.println("Real template manifest strings decoded: " + decoded.length);
                String[] root = OfflineBinaryManifest.rootAttributes(real);
                if (root.length == 0) {
                    throw new AssertionError("Manifest root has no attributes");
                }
                String[] components = OfflineBinaryManifest.componentReferences(real);
                if (components.length == 0) {
                    throw new AssertionError("No Android components found in template");
                }
                for (String component : components) {
                    System.out.println("Template component: " + component);
                }
                byte[] renamed = OfflineBinaryManifest.withVersionName(real, "2.3.4");
                boolean renamedFound = false;
                for (String attribute : OfflineBinaryManifest.rootAttributes(renamed)) {
                    if ("versionName=2.3.4".equals(attribute)) renamedFound = true;
                }
                if (!renamedFound || java.util.Arrays.equals(renamed, real)) {
                    throw new AssertionError("Same-size versionName rewrite failed");
                }
                byte[] longer = OfflineBinaryManifest.withVersionName(real, "20.30.40");
                boolean longerFound = false;
                for (String attribute : OfflineBinaryManifest.rootAttributes(longer)) {
                    if ("versionName=20.30.40".equals(attribute)) longerFound = true;
                }
                if (!longerFound || longer.length <= real.length) {
                    throw new AssertionError("Variable-length versionName rewrite failed");
                }
                byte[] shorter = OfflineBinaryManifest.withVersionName(real, "2");
                boolean shorterFound = false;
                for (String attribute : OfflineBinaryManifest.rootAttributes(shorter)) {
                    if ("versionName=2".equals(attribute)) shorterFound = true;
                }
                if (!shorterFound || shorter.length > real.length) {
                    throw new AssertionError("Shorter versionName rewrite failed");
                }
                byte[] authorityUpdated = OfflineBinaryManifest.withStartupAuthority(
                        real, "org.example.exportedgame");
                boolean authorityFound = false;
                for (String component : OfflineBinaryManifest.componentReferences(authorityUpdated)) {
                    if ("provider.authorities=org.example.exportedgame.androidx-startup"
                            .equals(component)) authorityFound = true;
                }
                if (!authorityFound) {
                    throw new AssertionError("Startup authority rewrite failed");
                }
                byte[] fullyRepackaged = OfflineBinaryManifest.withPackageName(
                        authorityUpdated, "org.example.exportedgame");
                boolean finalAuthorityFound = false;
                for (String component : OfflineBinaryManifest.componentReferences(fullyRepackaged)) {
                    if ("provider.authorities=org.example.exportedgame.androidx-startup"
                            .equals(component)) finalAuthorityFound = true;
                }
                if (!finalAuthorityFound) {
                    throw new AssertionError("Combined package and authority rewrite failed");
                }
                byte[] repackaged = OfflineBinaryManifest.withPackageName(
                        real, "org.example.exportedgame");
                boolean packageFound = false;
                for (String attribute : OfflineBinaryManifest.rootAttributes(repackaged)) {
                    if ("package=org.example.exportedgame".equals(attribute)) {
                        packageFound = true;
                    }
                }
                if (!packageFound) {
                    throw new AssertionError("Package rewrite failed");
                }
                if (OfflineBinaryManifest.chunkTypes(repackaged).length != chunks.length) {
                    throw new AssertionError("Package rewrite changed XML chunk structure");
                }
                try {
                    OfflineBinaryManifest.withPackageName(real, "invalid-package");
                    throw new AssertionError("Invalid package accepted");
                } catch (IOException expected) {
                    // Invalid identifiers must be rejected.
                }
                byte[] updated = OfflineBinaryManifest.withVersionCode(real, 12345);
                if (java.util.Arrays.equals(real, updated)) {
                    throw new AssertionError("versionCode was not changed");
                }
                String[] changed = OfflineBinaryManifest.rootAttributes(updated);
                boolean foundVersion = false;
                for (String attribute : changed) {
                    if (attribute.equals("versionCode=type=0x10,data=12345")) {
                        foundVersion = true;
                    }
                }
                if (!foundVersion) {
                    throw new AssertionError("versionCode rewrite not reflected in manifest");
                }
                int differences = 0;
                for (int i = 0; i < real.length; i++) {
                    if (real[i] != updated[i]) differences++;
                }
                if (differences > 4) {
                    throw new AssertionError("versionCode changed unrelated manifest bytes");
                }
                if (!java.util.Arrays.equals(
                        OfflineBinaryManifest.withVersionCode(real, 12345), updated)) {
                    throw new AssertionError("Non-deterministic versionCode rewrite");
                }
                for (String attribute : root) {
                    System.out.println("Manifest root: " + attribute);
                }
            }
        }
        System.out.println("Binary manifest string pool checks passed");
    }

    private static void checkReceiverPermission(byte[] real) throws Exception {
        String suffix = ".DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION";
        String original = null;
        for (String attribute : OfflineBinaryManifest.rootAttributes(real))
            if (attribute.startsWith("package=")) original = attribute.substring(8);
        if (original == null || !java.util.Arrays.asList(OfflineBinaryManifest.readStrings(real))
                .contains(original + suffix)) throw new AssertionError("Missing template receiver permission");
        String pkg = "org.example.uniquegame";
        byte[] changed = OfflineBinaryManifest.withReceiverPermission(real, pkg);
        String[] pool = OfflineBinaryManifest.readStrings(changed);
        if (java.util.Arrays.asList(pool).contains(original + suffix)
                || !java.util.Arrays.asList(pool).contains(pkg + suffix))
            throw new AssertionError("Receiver permission was not repackaged");
        if (!java.util.Arrays.equals(OfflineBinaryManifest.chunkTypes(real),
                OfflineBinaryManifest.chunkTypes(changed)))
            throw new AssertionError("Receiver permission changed manifest structure");
        byte[] complete = OfflineBinaryManifest.withPackageName(changed, pkg);
        if (!java.util.Arrays.equals(complete,
                OfflineBinaryManifest.withReceiverPermission(complete, pkg)))
            throw new AssertionError("Receiver permission rewrite is not idempotent");
    }

    /** Independently inspect the actual typed orientation attribute in the fixture. */
    private static int readGameOrientation(byte[] xml) throws Exception {
        String[] strings = OfflineBinaryManifest.readStrings(xml);
        java.nio.ByteBuffer bytes = java.nio.ByteBuffer.wrap(xml)
            .order(java.nio.ByteOrder.LITTLE_ENDIAN);
        for (int at = 8; at < xml.length; at += bytes.getInt(at + 4)) {
            if ((bytes.getShort(at) & 0xffff) != 0x0102
                    || !"activity".equals(strings[bytes.getInt(at + 20)])) continue;
            int start = at + 16 + (bytes.getShort(at + 24) & 0xffff);
            int stride = bytes.getShort(at + 26) & 0xffff;
            int count = bytes.getShort(at + 28) & 0xffff;
            boolean game = false;
            Integer orientation = null;
            for (int i = 0; i < count; i++) {
                int p = start + i * stride;
                String name = strings[bytes.getInt(p + 4)];
                int type = bytes.get(p + 15) & 255;
                int value = bytes.getInt(p + 16);
                if ("name".equals(name) && type == 3
                        && "org.love2d.android.GameActivity".equals(strings[value])) game = true;
                if ("screenOrientation".equals(name) && type == 0x10) orientation = value;
            }
            if (game && orientation != null) return orientation;
        }
        throw new AssertionError("Missing GameActivity orientation in test manifest");
    }

    private static void checkGameOptions(byte[] real) throws Exception {
        for (int orientation : new int[]{-1, 6, 7}) {
            for (int mask = 0; mask <= OfflineBinaryManifest.ALL_PERMISSIONS; mask++) {
                byte[] changed = OfflineBinaryManifest.withGameOptions(real, orientation, mask);
                if (readGameOrientation(changed) != orientation) {
                    throw new AssertionError("GameActivity orientation did not match the selection");
                }
                if (!java.util.Arrays.equals(changed,
                        OfflineBinaryManifest.withGameOptions(changed, orientation, mask))) {
                    throw new AssertionError("Non-deterministic game options");
                }
                if (!java.util.Arrays.equals(OfflineBinaryManifest.rootAttributes(real),
                        OfflineBinaryManifest.rootAttributes(changed))) {
                    throw new AssertionError("Game options changed package identity");
                }
                if (!java.util.Arrays.equals(OfflineBinaryManifest.componentReferences(real),
                        OfflineBinaryManifest.componentReferences(changed))) {
                    throw new AssertionError("Game options changed component identity");
                }
                int removed = OfflineBinaryManifest.chunkTypes(real).length
                    - OfflineBinaryManifest.chunkTypes(changed).length;
                if ((mask == 15 && removed != 0) || (mask != 15 && removed <= 0))
                    throw new AssertionError("Permission element removal did not match mask");
                for (int bit : new int[]{1, 2, 4, 8}) {
                    if ((mask & bit) != 0) continue;
                    try {
                        OfflineBinaryManifest.withGameOptions(changed, orientation, mask | bit);
                        throw new AssertionError("Removed permission unexpectedly retained");
                    } catch (IOException expected) {
                        // Disabled permissions must be absent, not just visually unchecked.
                    }
                }
            }
        }
        try {
            OfflineBinaryManifest.withGameOptions(real, 99, 15);
            throw new AssertionError("Unknown orientation accepted");
        } catch (IOException expected) {}
        try {
            OfflineBinaryManifest.withGameOptions(real, -1, 16);
            throw new AssertionError("Unknown permission mask accepted");
        } catch (IOException expected) {}
    }

    private static void rejectChunks(byte[] bytes) throws Exception {
        try {
            OfflineBinaryManifest.chunkTypes(bytes);
        } catch (IOException expected) {
            return;
        }
        throw new AssertionError("Malformed chunk stream accepted");
    }

    private static void reject(byte[] bytes) throws Exception {
        try {
            OfflineBinaryManifest.readStrings(bytes);
        } catch (IOException expected) {
            return;
        }
        throw new AssertionError("Malformed binary XML accepted");
    }

    private static void checkRenderers(byte[] xml) throws Exception {
        for (int renderer : new int[]{0, 1, 2}) {
            byte[] updated = OfflineBinaryManifest.withRenderer(xml, renderer);
            if (OfflineBinaryManifest.readRenderer(updated) != renderer
                    || updated.length != xml.length
                    || !java.util.Arrays.equals(OfflineBinaryManifest.chunkTypes(updated),
                                               OfflineBinaryManifest.chunkTypes(xml)))
                throw new AssertionError("Renderer metadata rewrite failed");
            if (!java.util.Arrays.equals(updated, OfflineBinaryManifest.withRenderer(updated, renderer)))
                throw new AssertionError("Renderer rewrite must be deterministic");
        }
        rejectRenderer(xml, -1);
        rejectRenderer(xml, 3);
    }

    private static void rejectRenderer(byte[] xml, int renderer) throws Exception {
        try {
            OfflineBinaryManifest.withRenderer(xml, renderer);
            throw new AssertionError("Invalid renderer setting or template accepted");
        } catch (IOException expected) {}
    }

    /** Minimal binary XML document with application-level integer metadata. */
    private static byte[] rendererFixture(int metadataCount) throws Exception {
        String[] strings = {"manifest", "application", "meta-data",
            "http://schemas.android.com/apk/res/android", "name", "value",
            "org.love2d.android.EXPORT_RENDERER"};
        java.io.ByteArrayOutputStream values = new java.io.ByteArrayOutputStream();
        int[] offsets = new int[strings.length];
        for (int i = 0; i < strings.length; i++) {
            byte[] text = strings[i].getBytes(StandardCharsets.UTF_8);
            offsets[i] = values.size();
            values.write(strings[i].length());
            values.write(text.length);
            values.write(text);
            values.write(0);
        }
        int start = 28 + strings.length * 4;
        int poolSize = (start + values.size() + 3) & ~3;
        byte[] pool = new byte[poolSize];
        put16(pool, 0, 1); put16(pool, 2, 28); put32(pool, 4, poolSize);
        put32(pool, 8, strings.length); put32(pool, 16, 0x100); put32(pool, 20, start);
        for (int i = 0; i < offsets.length; i++) put32(pool, 28 + i * 4, offsets[i]);
        System.arraycopy(values.toByteArray(), 0, pool, start, values.size());
        java.io.ByteArrayOutputStream body = new java.io.ByteArrayOutputStream();
        body.write(pool);
        body.write(startElement(0, false)); body.write(startElement(1, false));
        for (int i = 0; i < metadataCount; i++) {
            body.write(startElement(2, true)); body.write(endElement(2));
        }
        body.write(endElement(1)); body.write(endElement(0));
        byte[] xml = new byte[8 + body.size()];
        put16(xml, 0, 3); put16(xml, 2, 8); put32(xml, 4, xml.length);
        System.arraycopy(body.toByteArray(), 0, xml, 8, body.size());
        return xml;
    }

    private static byte[] startElement(int tag, boolean metadata) {
        byte[] element = new byte[metadata ? 76 : 36];
        put16(element, 0, 0x0102); put16(element, 2, 16); put32(element, 4, element.length);
        put32(element, 12, -1); put32(element, 16, -1); put32(element, 20, tag);
        put16(element, 24, 20); put16(element, 26, 20); put16(element, 28, metadata ? 2 : 0);
        if (metadata) {
            put32(element, 36, 3); put32(element, 40, 4); put32(element, 44, 6);
            put16(element, 48, 8); element[51] = 3; put32(element, 52, 6);
            put32(element, 56, 3); put32(element, 60, 5); put32(element, 64, -1);
            put16(element, 68, 8); element[71] = 0x10; put32(element, 72, 0);
        }
        return element;
    }

    private static byte[] endElement(int tag) {
        byte[] element = new byte[24];
        put16(element, 0, 0x0103); put16(element, 2, 16); put32(element, 4, element.length);
        put32(element, 12, -1); put32(element, 16, -1); put32(element, 20, tag);
        return element;
    }

    private static byte[] fixture(String value) {
        byte[] text = value.getBytes(StandardCharsets.UTF_8);
        int poolSize = 28 + 4 + 2 + text.length + 1;
        int padded = (poolSize + 3) & ~3;
        byte[] bytes = new byte[8 + padded];
        put16(bytes, 0, 3);
        put16(bytes, 2, 8);
        put32(bytes, 4, bytes.length);
        put16(bytes, 8, 1);
        put16(bytes, 10, 28);
        put32(bytes, 12, padded);
        put32(bytes, 16, 1);
        put32(bytes, 24, 0x100);
        put32(bytes, 28, 32);
        bytes[40] = (byte)value.length();
        bytes[41] = (byte)text.length;
        System.arraycopy(text, 0, bytes, 42, text.length);
        return bytes;
    }

    private static byte[] utf16Fixture(String value) {
        int padded = (28 + 4 + 2 + value.length() * 2 + 2 + 3) & ~3;
        byte[] bytes = new byte[8 + padded];
        put16(bytes, 0, 3);
        put16(bytes, 2, 8);
        put32(bytes, 4, bytes.length);
        put16(bytes, 8, 1);
        put16(bytes, 10, 28);
        put32(bytes, 12, padded);
        put32(bytes, 16, 1);
        put32(bytes, 28, 32);
        put16(bytes, 40, value.length());
        for (int i = 0; i < value.length(); i++) {
            put16(bytes, 42 + i * 2, value.charAt(i));
        }
        return bytes;
    }

    private static void put16(byte[] b, int at, int value) {
        b[at] = (byte)value;
        b[at + 1] = (byte)(value >>> 8);
    }

    private static void put32(byte[] b, int at, int value) {
        put16(b, at, value);
        put16(b, at + 2, value >>> 16);
    }
}
