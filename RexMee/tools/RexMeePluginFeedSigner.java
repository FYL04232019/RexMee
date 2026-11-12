import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyStore;
import java.security.MessageDigest;
import java.security.PrivateKey;
import java.security.Signature;
import java.security.cert.Certificate;
import java.util.Base64;

/**
 * Main-only GitHub Actions signing stage. Uses the original fixed RexMee APK
 * signing identity as an official FEED authorization (NOT an extension plugin
 * publisher signature). Private material never appears in the repository,
 * APK assets, site or logs. Fail if the installed APK trust root would differ.
 */
public final class RexMeePluginFeedSigner {
    private static final String PIN =
        "b1484335df902d83ab84f1879798e82f9fbe9b3fb7f75b0bb52dcc1f9208ae7b";

    private static String getenv(String name) {
        String value = System.getenv(name);
        if (value == null || value.isEmpty()) {
            throw new IllegalArgumentException("Missing signing input: " + name);
        }
        return value;
    }

    private static String digest(byte[] bytes) throws Exception {
        byte[] sum = MessageDigest.getInstance("SHA-256").digest(bytes);
        StringBuilder hex = new StringBuilder();
        for (byte b : sum) hex.append(String.format("%02x", b & 0xff));
        return hex.toString();
    }

    public static void main(String[] args) throws Exception {
        if (args.length != 3) {
            throw new IllegalArgumentException("Required: keystore.p12 feed.json feed.sig");
        }
        String alias = getenv("REXMEE_KEY_ALIAS");
        if (!"rexmee-release".equals(alias)) {
            throw new IllegalArgumentException("Unexpected APK signing alias");
        }
        char[] password = getenv("REXMEE_KEYSTORE_PASSWORD").toCharArray();
        char[] keyPassword = getenv("REXMEE_KEY_PASSWORD").toCharArray();
        KeyStore store = KeyStore.getInstance("PKCS12");
        try (var input = Files.newInputStream(Path.of(args[0]))) {
            store.load(input, password);
        }
        Certificate certificate = store.getCertificate(alias);
        if (certificate == null || !digest(certificate.getEncoded()).equals(PIN)) {
            throw new IllegalArgumentException("Feed signer differs from fixed APK signer");
        }
        PrivateKey key = (PrivateKey) store.getKey(alias, keyPassword);
        if (key == null) throw new IllegalArgumentException("Missing official signing key");
        String algorithm = switch (key.getAlgorithm().toUpperCase()) {
            case "RSA" -> "SHA256withRSA";
            case "EC", "ECDSA" -> "SHA256withECDSA";
            default -> throw new IllegalArgumentException("Unsupported signing key algorithm");
        };
        byte[] original = Files.readAllBytes(Path.of(args[1]));
        if (original.length == 0 || original.length > 96 * 1024) {
            throw new IllegalArgumentException("Catalog payload length invalid");
        }
        Signature signature = Signature.getInstance(algorithm);
        signature.initSign(key);
        signature.update(original);
        byte[] signed = signature.sign();
        Files.writeString(Path.of(args[2]),
            Base64.getEncoder().encodeToString(signed) + "\n", StandardCharsets.US_ASCII);
        Signature verified = Signature.getInstance(algorithm);
        verified.initVerify(certificate.getPublicKey());
        verified.update(original);
        if (!verified.verify(signed)) throw new IllegalStateException("Feed self-check failed");
        System.out.println("PASS: online feed signed by fixed RexMee APK identity");
    }
}
