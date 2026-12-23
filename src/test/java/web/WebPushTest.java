package web;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.security.KeyPair;
import java.util.Base64;

import static org.junit.jupiter.api.Assertions.*;

/** Web Push encryption and the addresses the server agrees to send to. */
@DisplayName("Rappels sur téléphone (Web Push)")
class WebPushTest {
    private static byte[] b(String s) { return Base64.getUrlDecoder().decode(s); }

    @Test
    @DisplayName("Le chiffrement donne exactement l'exemple de la RFC 8291")
    void rfc8291Example() throws Exception {
        KeyPair server = WebPush.keyPair(b("yfWPiYE-n46HLnH0KqZOF1fJJU3MYrct3AELtAQ-oRw"),
                b("BP4z9KsN6nGRTbVYI_c7VJSPQTBtkgcy27mlmlMoZIIgDll6e3vCYLocInmYWAmS6TlzAC8wEqKK6PBru3jl7A8"));
        byte[] body = WebPush.encrypt(b("V2hlbiBJIGdyb3cgdXAsIEkgd2FudCB0byBiZSBhIHdhdGVybWVsb24"),
                b("BCVxsr7N_eNgVRqvHtD0zTZsEc6-VV-JvLexhqUzORcxaOzi6-AYWXvTBHm4bjyPjs7Vd8pZGH6SRpkNtoIAiw4"),
                b("BTBZMqHH6r4Tts7J_aSIgg"), b("DGv6ra1nlYgDCS1FRnbzlw"), server);
        String expected = "DGv6ra1nlYgDCS1FRnbzlwAAEABBBP4z9KsN6nGRTbVYI_c7VJSPQTBtkgcy27mlmlMoZIIgDll6e3vCYLocInmYWAmS6TlzAC8wEqKK6PBru3jl7A8";
        byte[] header = b(expected);
        byte[] cipher = b("8pfeW0KbunFT06SuDKoJH9Ql87S1QUrdirN6GcG7sFz1y1sqLgVi1VhjVkHsUoEsbI_0LpXMuGvnzQ");
        assertArrayEquals(header, java.util.Arrays.copyOfRange(body, 0, header.length), "header (salt, 4096, key)");
        assertArrayEquals(cipher, java.util.Arrays.copyOfRange(body, header.length, body.length), "ciphertext");
    }

    @Test
    @DisplayName("Seuls les services de notification connus sont acceptés")
    void onlyKnownPushServices() {
        assertTrue(WebPush.allowedEndpoint("https://web.push.apple.com/QGuQyavXutnMH-abc"));
        assertTrue(WebPush.allowedEndpoint("https://fcm.googleapis.com/fcm/send/abc"));
        assertTrue(WebPush.allowedEndpoint("https://updates.push.services.mozilla.com/wpush/v2/abc"));
        assertFalse(WebPush.allowedEndpoint("http://web.push.apple.com/abc"), "not https");
        assertFalse(WebPush.allowedEndpoint("https://127.0.0.1/abc"));
        assertFalse(WebPush.allowedEndpoint("https://evil.com/?x=push.apple.com"));
        assertFalse(WebPush.allowedEndpoint("https://push.apple.com.evil.com/abc"));
        assertFalse(WebPush.allowedEndpoint("https://web.push.apple.com:8080/abc"), "other port");
        assertFalse(WebPush.allowedEndpoint("not a url"));
    }
}
