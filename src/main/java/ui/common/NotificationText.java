package ui.common;

import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Notifications are stored in French (one sentence written when the event happened, see NotificationDao).
 * This class recognizes each kind of sentence and rewrites it in the interface language, keeping the
 * values (names, dates, references). A sentence it does not recognize is shown as stored.
 */
public final class NotificationText {
    private NotificationText() {}

    /** A stored sentence shape, and the French pattern (with {0}, {1}...) that is translated. */
    private record Form(Pattern regex, String frenchPattern) {}

    private static final String V = "(.+?)";                          // a value
    private static final String D = "(\\d{2}/\\d{2})";                // dd/MM
    private static final String H = "(\\d{2}:\\d{2})";                // HH:mm

    private static final List<Form> FORMS = List.of(
        form("Nouveau rendez-vous : " + V + ", le " + D + " à " + H + " \\(" + V + "\\)\\.",
             "Nouveau rendez-vous : {0}, le {1} à {2} ({3})."),
        form(V + " a annulé son rendez-vous du " + D + " à " + H + " \\(" + V + "\\)\\.",
             "{0} a annulé son rendez-vous du {1} à {2} ({3})."),
        form("Nouvelle demande de " + V + " : « " + V + " »\\.",
             "Nouvelle demande de {0} : « {1} »."),
        form("Votre rendez-vous " + V + " \\(" + V + ", " + D + " à " + H + "\\) est confirmé\\.",
             "Votre rendez-vous {0} ({1}, {2} à {3}) est confirmé."),
        form("Votre rendez-vous " + V + " \\(" + V + ", " + D + " à " + H + "\\) a été annulé par le service\\.",
             "Votre rendez-vous {0} ({1}, {2} à {3}) a été annulé par le service."),
        form("Votre rendez-vous " + V + " \\(" + V + ", " + D + " à " + H + "\\) est terminé\\. Merci de votre visite\\.",
             "Votre rendez-vous {0} ({1}, {2} à {3}) est terminé. Merci de votre visite."),
        form("Votre rendez-vous " + V + " \\(" + V + ", " + D + " à " + H + "\\) : vous avez été noté absent\\.",
             "Votre rendez-vous {0} ({1}, {2} à {3}) : vous avez été noté absent."),
        form("Votre rendez-vous " + V + " \\(" + V + ", " + D + " à " + H + "\\) est enregistré : votre justificatif PDF est prêt\\.",
             "Votre rendez-vous {0} ({1}, {2} à {3}) est enregistré : votre justificatif PDF est prêt."),
        form("Rappel : votre rendez-vous " + V + " \\(" + V + "\\) est demain, le " + D + " à " + H + "\\.",
             "Rappel : votre rendez-vous {0} ({1}) est demain, le {2} à {3}."),
        form("Rappel : votre rendez-vous " + V + " \\(" + V + "\\) est aujourd'hui à " + H + "\\.",
             "Rappel : votre rendez-vous {0} ({1}) est aujourd'hui à {2}."),
        form("Votre rendez-vous " + V + " \\(" + V + "\\) est reporté au " + D + " à " + H + "\\.",
             "Votre rendez-vous {0} ({1}) est reporté au {2} à {3}."),
        form("Votre demande « " + V + " » est en cours d'examen\\.(?: Réponse : (.*))?",
             "Votre demande « {0} » est en cours d'examen."),
        form("Votre demande « " + V + " » a été acceptée\\.(?: Réponse : (.*))?",
             "Votre demande « {0} » a été acceptée."),
        form("Votre demande « " + V + " » a été refusée\\.(?: Réponse : (.*))?",
             "Votre demande « {0} » a été refusée."),
        form("Une place s'est libérée le " + D + " au service " + V + "\\. Réservez-la vite dans « Prendre rendez-vous » : elle n'est pas gardée\\.",
             "Une place s'est libérée le {0} au service {1}. Réservez-la vite dans « Prendre rendez-vous » : elle n'est pas gardée."),
        form(V + " \\(support\\) a pris pour vous le rendez-vous " + V + " \\(" + V + ", " + D + " à " + H + "\\)\\.",
             "{0} (support) a pris pour vous le rendez-vous {1} ({2}, {3} à {4})."),
        form(V + " \\(support\\) a annulé votre rendez-vous " + V + " \\(" + V + ", " + D + " à " + H + "\\) à votre demande\\.",
             "{0} (support) a annulé votre rendez-vous {1} ({2}, {3} à {4}) à votre demande."),
        form("Nouveau compte étudiant : " + V + " \\(" + V + "\\)\\.",
             "Nouveau compte étudiant : {0} ({1})."),
        form("Nouvelle demande d'aide " + V + " de " + V + " : « " + V + " »\\.",
             "Nouvelle demande d'aide {0} de {1} : « {2} »."),
        form(V + " a répondu à la demande d'aide " + V + "\\.",
             "{0} a répondu à la demande d'aide {1}."),
        form("Le support a répondu à votre demande d'aide " + V + " « " + V + " »\\.",
             "Le support a répondu à votre demande d'aide {0} « {1} »."),
        form("Votre demande d'aide " + V + " « " + V + " » est résolue\\.",
             "Votre demande d'aide {0} « {1} » est résolue."),
        form("Votre demande d'aide " + V + " a été transmise au service " + V + "\\.",
             "Votre demande d'aide {0} a été transmise au service {1}."),
        form(V + " \\(support\\) a consulté votre compte pour votre demande d'aide " + V + "\\.",
             "{0} (support) a consulté votre compte pour votre demande d'aide {1}."),
        form("Annonce · Administration : (.+)",
             "Annonce · Administration : {0}"),
        form("Annonce · " + V + " : (.+)",
             "Annonce · {0} : {1}")
    );

    private static Form form(String regex, String frenchPattern) {
        return new Form(Pattern.compile(regex, Pattern.DOTALL), frenchPattern);
    }

    /** The stored French sentence in the current language. */
    public static String translate(String stored) {
        if (stored == null || I18n.language() == I18n.Language.FR) return stored;
        for (Form f : FORMS) {
            Matcher m = f.regex().matcher(stored);
            if (!m.matches()) continue;
            int values = f.frenchPattern().split("\\{\\d}", -1).length - 1;
            Object[] args = new Object[values];
            for (int i = 0; i < values; i++) args[i] = I18n.data(m.group(i + 1));   // a service name: translated too
            String text = I18n.f(f.frenchPattern(), args);
            // a request answer may quote the service's reply after the sentence
            if (m.groupCount() > values && m.group(values + 1) != null) {
                text += " " + I18n.f("Réponse : {0}", m.group(values + 1));
            }
            return text;
        }
        return stored;
    }

    /**
     * The text under a notification, line by line: "Lieu : …" (a reminder) is translated, with the place
     * itself when the language files or the administrator translated it; other lines (a service's own
     * instructions, an announcement) are shown as written.
     */
    public static String translateDetail(String detail) {
        if (detail == null || I18n.language() == I18n.Language.FR) return detail;
        StringBuilder out = new StringBuilder();
        for (String line : detail.split("\n", -1)) {
            if (out.length() > 0) out.append('\n');
            if (line.startsWith("Lieu : ")) out.append(I18n.f("Lieu : {0}", I18n.data(line.substring(7).strip())));
            else if (line.equals("Cliquez ici pour ouvrir le justificatif (PDF).")
                    || line.equals("Donnez votre avis : cliquez ici pour noter ce rendez-vous (1 à 5 étoiles).")
                    || line.equals("Cliquez ici pour réserver.")) out.append(I18n.t(line));
            else out.append(line);
        }
        return out.toString();
    }
}
