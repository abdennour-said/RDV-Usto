package ui.common;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("Langues : traductions et textes de la base")
class I18nTest {

    @AfterEach
    void backToFrench() {
        I18n.set(I18n.Language.FR);
    }

    @Test
    @DisplayName("Un texte de l'interface est traduit en anglais et en arabe")
    void interfaceText() {
        I18n.set(I18n.Language.EN);
        assertEquals("Previous", I18n.t("Précédent"));
        I18n.set(I18n.Language.AR);
        assertEquals("السابق", I18n.t("Précédent"));
    }

    @Test
    @DisplayName("Un nom de service est traduit, un texte inconnu reste en français")
    void dataText() {
        I18n.set(I18n.Language.AR);
        assertEquals("مخابر الإعلام الآلي", I18n.data("Laboratoires informatiques"));
        I18n.set(I18n.Language.EN);
        assertEquals("Bloc Z", I18n.data("Bloc Z"));
        I18n.set(I18n.Language.FR);
        assertEquals("Laboratoires informatiques", I18n.data("Laboratoires informatiques"));
    }

    @Test
    @DisplayName("Un texte français dans l'interface arabe garde son point à la fin")
    void latinTextInArabic() {
        I18n.set(I18n.Language.AR);
        assertTrue(I18n.latinInRtl("Bloc A.").startsWith("‎"));
        assertEquals("مرحبا.", I18n.latinInRtl("مرحبا."), "Arabic text is left as it is");
    }

    @Test
    @DisplayName("Les fichiers anglais et arabe traduisent exactement les mêmes textes")
    void sameKeysInBothFiles() throws Exception {
        assertEquals(keys("/i18n/en.txt"), keys("/i18n/ar.txt"));
    }

    private Set<String> keys(String file) throws Exception {
        Set<String> keys = new HashSet<>();
        try (BufferedReader r = new BufferedReader(new InputStreamReader(getClass().getResourceAsStream(file), StandardCharsets.UTF_8))) {
            for (String line; (line = r.readLine()) != null; ) {
                if (!line.startsWith("#") && line.contains("\t")) keys.add(line.substring(0, line.indexOf('\t')));
            }
        }
        return keys;
    }
}
