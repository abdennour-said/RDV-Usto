package web;

import com.fasterxml.jackson.databind.JsonNode;
import dao.PasskeyDao;
import dao.PlatformDao;
import model.User;
import ui.common.I18n;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.MessageDigest;
import java.security.PublicKey;
import java.security.SecureRandom;
import java.security.Signature;
import java.security.spec.X509EncodedKeySpec;
import java.util.Arrays;
import java.util.Base64;
import java.util.Iterator;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

import static web.Views.map;

/**
 * Face ID sign-in on the phone with a passkey (WebAuthn). The phone makes a key pair whose private half
 * never leaves it and is unlocked by Face ID; the server keeps the public half. To sign in, the server sends
 * a random challenge, the phone signs it after Face ID, and the server checks: the challenge is one it sent
 * (once, within 2 minutes), the page is this site, Face ID really verified the person, and the signature
 * matches the saved public key. Works on HTTPS addresses (the tunnel) and on localhost.
 */
final class PasskeyApi {
    private PasskeyApi() {}

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final Map<String, Long> CHALLENGES = new ConcurrentHashMap<>();
    private static final long TTL_MS = 2 * 60 * 1000L;
    private static final PasskeyDao dao = new PasskeyDao();
    private static final Base64.Decoder B64 = Base64.getUrlDecoder();
    private static final Base64.Encoder B64OUT = Base64.getUrlEncoder().withoutPadding();

    static Object handle(WebRequest r) throws Exception {
        switch (r.method + " " + r.path) {
            case "POST /passkey/challenge": return challenge(r);
            case "POST /passkey/register":  return register(r);
            case "POST /passkey/login":     return login(r);
            case "POST /passkey/remove": {
                User me = r.user();
                dao.remove(r.text("id", 400), me.id());
                return null;
            }
            case "GET /passkey/status": {
                User me = r.user();
                String id = r.opt("id");
                return map("enabled", id != null && dao.has(id, me.id()));
            }
            default: return WebServer.NOT_MINE;
        }
    }

    /** The site's name for passkeys: the address's host, without the port. */
    private static String rpId(WebRequest r) {
        String host = r.exchange.getRequestHeaders().getFirst("Host");
        if (host == null) throw WebError.bad(I18n.t("Requête invalide."));
        host = host.trim().toLowerCase();
        if (host.startsWith("[")) return host.substring(0, host.indexOf(']') + 1);
        int colon = host.indexOf(':');
        return colon >= 0 ? host.substring(0, colon) : host;
    }

    private static Object challenge(WebRequest r) {
        long now = System.currentTimeMillis();
        for (Iterator<Map.Entry<String, Long>> it = CHALLENGES.entrySet().iterator(); it.hasNext(); ) {
            if (it.next().getValue() < now) it.remove();
        }
        if (CHALLENGES.size() > 5000) throw WebError.bad(I18n.t("Réessayez dans un instant."));
        byte[] c = new byte[32];
        RANDOM.nextBytes(c);
        String challenge = B64OUT.encodeToString(c);
        CHALLENGES.put(challenge, now + TTL_MS);
        return map("challenge", challenge, "rpId", rpId(r));
    }

    /** Checks what the phone says it signed: type, challenge (used once), and this site's address. */
    private static JsonNode clientData(WebRequest r, byte[] json, String type) throws Exception {
        JsonNode c = WebServer.JSON.readTree(json);
        if (!type.equals(c.path("type").asText())) throw refused();
        Long until = CHALLENGES.remove(c.path("challenge").asText(""));
        if (until == null || until < System.currentTimeMillis()) throw WebError.bad(I18n.t("Le délai est dépassé : réessayez."));
        String origin = c.path("origin").asText("");
        String host = rpId(r);
        boolean ok = origin.equals("https://" + host)
                || (host.equals("localhost") && origin.matches("http://localhost(:\\d+)?"));
        if (!ok) throw refused();
        return c;
    }

    /** The authenticator's data: right site, the person was there (UP) and verified by Face ID (UV). */
    private static long checkAuthData(WebRequest r, byte[] auth) throws Exception {
        if (auth.length < 37) throw refused();
        byte[] rpHash = MessageDigest.getInstance("SHA-256").digest(rpId(r).getBytes(StandardCharsets.UTF_8));
        if (!Arrays.equals(rpHash, Arrays.copyOfRange(auth, 0, 32))) throw refused();
        int flags = auth[32] & 0xFF;
        if ((flags & 0x01) == 0 || (flags & 0x04) == 0) throw refused();
        return ByteBuffer.wrap(auth, 33, 4).getInt() & 0xFFFFFFFFL;
    }

    private static Object register(WebRequest r) throws Exception {
        User me = r.user();
        String id = r.text("id", 400);
        if (r.integer("alg") != -7) throw WebError.bad(I18n.t("Ce téléphone ne permet pas Face ID ici."));
        byte[] spki = B64.decode(r.text("publicKey", 2000));
        KeyFactory.getInstance("EC").generatePublic(new X509EncodedKeySpec(spki));   // a real P-256 key
        clientData(r, B64.decode(r.text("clientData", 4000)), "webauthn.create");
        long count = checkAuthData(r, B64.decode(r.text("authData", 4000)));
        dao.add(id, me.id(), spki, count, r.optText("device", 120));
        return null;
    }

    private static Object login(WebRequest r) throws Exception {
        String id = r.text("id", 400);
        byte[] client = B64.decode(r.text("clientData", 4000));
        byte[] auth = B64.decode(r.text("authData", 4000));
        byte[] sig = B64.decode(r.text("signature", 1000));
        Optional<PasskeyDao.Passkey> found = dao.find(id);
        if (found.isEmpty()) throw WebError.bad(I18n.t("Face ID n'est plus actif pour ce compte : connectez-vous avec le mot de passe."));
        clientData(r, client, "webauthn.get");
        long count = checkAuthData(r, auth);
        PasskeyDao.Passkey key = found.get();
        PublicKey pub = KeyFactory.getInstance("EC").generatePublic(new X509EncodedKeySpec(key.publicKey()));
        Signature s = Signature.getInstance("SHA256withECDSA");
        s.initVerify(pub);
        s.update(auth);
        s.update(MessageDigest.getInstance("SHA-256").digest(client));
        if (!s.verify(sig)) throw refused();
        if (count != 0 || key.signCount() != 0) {               // a copied key would repeat an old counter
            if (count <= key.signCount()) throw refused();
        }
        User user = dao.activeUser(key.userId()).orElseThrow(() -> WebError.bad(I18n.t("Ce compte est désactivé.")));
        dao.used(id, count);
        return AccountApi.startSession(r, user, new PlatformDao().settingsOrDefaults(), "Face ID");
    }

    private static WebError refused() {
        return WebError.bad(I18n.t("Face ID n'a pas pu être vérifié. Connectez-vous avec le mot de passe."));
    }
}
