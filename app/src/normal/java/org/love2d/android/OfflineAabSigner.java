package org.love2d.android;

import java.io.*;
import java.security.*;
import java.security.cert.Certificate;
import java.security.cert.X509Certificate;
import java.util.*;
import java.util.jar.*;
import java.util.zip.*;

import org.bouncycastle.cert.jcajce.JcaCertStore;
import org.bouncycastle.cms.CMSProcessableByteArray;
import org.bouncycastle.cms.CMSSignedDataGenerator;
import org.bouncycastle.cms.jcajce.JcaSignerInfoGeneratorBuilder;
import org.bouncycastle.jce.provider.BouncyCastleProvider;
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder;
import org.bouncycastle.operator.jcajce.JcaDigestCalculatorProviderBuilder;
import org.bouncycastle.util.encoders.Base64;

/** Offline SHA-256/RSA JAR signing for AABs, with no host SDK or network. */
final class OfflineAabSigner {
    private static final String MF = "META-INF/MANIFEST.MF";
    private static final String SF = "META-INF/GAME.SF";
    private static final String RSA = "META-INF/GAME.RSA";
    private static final String DIGEST = "SHA-256-Digest";
    private static final long MAX_BYTES = 1024L * 1024 * 1024;
    private static final int MAX_ENTRIES = 30000;

    private OfflineAabSigner() {}

    static final class SigningKeyReadException extends GeneralSecurityException {
        SigningKeyReadException(Exception cause) { super("Cannot open game signing key", cause); }
    }

    static String sign(File unsigned, File destination, File keyFile, char[] password, String alias)
            throws IOException, GeneralSecurityException {
        if (unsigned == null || destination == null || keyFile == null || password == null
                || !unsigned.isFile() || !keyFile.isFile() || unsigned.length() <= 0
                || unsigned.length() > MAX_BYTES || keyFile.length() <= 0 || keyFile.length() > 1024 * 1024
                || destination.exists() || unsigned.getCanonicalFile().equals(keyFile.getCanonicalFile())
                || destination.getCanonicalFile().equals(keyFile.getCanonicalFile())
                || destination.getCanonicalFile().equals(unsigned.getCanonicalFile()))
            throw new IOException("Invalid AAB signing input or destination");
        File directory = destination.getAbsoluteFile().getParentFile();
        if (directory == null || !directory.isDirectory()) throw new IOException("Missing signing directory");

        KeyStore store = KeyStore.getInstance("PKCS12");
        Key key;
        Certificate[] chain;
        try (InputStream input = new FileInputStream(keyFile)) {
            store.load(input, password);
            key = store.getKey(alias, password);
            chain = store.getCertificateChain(alias);
        } catch (IOException | GeneralSecurityException e) {
            throw new SigningKeyReadException(e);
        }
        if (!(key instanceof PrivateKey) || !"RSA".equalsIgnoreCase(key.getAlgorithm())
                || chain == null || chain.length == 0) throw new GeneralSecurityException("Missing RSA game key");
        List<X509Certificate> certificates = new ArrayList<>();
        for (Certificate certificate : chain) {
            if (!(certificate instanceof X509Certificate)) throw new GeneralSecurityException("Invalid certificate chain");
            certificates.add((X509Certificate) certificate);
        }
        X509Certificate leaf = certificates.get(0);
        leaf.checkValidity();
        File temporary = File.createTempFile(".codelove-aab-sign-", ".aab", directory);
        try {
            try (ZipFile source = new ZipFile(unsigned)) {
                Map<String, ZipEntry> entries = unsignedEntries(source);
                Manifest manifest = new Manifest();
                manifest.getMainAttributes().put(Attributes.Name.MANIFEST_VERSION, "1.0");
                for (Map.Entry<String, ZipEntry> entry : entries.entrySet()) {
                    Attributes attributes = new Attributes();
                    attributes.putValue(DIGEST, hashEntry(source, entry.getValue()));
                    manifest.getEntries().put(entry.getKey(), attributes);
                }
                byte[] mf = serialize(manifest);
                byte[] sf = signatureFile(mf, entries.keySet());
                byte[] rsa = signatureBlock(sf, (PrivateKey)key, certificates);
                try (ZipOutputStream output = new ZipOutputStream(new FileOutputStream(temporary))) {
                    write(output, MF, mf);
                    write(output, SF, sf);
                    write(output, RSA, rsa);
                    for (Map.Entry<String, ZipEntry> entry : entries.entrySet()) {
                        output.putNextEntry(new ZipEntry(entry.getKey()));
                        try (InputStream in = source.getInputStream(entry.getValue())) {
                            transfer(in, output, null, entry.getValue().getSize());
                        }
                        output.closeEntry();
                    }
                }
                verify(temporary, leaf, entries.keySet());
            }
            if (destination.exists() || !temporary.renameTo(destination))
                throw new IOException("Cannot publish verified AAB");
            return hex(MessageDigest.getInstance("SHA-256").digest(leaf.getEncoded()));
        } finally {
            if (temporary.exists() && !temporary.delete())
                System.err.println("Could not delete temporary AAB");
        }
    }

    private static Map<String, ZipEntry> unsignedEntries(ZipFile source) throws IOException {
        Map<String, ZipEntry> files = new LinkedHashMap<>();
        Set<String> seen = new HashSet<>();
        long total = 0;
        Enumeration<? extends ZipEntry> entries = source.entries();
        while (entries.hasMoreElements()) {
            ZipEntry entry = entries.nextElement();
            String name = entry.getName();
            if (!seen.add(name) || seen.size() > MAX_ENTRIES || name.indexOf('\r') >= 0
                    || name.indexOf('\n') >= 0 || name.indexOf('\0') >= 0 || name.indexOf('\\') >= 0)
                throw new IOException("Invalid or duplicate bundle entry");
            if (entry.isDirectory()) continue;
            if (name.toUpperCase(Locale.ROOT).startsWith("META-INF/"))
                throw new IOException("Expected an unsigned AAB");
            if (!(name.startsWith("base/") || name.startsWith("BUNDLE-METADATA/") || name.equals("BundleConfig.pb")))
                throw new IOException("Unexpected bundle entry");
            for (String part : name.split("/", -1))
                if (part.isEmpty() || ".".equals(part) || "..".equals(part)) throw new IOException("Unsafe bundle entry");
            if (entry.getSize() < 0 || entry.getSize() > MAX_BYTES - total) throw new IOException("Bundle size limit exceeded");
            total += entry.getSize();
            files.put(name, entry);
        }
        if (!files.containsKey("BundleConfig.pb") || !files.containsKey("base/manifest/AndroidManifest.xml")
                || !files.containsKey("base/assets/main.lua"))
            throw new IOException("Incomplete game bundle");
        return files;
    }

    private static byte[] serialize(Manifest manifest) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        manifest.write(out);
        return out.toByteArray();
    }

    private static String hash(byte[] bytes) throws GeneralSecurityException {
        return Base64.toBase64String(MessageDigest.getInstance("SHA-256").digest(bytes));
    }

    private static String hashEntry(ZipFile source, ZipEntry entry) throws IOException, GeneralSecurityException {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        try (InputStream in = source.getInputStream(entry)) {
            transfer(in, null, digest, entry.getSize());
        }
        return Base64.toBase64String(digest.digest());
    }

    /** Hash the exact serialized manifest sections, including their terminating blank lines. */
    private static byte[] signatureFile(byte[] mf, Set<String> expected) throws IOException, GeneralSecurityException {
        Manifest sf = new Manifest();
        sf.getMainAttributes().putValue("Signature-Version", "1.0");
        sf.getMainAttributes().putValue("SHA-256-Digest-Manifest", hash(mf));
        int start = 0;
        Set<String> seen = new HashSet<>();
        for (int i = 0; i + 3 < mf.length; i++) {
            if (mf[i] != '\r' || mf[i+1] != '\n' || mf[i+2] != '\r' || mf[i+3] != '\n') continue;
            int end = i + 4;
            byte[] section = Arrays.copyOfRange(mf, start, end);
            if (start == 0) {
                sf.getMainAttributes().putValue("SHA-256-Digest-Manifest-Main-Attributes", hash(section));
            } else {
                Manifest parsed = new Manifest(new ByteArrayInputStream(section));
                String name = parsed.getMainAttributes().getValue("Name");
                if (name == null || !expected.contains(name) || !seen.add(name))
                    throw new IOException("Invalid manifest section");
                Attributes attributes = new Attributes();
                attributes.putValue(DIGEST, hash(section));
                sf.getEntries().put(name, attributes);
            }
            start = end;
            i = end - 1;
        }
        if (start != mf.length || !seen.equals(expected)) throw new IOException("Incomplete manifest sections");
        byte[] bytes = serialize(sf);
        // JAR verifiers historically require padding when the SF length is
        // an exact multiple of 1024 bytes (JDK jarsigner uses the same rule).
        if (bytes.length % 1024 == 0) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            out.write(bytes);
            out.write('\r');
            out.write('\n');
            bytes = out.toByteArray();
        }
        return bytes;
    }

    private static byte[] signatureBlock(byte[] sf, PrivateKey key, List<X509Certificate> certificates)
            throws GeneralSecurityException {
        try {
            BouncyCastleProvider provider = new BouncyCastleProvider();
            CMSSignedDataGenerator generator = new CMSSignedDataGenerator();
            generator.addCertificates(new JcaCertStore(certificates));
            generator.addSignerInfoGenerator(new JcaSignerInfoGeneratorBuilder(
                new JcaDigestCalculatorProviderBuilder().setProvider(provider).build())
                .setDirectSignature(true)
                .build(new JcaContentSignerBuilder("SHA256withRSA").setProvider(provider).build(key), certificates.get(0)));
            return generator.generate(new CMSProcessableByteArray(sf), false).toASN1Structure().getEncoded("DER");
        } catch (Exception e) {
            throw new GeneralSecurityException("Cannot generate AAB signature block", e);
        }
    }

    /** Read every entry to completion; JAR verification is lazy. */
    static void verify(File signed, X509Certificate expected, Set<String> names)
            throws IOException, GeneralSecurityException {
        try (JarFile jar = new JarFile(signed, true)) {
            Manifest manifest = jar.getManifest();
            if (manifest == null || !manifest.getEntries().keySet().equals(names))
                throw new GeneralSecurityException("Incorrect signed AAB manifest");
            Set<String> seen = new HashSet<>();
            Enumeration<JarEntry> entries = jar.entries();
            while (entries.hasMoreElements()) {
                JarEntry entry = entries.nextElement();
                String name = entry.getName();
                if (entry.isDirectory() || MF.equals(name) || SF.equals(name) || RSA.equals(name)) continue;
                if (!names.contains(name) || !seen.add(name))
                    throw new GeneralSecurityException("Unexpected signed AAB entry");
                try (InputStream input = jar.getInputStream(entry)) {
                    transfer(input, null, null, entry.getSize());
                }
                Certificate[] chain = entry.getCertificates();
                if (chain == null || chain.length == 0 || !Arrays.equals(expected.getEncoded(), chain[0].getEncoded()))
                    throw new GeneralSecurityException("AAB entry lacks expected signature: " + name);
            }
            if (!seen.equals(names) || jar.getJarEntry(SF) == null || jar.getJarEntry(RSA) == null)
                throw new GeneralSecurityException("Incomplete signed bundle");
        } catch (SecurityException e) {
            throw new GeneralSecurityException("AAB signature verification failed", e);
        }
    }

    private static void transfer(InputStream in, OutputStream out, MessageDigest digest, long expected) throws IOException {
        byte[] buffer = new byte[32768];
        long count = 0;
        int n;
        while ((n = in.read(buffer)) != -1) {
            count += n;
            if (count > expected) throw new IOException("Bundle entry exceeds declared size");
            if (out != null) out.write(buffer, 0, n);
            if (digest != null) digest.update(buffer, 0, n);
        }
        if (count != expected) throw new IOException("Truncated bundle entry");
    }

    private static void write(ZipOutputStream out, String name, byte[] bytes) throws IOException {
        out.putNextEntry(new ZipEntry(name));
        out.write(bytes);
        out.closeEntry();
    }

    private static String hex(byte[] bytes) {
        StringBuilder out = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) {
            out.append(Character.forDigit((b >>> 4) & 15, 16));
            out.append(Character.forDigit(b & 15, 16));
        }
        return out.toString();
    }
}
