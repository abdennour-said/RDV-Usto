package dao;

import model.User;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import testsupport.TestDatabase;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

/** Sign-in with Touch ID: the token of a trusted Mac, and when it stops working (test database). */
@DisplayName("Touch ID : jeton de l'appareil de confiance")
class TrustedDeviceDaoTest {
    private static final TrustedDeviceDao devices = new TrustedDeviceDao();
    private static final String MAC = "Mac de test";

    @BeforeAll
    static void database() throws Exception {
        TestDatabase.prepare();
    }

    @Test
    @DisplayName("Le jeton ouvre le bon compte ; la base ne garde que son empreinte SHA-256")
    void tokenSignsIn() throws Exception {
        int student = TestDatabase.student("Touch Un");
        String token = devices.enroll(student, MAC);
        assertTrue(token.length() >= 40, "a long random token");
        Optional<User> u = devices.userForToken(token);
        assertTrue(u.isPresent());
        assertEquals(student, u.get().id());
        assertTrue(devices.isEnrolled(student, MAC));
        String same = "UPDATE trusted_devices SET device_name = device_name WHERE token_hash = ?";   // counts the matching rows
        assertEquals(0, TestDatabase.exec(same, token), "the token itself is never stored");
        assertEquals(1, TestDatabase.exec(same, TrustedDeviceDao.hash(token)), "only its SHA-256 hash");
        assertTrue(devices.userForToken(token + "x").isEmpty(), "a wrong token opens nothing");
        assertTrue(devices.userForToken("").isEmpty());
    }

    @Test
    @DisplayName("Réactiver sur le même Mac remplace l'ancien jeton")
    void enrollAgainReplaces() throws Exception {
        int student = TestDatabase.student("Touch Deux");
        String first = devices.enroll(student, MAC);
        String second = devices.enroll(student, MAC);
        assertTrue(devices.userForToken(first).isEmpty());
        assertTrue(devices.userForToken(second).isPresent());
    }

    @Test
    @DisplayName("Désactiver Touch ID rend le jeton inutilisable")
    void revokeStops() throws Exception {
        int student = TestDatabase.student("Touch Trois");
        String token = devices.enroll(student, MAC);
        devices.revoke(student, MAC);
        assertTrue(devices.userForToken(token).isEmpty());
        assertFalse(devices.isEnrolled(student, MAC));
    }

    @Test
    @DisplayName("Changer son mot de passe désactive Touch ID sur tous les Mac")
    void passwordChangeRevokes() throws Exception {
        int student = TestDatabase.student("Touch Quatre");
        UserDao users = new UserDao();
        users.setOwnPassword(student, "Ancien123");
        String a = devices.enroll(student, MAC), b = devices.enroll(student, "Autre Mac");
        assertTrue(users.changePassword(student, "Ancien123", "Nouveau456"));
        assertTrue(devices.userForToken(a).isEmpty());
        assertTrue(devices.userForToken(b).isEmpty());
    }

    @Test
    @DisplayName("Un mot de passe réinitialisé par l'administration désactive Touch ID")
    void resetRevokes() throws Exception {
        int student = TestDatabase.student("Touch Cinq");
        String token = devices.enroll(student, MAC);
        assertNotNull(new AdminDao().resetToTemporary(student));
        assertTrue(devices.userForToken(token).isEmpty());
    }

    @Test
    @DisplayName("Un compte désactivé ne s'ouvre plus avec Touch ID")
    void inactiveAccount() throws Exception {
        int student = TestDatabase.student("Touch Six");
        String token = devices.enroll(student, MAC);
        TestDatabase.exec("UPDATE users SET active = FALSE WHERE id = ?", student);
        assertTrue(devices.userForToken(token).isEmpty());
    }
}
