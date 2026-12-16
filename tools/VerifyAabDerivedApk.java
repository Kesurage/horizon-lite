package org.love2d.android;

import com.android.apksig.ApkVerifier;
import java.io.File;
import java.io.FileInputStream;
import java.security.KeyStore;
import java.security.MessageDigest;
import java.security.cert.Certificate;
import java.security.cert.X509Certificate;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;

/** Host-only CI verification; no SDK verifier is added to the editor. */
public final class VerifyAabDerivedApk {
    public static void main(String[] args) throws Exception {
        if (args.length != 2) throw new IllegalArgumentException("Expected APK and test PKCS12 paths");
        char[] password = "offline-aab-test-only-pass".toCharArray();
        try {
            KeyStore store = KeyStore.getInstance("PKCS12");
            try (FileInputStream in = new FileInputStream(args[1])) {
                store.load(in, password);
            }
            Certificate expected = store.getCertificate("game-key");
            if (expected == null) throw new AssertionError("Missing disposable game certificate");
            ApkVerifier.Result result = new ApkVerifier.Builder(new File(args[0])).build().verify();
            if (!result.isVerified())
                throw new AssertionError("Derived APK signature invalid: " + result.getErrors());
            List<X509Certificate> signers = result.getSignerCertificates();
            if (signers.size() != 1)
                throw new AssertionError("Expected exactly one APK signer, found " + signers.size());
            byte[] expectedBytes = expected.getEncoded();
            byte[] actualBytes = signers.get(0).getEncoded();
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            System.out.println("Expected game certificate SHA-256: " + HexFormat.of().formatHex(digest.digest(expectedBytes)));
            System.out.println("Verified APK certificate SHA-256: " + HexFormat.of().formatHex(digest.digest(actualBytes)));
            if (!Arrays.equals(expectedBytes, actualBytes))
                throw new AssertionError("Derived APK certificate differs from game key");
            System.out.println("Verified derived APK uses the original game certificate");
        } finally {
            Arrays.fill(password, '\0');
        }
    }
}
