package ui.assistant;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("Assistant vocal : oui / non et texte lu à voix haute")
class VoiceAssistantTest {

    @Test
    @DisplayName("Comprend « oui » en français, anglais, arabe et darija")
    void yes() {
        for (String s : new String[]{"Oui, c'est bon.", "ouais", "Yes please", "نعم", "ايه", "d'accord"}) {
            assertEquals(Boolean.TRUE, ChatView.yesOrNo(s), s);
        }
    }

    @Test
    @DisplayName("Comprend « non »")
    void no() {
        for (String s : new String[]{"Non merci.", "no", "Annule", "لا، ألغِ"}) {
            assertEquals(Boolean.FALSE, ChatView.yesOrNo(s), s);
        }
    }

    @Test
    @DisplayName("Une phrase qui n'est ni oui ni non")
    void neither() {
        assertNull(ChatView.yesOrNo("mardi à dix heures"));
    }

    @Test
    @DisplayName("Le texte lu à voix haute n'a ni Markdown ni symboles")
    void speechText() {
        String s = VoiceOutput.forSpeech("**Scolarité** · jeudi\n- 10:00\n- 10:30");
        assertFalse(s.contains("*") || s.contains("·") || s.contains("- "), s);
        assertTrue(s.contains("Scolarité") && s.contains("10:30"), s);
    }
}
