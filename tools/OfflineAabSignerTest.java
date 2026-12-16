package org.love2d.android;

import java.io.*;
import java.security.*;
import java.security.cert.X509Certificate;
import java.util.*;
import java.util.zip.*;

/** Host-side tests using an ephemeral game key, never a release key. */
public final class OfflineAabSignerTest {
    public static void main(String[] args) throws Exception {
        File unsigned = new File(args[0]);
        File signed = new File(args[1]);
        File key = new File(args[2]);
        char[] password = "offline-aab-test-only-pass".toCharArray();
        try {
            GameSigningKeyStore.Identity identity = GameSigningKeyStore.create(key, password);
            String fingerprint = OfflineAabSigner.sign(unsigned, signed, key, password, GameSigningKeyStore.KEY_ALIAS);
            KeyStore store = KeyStore.getInstance("PKCS12");
            try (InputStream in = new FileInputStream(key)) { store.load(in, password); }
            X509Certificate cert = (X509Certificate) store.getCertificate(GameSigningKeyStore.KEY_ALIAS);
            Set<String> names = new HashSet<>();
            try (ZipFile zip = new ZipFile(unsigned)) {
                Enumeration<? extends ZipEntry> entries = zip.entries();
                while (entries.hasMoreElements()) {
                    ZipEntry entry = entries.nextElement();
                    if (!entry.isDirectory()) names.add(entry.getName());
                }
            }
            OfflineAabSigner.verify(signed, cert, names);
            if (!identity.sha256.replace(":", "").equalsIgnoreCase(fingerprint))
                throw new AssertionError("Game certificate fingerprint differs");

            File repeat = new File(signed.getParentFile(), "repeat.aab");
            if (!fingerprint.equals(OfflineAabSigner.sign(unsigned, repeat, key, password, GameSigningKeyStore.KEY_ALIAS)))
                throw new AssertionError("Repeated export changed signing identity");
            repeat.delete();

            File rejected = new File(signed.getParentFile(), "rejected.aab");
            try {
                OfflineAabSigner.sign(unsigned, rejected, key, "wrong".toCharArray(), GameSigningKeyStore.KEY_ALIAS);
                throw new AssertionError("Wrong password accepted");
            } catch (OfflineAabSigner.SigningKeyReadException expected) {
                if (rejected.exists()) throw new AssertionError("Failed signing left an output");
            }

            // Alter a game entry but keep signature metadata; verification must reject it.
            File tampered = new File(signed.getParentFile(), "tampered.aab");
            try (ZipFile input = new ZipFile(signed);
                 ZipOutputStream output = new ZipOutputStream(new FileOutputStream(tampered))) {
                Enumeration<? extends ZipEntry> entries = input.entries();
                byte[] buffer = new byte[32768];
                while (entries.hasMoreElements()) {
                    ZipEntry entry = entries.nextElement();
                    if (entry.isDirectory()) continue;
                    output.putNextEntry(new ZipEntry(entry.getName()));
                    if (entry.getName().equals("base/assets/main.lua")) output.write(new byte[]{1,2,3});
                    else try (InputStream in = input.getInputStream(entry)) {
                        int count;
                        while ((count = in.read(buffer)) != -1) output.write(buffer, 0, count);
                    }
                    output.closeEntry();
                }
            }
            try {
                OfflineAabSigner.verify(tampered, cert, names);
                throw new AssertionError("Modified signed game accepted");
            } catch (GeneralSecurityException expected) {
                // Expected: entry digest no longer matches.
            } finally { tampered.delete(); }
            System.out.println("AAB signature, repeated identity, wrong password and tamper rejection passed");
        } finally {
            Arrays.fill(password, '\0');
        }
    }
}
