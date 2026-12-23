package web;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.math.BigInteger;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.AlgorithmParameters;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.SecureRandom;
import java.security.Signature;
import java.security.interfaces.ECPrivateKey;
import java.security.interfaces.ECPublicKey;
import java.security.spec.ECGenParameterSpec;
import java.security.spec.ECParameterSpec;
import java.security.spec.ECPoint;
import java.security.spec.ECPrivateKeySpec;
import java.security.spec.ECPublicKeySpec;
import java.time.Duration;
import java.util.Arrays;
import java.util.Base64;
import java.util.Properties;
import javax.crypto.Cipher;
import javax.crypto.KeyAgreement;
import javax.crypto.Mac;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * Web Push: a message sent to a phone through its push service (Apple, Google, Mozilla), shown even when
 * the app is closed. Only JDK classes are used (Maven runs offline on this machine).
 * <ul>
 *   <li>the server proves who it is with its own key pair (VAPID, RFC 8292), kept in ~/.rdv-usto/vapid.properties
 *       (readable by its owner only); the public half is given to the phone when it subscribes;</li>
 *   <li>the message is encrypted for that phone only (RFC 8291, "aes128gcm"): the push service carries it but
 *       cannot read it.</li>
 * </ul>
 */
public final class WebPush {
    private WebPush() {}

    private static final Base64.Decoder B64 = Base64.getUrlDecoder();
    private static final Base64.Encoder B64OUT = Base64.getUrlEncoder().withoutPadding();
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();

    /** Push services the server agrees to send to: a phone cannot make the server call any other address. */
    private static final String[] PUSH_HOSTS = {
        ".push.apple.com", "fcm.googleapis.com", "updates.push.services.mozilla.com",
        "push.services.mozilla.com", ".notify.windows.com"
    };

    private static KeyPair vapid;

    // =====================================================================
    // the server's key pair (VAPID)
    // =====================================================================

    /** The server's public key (65 bytes, base64url): the phone needs it to subscribe. */
    public static synchronized String publicKey() throws Exception {
        return B64OUT.encodeToString(uncompressed((ECPublicKey) keys().getPublic()));
    }

    private static synchronized KeyPair keys() throws Exception {
        if (vapid != null) return vapid;
        Path file = Path.of(System.getProperty("user.home"), ".rdv-usto", "vapid.properties");
        Properties p = new Properties();
        if (Files.exists(file)) {
            try (InputStream in = Files.newInputStream(file)) { p.load(in); }
        }
        if (p.getProperty("private") == null || p.getProperty("public") == null) {
            KeyPairGenerator g = KeyPairGenerator.getInstance("EC");
            g.initialize(new ECGenParameterSpec("secp256r1"), RANDOM);
            KeyPair k = g.generateKeyPair();
            p.setProperty("private", B64OUT.encodeToString(unsigned(((ECPrivateKey) k.getPrivate()).getS(), 32)));
            p.setProperty("public", B64OUT.encodeToString(uncompressed((ECPublicKey) k.getPublic())));
            Files.createDirectories(file.getParent());
            try (OutputStream out = Files.newOutputStream(file)) {
                p.store(out, "RDV USTO: the phone server's key for reminders (Web Push). Keep it private.");
            }
            try {
                Files.setPosixFilePermissions(file, PosixFilePermissions.fromString("rw-------"));
            } catch (UnsupportedOperationException ignored) {
                // not a Unix file system
            }
        }
        vapid = keyPair(B64.decode(p.getProperty("private")), B64.decode(p.getProperty("public")));
        return vapid;
    }

    // =====================================================================
    // checking and sending
    // =====================================================================

    /** Whether this address belongs to a known push service (https only). */
    public static boolean allowedEndpoint(String endpoint) {
        try {
            URI u = URI.create(endpoint);
            if (!"https".equals(u.getScheme()) || u.getHost() == null || u.getUserInfo() != null) return false;
            if (u.getPort() != -1 && u.getPort() != 443) return false;
            String host = u.getHost().toLowerCase();
            for (String h : PUSH_HOSTS) {
                if (h.startsWith(".") ? host.endsWith(h) : host.equals(h)) return true;
            }
            return false;
        } catch (Exception e) {
            return false;
        }
    }

    /** What happened to one message. GONE: the phone no longer accepts messages (forget it). */
    public enum Result { SENT, GONE, FAILED }

    /**
     * Sends one encrypted message. {@code ttlSeconds}: how long the push service keeps it if the phone is
     * off (a reminder is useless after the appointment). {@code contact}: https or mailto address of the
     * sender, required by Apple.
     */
    public static Result send(String endpoint, String p256dh, String auth, String json, int ttlSeconds, String contact) {
        if (!allowedEndpoint(endpoint)) return Result.GONE;
        try {
            byte[] body = encrypt(json.getBytes(StandardCharsets.UTF_8), B64.decode(p256dh), B64.decode(auth),
                    randomBytes(16), null);
            URI u = URI.create(endpoint);
            String audience = u.getScheme() + "://" + u.getHost();
            HttpRequest req = HttpRequest.newBuilder(u)
                    .timeout(Duration.ofSeconds(15))
                    .header("TTL", String.valueOf(Math.max(60, ttlSeconds)))
                    .header("Urgency", "high")
                    .header("Content-Encoding", "aes128gcm")
                    .header("Content-Type", "application/octet-stream")
                    .header("Authorization", "vapid t=" + jwt(audience, contact) + ", k=" + publicKey())
                    .POST(HttpRequest.BodyPublishers.ofByteArray(body))
                    .build();
            int status = HTTP.send(req, HttpResponse.BodyHandlers.discarding()).statusCode();
            if (status == 404 || status == 410) return Result.GONE;
            if (status >= 200 && status < 300) return Result.SENT;
            System.err.println("Web Push refused by " + u.getHost() + ": HTTP " + status);
            return Result.FAILED;
        } catch (IOException | InterruptedException e) {
            System.err.println("Web Push not sent: " + e.getMessage());
            return Result.FAILED;
        } catch (Exception e) {
            e.printStackTrace();
            return Result.FAILED;
        }
    }

    /** The VAPID token: ES256 signature over {aud, exp (12 h), sub}. */
    private static String jwt(String audience, String contact) throws Exception {
        String header = B64OUT.encodeToString("{\"typ\":\"JWT\",\"alg\":\"ES256\"}".getBytes(StandardCharsets.UTF_8));
        long exp = System.currentTimeMillis() / 1000 + 12 * 3600;
        String claims = "{\"aud\":\"" + audience + "\",\"exp\":" + exp + ",\"sub\":\"" + contact.replace("\"", "") + "\"}";
        String payload = B64OUT.encodeToString(claims.getBytes(StandardCharsets.UTF_8));
        Signature s = Signature.getInstance("SHA256withECDSAinP1363Format");
        s.initSign(keys().getPrivate());
        s.update((header + "." + payload).getBytes(StandardCharsets.US_ASCII));
        return header + "." + payload + "." + B64OUT.encodeToString(s.sign());
    }

    // =====================================================================
    // encryption (RFC 8291, content coding aes128gcm, one record)
    // =====================================================================

    /**
     * Encrypts {@code plain} for the phone whose public key is {@code uaPublic} (65 bytes) and secret
     * {@code authSecret} (16 bytes). {@code salt} and {@code sender} (a new key pair each time when null)
     * are parameters only so that the RFC's example can be checked in a test.
     */
    static byte[] encrypt(byte[] plain, byte[] uaPublic, byte[] authSecret, byte[] salt, KeyPair sender) throws Exception {
        if (sender == null) {
            KeyPairGenerator g = KeyPairGenerator.getInstance("EC");
            g.initialize(new ECGenParameterSpec("secp256r1"), RANDOM);
            sender = g.generateKeyPair();
        }
        byte[] asPublic = uncompressed((ECPublicKey) sender.getPublic());
        KeyAgreement ka = KeyAgreement.getInstance("ECDH");
        ka.init(sender.getPrivate());
        ka.doPhase(publicKey(uaPublic), true);
        byte[] ecdhSecret = ka.generateSecret();

        // IKM = HKDF(auth_secret, ecdh_secret, "WebPush: info" || 0x00 || ua_public || as_public, 32)
        byte[] keyInfo = concat("WebPush: info\0".getBytes(StandardCharsets.US_ASCII), uaPublic, asPublic);
        byte[] ikm = expand(hmac(authSecret, ecdhSecret), keyInfo, 32);
        byte[] prk = hmac(salt, ikm);
        byte[] cek = expand(prk, "Content-Encoding: aes128gcm\0".getBytes(StandardCharsets.US_ASCII), 16);
        byte[] nonce = expand(prk, "Content-Encoding: nonce\0".getBytes(StandardCharsets.US_ASCII), 12);

        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(cek, "AES"), new GCMParameterSpec(128, nonce));
        byte[] cipher = c.doFinal(concat(plain, new byte[] {2}));     // 0x02: last (and only) record

        ByteBuffer header = ByteBuffer.allocate(16 + 4 + 1 + asPublic.length);
        header.put(salt).putInt(4096).put((byte) asPublic.length).put(asPublic);
        return concat(header.array(), cipher);
    }

    /** HKDF-Expand for one block (length ≤ 32). */
    private static byte[] expand(byte[] prk, byte[] info, int length) throws Exception {
        return Arrays.copyOf(hmac(prk, concat(info, new byte[] {1})), length);
    }

    private static byte[] hmac(byte[] key, byte[] data) throws Exception {
        Mac m = Mac.getInstance("HmacSHA256");
        m.init(new SecretKeySpec(key, "HmacSHA256"));
        return m.doFinal(data);
    }

    // =====================================================================
    // keys as bytes
    // =====================================================================

    private static ECParameterSpec p256() throws Exception {
        AlgorithmParameters a = AlgorithmParameters.getInstance("EC");
        a.init(new ECGenParameterSpec("secp256r1"));
        return a.getParameterSpec(ECParameterSpec.class);
    }

    /** 0x04 || X || Y */
    static byte[] uncompressed(ECPublicKey k) {
        return concat(new byte[] {4}, unsigned(k.getW().getAffineX(), 32), unsigned(k.getW().getAffineY(), 32));
    }

    static ECPublicKey publicKey(byte[] point) throws Exception {
        if (point.length != 65 || point[0] != 4) throw new IllegalArgumentException("bad public key");
        ECPoint w = new ECPoint(new BigInteger(1, Arrays.copyOfRange(point, 1, 33)), new BigInteger(1, Arrays.copyOfRange(point, 33, 65)));
        return (ECPublicKey) KeyFactory.getInstance("EC").generatePublic(new ECPublicKeySpec(w, p256()));
    }

    static KeyPair keyPair(byte[] privateD, byte[] publicPoint) throws Exception {
        ECPrivateKey priv = (ECPrivateKey) KeyFactory.getInstance("EC")
                .generatePrivate(new ECPrivateKeySpec(new BigInteger(1, privateD), p256()));
        return new KeyPair(publicKey(publicPoint), priv);
    }

    private static byte[] unsigned(BigInteger n, int size) {
        byte[] b = n.toByteArray();
        if (b.length == size) return b;
        byte[] out = new byte[size];
        if (b.length > size) System.arraycopy(b, b.length - size, out, 0, size);      // leading sign byte
        else System.arraycopy(b, 0, out, size - b.length, b.length);
        return out;
    }

    private static byte[] randomBytes(int n) {
        byte[] b = new byte[n];
        RANDOM.nextBytes(b);
        return b;
    }

    private static byte[] concat(byte[]... parts) {
        int len = 0;
        for (byte[] p : parts) len += p.length;
        byte[] out = new byte[len];
        int at = 0;
        for (byte[] p : parts) { System.arraycopy(p, 0, out, at, p.length); at += p.length; }
        return out;
    }
}
