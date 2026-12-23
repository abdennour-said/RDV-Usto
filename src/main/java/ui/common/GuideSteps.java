package ui.common;

import model.Role;

import javax.swing.JFrame;
import java.awt.Component;
import java.util.List;

/**
 * The steps of the guide, for each role: each section of the menu (what it is for), its main buttons
 * and their rules. A step may open a page first ({@code page}, a menu key) and points at a part of the
 * window ({@link Target}); with none, its card is in the middle. Texts are French, translated by I18n.
 */
public final class GuideSteps {
    private GuideSteps() {}

    /** One step: the page to open first (or null), what to point at, the title and the text (simple HTML). */
    public record Step(String page, Target target, String title, String text) {}

    /** What a step points at, found in the window when the step is shown. */
    public interface Target {
        Component find(JFrame frame, SidebarMenu menu);

        Target NONE = (f, m) -> null;

        /** The menu entry of a page. */
        static Target menu(String key) { return (f, m) -> m == null ? null : m.itemFor(key); }

        /** A button by its French text (translated). */
        static Target button(String frText) { return (f, m) -> GuideOverlay.button(f, frText); }

        /** The first part of the window of a class (simple name: "ServiceCard", "AssistantBubble"…). */
        static Target component(String simpleClassName) {
            return (f, m) -> GuideOverlay.find(f.getContentPane(), c -> c.getClass().getSimpleName().equals(simpleClassName));
        }
    }

    public static List<Step> forRole(Role role) {
        return switch (role) {
            case STUDENT -> student();
            case MANAGER -> manager();
            case DEPT_MANAGER -> department();
            case ADMIN -> admin();
            case SUPPORT -> support();
        };
    }

    private static List<Step> student() {
        return List.of(
                new Step(null, Target.NONE, I18n.t("Bienvenue dans RDV USTO"), I18n.t("Ce guide vous montre chaque partie de l'application, ce que font ses boutons et leurs règles. Utilisez <b>→</b> et <b>←</b> ou les boutons ; <b>Échap</b> pour quitter.")),
                new Step("book", Target.menu("book"), I18n.t("Prendre rendez-vous"), I18n.t("Réservez en 4 étapes : le service, la date et l'heure, le motif, puis la confirmation. Vous voyez les services de votre département et ceux de toute l'université.")),
                new Step("book", Target.component("ServiceCard"), I18n.t("Choisir un service"), I18n.t("Cliquez sur une carte (ou <b>Tab</b> puis <b>Espace</b>), puis sur <b>Suivant</b>. La durée d'un rendez-vous est écrite sur la carte.")),
                new Step("book", Target.component("StepIndicator"), I18n.t("Les règles de réservation"), I18n.t("Chaque service fixe ses règles : jusqu'à combien de jours à l'avance on réserve, le délai minimum avant le rendez-vous et le nombre de rendez-vous à venir permis. Seuls les jours en couleur ont des places ; jours fériés et fermetures sont exclus.")),
                new Step("mine", Target.menu("mine"), I18n.t("Mes rendez-vous"), I18n.t("Tous vos rendez-vous et leur statut : <b>En attente</b> (le service doit confirmer), <b>Confirmé</b>, <b>Terminé</b>, <b>Absent</b> ou <b>Annulé</b>. Les filtres trient la liste ; un clic sur <b>Date</b> change l'ordre.")),
                new Step("mine", Target.component("JTable"), I18n.t("Détails et annulation"), I18n.t("Cliquez sur une ligne pour voir les détails. Cochez des lignes pour les annuler. Règle : seul un rendez-vous à venir s'annule, et avant le délai fixé par le service (par exemple 24 h avant).")),
                new Step("notifications", Target.menu("notifications"), I18n.t("Notifications"), I18n.t("Confirmations, reports, annulations et annonces des services arrivent ici. <b>Tout marquer comme lu</b> les vide d'un coup.")),
                new Step("account", Target.menu("account"), I18n.t("Mon compte"), I18n.t("Votre photo et vos informations, l'<b>apparence</b> (clair ou sombre, couleur) et la <b>sécurité</b> pour changer votre mot de passe. Vous pouvez vous connecter avec votre e-mail ou votre matricule.")),
                new Step("help", Target.menu("help"), I18n.t("Aide"), I18n.t("Les questions fréquentes de chaque service. Si la réponse n'y est pas, <b>Écrire au service</b> envoie une demande ; la réponse arrive dans <b>Mes demandes</b> et dans vos notifications.")),
                new Step("support", Target.menu("support"), I18n.t("Support"), I18n.t("Un problème de compte, de réservation ou de justificatif ? <b>+ Nouvelle demande</b> écrit à l'équipe support ; sa réponse arrive ici et dans vos notifications. Depuis Maw3idi, <b>Parler au support</b> transmet aussi votre conversation.")),
                new Step(null, Target.component("AssistantBubble"), I18n.t("Maw3idi"), I18n.t("Posez vos questions ou demandez-lui d'agir pour vous (réserver, annuler, répondre…) : il demande toujours votre confirmation avant de changer quoi que ce soit. Le micro, ou <b>Ctrl+Maj+V</b>, permet de lui parler ; il répond à voix haute.")),
                new Step(null, Target.component("UserCard"), I18n.t("Votre profil et vos notifications"), I18n.t("Votre nom et votre photo, en bas du menu : un clic ouvre votre compte. La cloche, en haut de la page, affiche le nombre de notifications non lues.")),
                new Step(null, Target.component("LanguageSwitch"), I18n.t("La langue"), I18n.t("Français, English ou العربية : l'application change de langue tout de suite (l'arabe s'affiche de droite à gauche). Votre choix est retenu pour vos prochaines connexions.")),
                new Step(null, Target.NONE, I18n.t("C'est parti !"), I18n.t("Vous pouvez revoir ce guide à tout moment avec le bouton <b>?</b> en haut, à côté de la cloche, ou la touche <b>F1</b>.")));
    }

    private static List<Step> manager() {
        return List.of(
                new Step(null, Target.NONE, I18n.t("Bienvenue dans RDV USTO"), I18n.t("Ce guide vous montre chaque partie de l'application, ce que font ses boutons et leurs règles. Utilisez <b>→</b> et <b>←</b> ou les boutons ; <b>Échap</b> pour quitter.")),
                new Step("dashboard", Target.menu("dashboard"), I18n.t("Tableau de bord"), I18n.t("La file du jour du service : chaque rendez-vous avec son heure et son statut. Choisissez une ligne : l'étudiant et son motif s'affichent à côté.")),
                new Step("dashboard", Target.button("Gérer les disponibilités"), I18n.t("Raccourcis"), I18n.t("<b>Exporter la liste</b> enregistre la file du jour dans un fichier ; <b>Gérer les disponibilités</b> ouvre votre planning.")),
                new Step("appointments", Target.menu("appointments"), I18n.t("Rendez-vous"), I18n.t("Tous les rendez-vous du service. Ouvrez une ligne pour agir : <b>Confirmer</b> une demande en attente, <b>Refuser</b> ou <b>Annuler</b>, <b>Reporter</b> à une heure libre, <b>Marquer terminé</b> après la visite. L'étudiant est prévenu à chaque changement.")),
                new Step("availabilities", Target.menu("availabilities"), I18n.t("Disponibilités"), I18n.t("Votre semaine en un coup d'œil : chaque bloc est un créneau avec ses places réservées. Les flèches changent de semaine.")),
                new Step("availabilities", Target.button("+ Ajouter un créneau"), I18n.t("Ajouter un créneau"), I18n.t("Choisissez le jour, l'heure de début et de fin et la capacité. Règle : un créneau dure au moins un rendez-vous ; un créneau <b>bloqué</b> n'est plus proposé aux étudiants.")),
                new Step("requests", Target.menu("requests"), I18n.t("Demandes étudiants"), I18n.t("Les messages écrits depuis « Aide ». <b>Ouvrir la demande</b> pour la lire et répondre ; <b>Mettre en examen</b> montre que vous la traitez ; <b>Accepter</b> ou <b>Refuser</b> la clôt. L'étudiant voit votre réponse.")),
                new Step("faq", Target.menu("faq"), I18n.t("Questions fréquentes"), I18n.t("<b>+ Ajouter une question</b> : écrivez une fois la réponse aux questions qui reviennent ; les étudiants la lisent dans « Aide » avant d'écrire.")),
                new Step("announcements", Target.menu("announcements"), I18n.t("Annonces"), I18n.t("<b>+ Nouvelle annonce</b> prévient les étudiants concernés dans leurs notifications : fermeture, changement d'horaire, date limite.")),
                new Step("stats", Target.menu("stats"), I18n.t("Statistiques"), I18n.t("L'activité du service semaine par semaine : rendez-vous traités, en attente et annulés.")),
                new Step("settings", Target.menu("settings"), I18n.t("Paramètres"), I18n.t("Votre profil et les <b>règles de réservation</b> : jours à l'avance, délai minimum, rendez-vous maximum par étudiant, délai d'annulation, confirmation automatique. Aussi les <b>fermetures</b> exceptionnelles et les <b>instructions</b> « À prévoir » montrées aux étudiants.")),
                new Step(null, Target.component("AssistantBubble"), I18n.t("Maw3idi"), I18n.t("Posez vos questions ou demandez-lui d'agir pour vous (réserver, annuler, répondre…) : il demande toujours votre confirmation avant de changer quoi que ce soit. Le micro, ou <b>Ctrl+Maj+V</b>, permet de lui parler ; il répond à voix haute.")),
                new Step(null, Target.component("UserCard"), I18n.t("Votre profil et vos notifications"), I18n.t("Votre nom et votre photo, en bas du menu : un clic ouvre votre compte. La cloche, en haut de la page, affiche le nombre de notifications non lues.")),
                new Step(null, Target.component("LanguageSwitch"), I18n.t("La langue"), I18n.t("Français, English ou العربية : l'application change de langue tout de suite (l'arabe s'affiche de droite à gauche). Votre choix est retenu pour vos prochaines connexions.")),
                new Step(null, Target.NONE, I18n.t("C'est parti !"), I18n.t("Vous pouvez revoir ce guide à tout moment avec le bouton <b>?</b> en haut, à côté de la cloche, ou la touche <b>F1</b>.")));
    }

    private static List<Step> department() {
        return List.of(
                new Step(null, Target.NONE, I18n.t("Bienvenue dans RDV USTO"), I18n.t("Ce guide vous montre chaque partie de l'application, ce que font ses boutons et leurs règles. Utilisez <b>→</b> et <b>←</b> ou les boutons ; <b>Échap</b> pour quitter.")),
                new Step("department", Target.menu("department"), I18n.t("Mon département"), I18n.t("Tous les services de votre département et leur responsable. <b>Ouvrir ce service</b> affiche son tableau de bord ; <b>+ Affecter un responsable</b> choisit qui le gère.")),
                new Step("dashboard", Target.component("JComboBox"), I18n.t("Choisir le service"), I18n.t("Vous gérez tous les services du département : choisissez ici celui que vous voulez voir. Les pages Rendez-vous, Disponibilités, Demandes, Paramètres… suivent ce choix.")),
                new Step("dashboard", Target.menu("dashboard"), I18n.t("Tableau de bord"), I18n.t("La file du jour du service : chaque rendez-vous avec son heure et son statut. Choisissez une ligne : l'étudiant et son motif s'affichent à côté.")),
                new Step("dashboard", Target.button("Gérer les disponibilités"), I18n.t("Raccourcis"), I18n.t("<b>Exporter la liste</b> enregistre la file du jour dans un fichier ; <b>Gérer les disponibilités</b> ouvre votre planning.")),
                new Step("appointments", Target.menu("appointments"), I18n.t("Rendez-vous"), I18n.t("Tous les rendez-vous du service. Ouvrez une ligne pour agir : <b>Confirmer</b> une demande en attente, <b>Refuser</b> ou <b>Annuler</b>, <b>Reporter</b> à une heure libre, <b>Marquer terminé</b> après la visite. L'étudiant est prévenu à chaque changement.")),
                new Step("availabilities", Target.menu("availabilities"), I18n.t("Disponibilités"), I18n.t("Votre semaine en un coup d'œil : chaque bloc est un créneau avec ses places réservées. Les flèches changent de semaine.")),
                new Step("availabilities", Target.button("+ Ajouter un créneau"), I18n.t("Ajouter un créneau"), I18n.t("Choisissez le jour, l'heure de début et de fin et la capacité. Règle : un créneau dure au moins un rendez-vous ; un créneau <b>bloqué</b> n'est plus proposé aux étudiants.")),
                new Step("requests", Target.menu("requests"), I18n.t("Demandes étudiants"), I18n.t("Les messages écrits depuis « Aide ». <b>Ouvrir la demande</b> pour la lire et répondre ; <b>Mettre en examen</b> montre que vous la traitez ; <b>Accepter</b> ou <b>Refuser</b> la clôt. L'étudiant voit votre réponse.")),
                new Step("faq", Target.menu("faq"), I18n.t("Questions fréquentes"), I18n.t("<b>+ Ajouter une question</b> : écrivez une fois la réponse aux questions qui reviennent ; les étudiants la lisent dans « Aide » avant d'écrire.")),
                new Step("announcements", Target.menu("announcements"), I18n.t("Annonces"), I18n.t("<b>+ Nouvelle annonce</b> prévient les étudiants concernés dans leurs notifications : fermeture, changement d'horaire, date limite.")),
                new Step("stats", Target.menu("stats"), I18n.t("Statistiques"), I18n.t("L'activité du service semaine par semaine : rendez-vous traités, en attente et annulés.")),
                new Step("settings", Target.menu("settings"), I18n.t("Paramètres"), I18n.t("Votre profil et les <b>règles de réservation</b> : jours à l'avance, délai minimum, rendez-vous maximum par étudiant, délai d'annulation, confirmation automatique. Aussi les <b>fermetures</b> exceptionnelles et les <b>instructions</b> « À prévoir » montrées aux étudiants.")),
                new Step(null, Target.component("AssistantBubble"), I18n.t("Maw3idi"), I18n.t("Posez vos questions ou demandez-lui d'agir pour vous (réserver, annuler, répondre…) : il demande toujours votre confirmation avant de changer quoi que ce soit. Le micro, ou <b>Ctrl+Maj+V</b>, permet de lui parler ; il répond à voix haute.")),
                new Step(null, Target.component("UserCard"), I18n.t("Votre profil et vos notifications"), I18n.t("Votre nom et votre photo, en bas du menu : un clic ouvre votre compte. La cloche, en haut de la page, affiche le nombre de notifications non lues.")),
                new Step(null, Target.component("LanguageSwitch"), I18n.t("La langue"), I18n.t("Français, English ou العربية : l'application change de langue tout de suite (l'arabe s'affiche de droite à gauche). Votre choix est retenu pour vos prochaines connexions.")),
                new Step(null, Target.NONE, I18n.t("C'est parti !"), I18n.t("Vous pouvez revoir ce guide à tout moment avec le bouton <b>?</b> en haut, à côté de la cloche, ou la touche <b>F1</b>.")));
    }

    private static List<Step> support() {
        return List.of(
                new Step(null, Target.NONE, I18n.t("Bienvenue dans RDV USTO"), I18n.t("Ce guide vous montre chaque partie de l'application, ce que font ses boutons et leurs règles. Utilisez <b>→</b> et <b>←</b> ou les boutons ; <b>Échap</b> pour quitter.")),
                new Step("tickets", Target.menu("tickets"), I18n.t("Demandes d'aide"), I18n.t("Les demandes des étudiants arrivent ici, y compris celles que Maw3idi vous transmet avec toute la conversation. Le chiffre sur le menu compte celles qui attendent le support.")),
                new Step("tickets", Target.component("JTable"), I18n.t("Traiter une demande"), I18n.t("Ouvrez une ligne : <b>Prendre en charge</b>, répondez, puis <b>Marquer comme résolue</b>. Après votre réponse, la demande passe <b>En attente de l'étudiant</b> ; s'il répond, elle revient vers vous. ⚠ signale une demande sans réponse depuis 24 h.")),
                new Step("students", Target.menu("students"), I18n.t("Dossiers étudiants"), I18n.t("Cherchez un étudiant par nom, e-mail, matricule ou référence de rendez-vous. Son dossier montre son compte, ses rendez-vous et ses dernières notifications, en <b>lecture seule</b>.")),
                new Step("students", Target.NONE, I18n.t("Actions rapides"), I18n.t("Dans un dossier : <b>Donner un mot de passe temporaire</b>, <b>Débloquer le compte</b>, <b>Vérifier un justificatif</b>, et <b>Renvoyer le justificatif</b> d'un rendez-vous. Règle : ces actions ne concernent que les comptes étudiants et sont inscrites au journal d'audit.")),
                new Step("notifications", Target.menu("notifications"), I18n.t("Notifications"), I18n.t("Chaque nouvelle demande et chaque réponse d'un étudiant arrive ici ; un clic ouvre les demandes d'aide.")),
                new Step(null, Target.NONE, I18n.t("C'est parti !"), I18n.t("Vous pouvez revoir ce guide à tout moment avec le bouton <b>?</b> en haut, à côté de la cloche, ou la touche <b>F1</b>.")));
    }

    private static List<Step> admin() {
        return List.of(
                new Step(null, Target.NONE, I18n.t("Bienvenue dans RDV USTO"), I18n.t("Ce guide vous montre chaque partie de l'application, ce que font ses boutons et leurs règles. Utilisez <b>→</b> et <b>←</b> ou les boutons ; <b>Échap</b> pour quitter.")),
                new Step("dashboard", Target.menu("dashboard"), I18n.t("Vue d'ensemble"), I18n.t("L'activité de toute l'université : rendez-vous du jour, services ouverts, responsables, taux de présence et points à surveiller.")),
                new Step("departments", Target.menu("departments"), I18n.t("Départements"), I18n.t("<b>+ Nouveau département</b> en crée un ; <b>Modifier</b> change son nom, ses traductions et ses services. Les étudiants choisissent leur département à l'inscription.")),
                new Step("services", Target.menu("services"), I18n.t("Services"), I18n.t("<b>+ Nouveau service</b> crée un service (nom, icône, durée, lieu, description, traductions) ; <b>Gérer</b> le modifie. Un service <b>inactif</b> n'est plus proposé aux étudiants.")),
                new Step("managers", Target.menu("managers"), I18n.t("Responsables"), I18n.t("Chaque service doit avoir un responsable. <b>+ Affecter un responsable</b> choisit qui le gère ; <b>Créer un compte responsable</b> en ajoute un.")),
                new Step("users", Target.menu("users"), I18n.t("Utilisateurs"), I18n.t("Tous les comptes. <b>+ Ajouter</b> en crée un ; <b>Modifier</b> change le rôle, le service ou le département, désactive le compte ou <b>réinitialise le mot de passe</b> (un mot de passe temporaire, à changer à la connexion). Un compte bloqué après trop d'erreurs se <b>débloque</b> ici.")),
                new Step("appointments", Target.menu("appointments"), I18n.t("Rendez-vous"), I18n.t("Tous les rendez-vous de tous les services, avec des filtres par service et par statut. <b>Détails</b> ouvre un rendez-vous.")),
                new Step("reports", Target.menu("reports"), I18n.t("Rapports"), I18n.t("Les chiffres mois par mois et leur répartition. <b>Exporter (CSV)</b> les enregistre pour Excel.")),
                new Step("announcements", Target.menu("announcements"), I18n.t("Annonces"), I18n.t("Une annonce à toute l'université, à un département ou à un service ; elle arrive dans les notifications des personnes concernées.")),
                new Step("settings", Target.menu("settings"), I18n.t("Paramètres de la plateforme"), I18n.t("<b>Maintenance</b> ferme l'application aux étudiants pendant une intervention ; <b>Jours fériés</b> bloque ces jours partout ; <b>Inscriptions</b> ouvre ou ferme la création de comptes ; <b>Sessions</b> règle la déconnexion automatique et le blocage après des erreurs de mot de passe.")),
                new Step("audit", Target.menu("audit"), I18n.t("Journal d'audit"), I18n.t("Chaque opération de l'administration est enregistrée ici : qui, quand et quoi. Il ne peut pas être modifié.")),
                new Step(null, Target.component("AssistantBubble"), I18n.t("Maw3idi"), I18n.t("Posez vos questions ou demandez-lui d'agir pour vous (réserver, annuler, répondre…) : il demande toujours votre confirmation avant de changer quoi que ce soit. Le micro, ou <b>Ctrl+Maj+V</b>, permet de lui parler ; il répond à voix haute.")),
                new Step(null, Target.component("UserCard"), I18n.t("Votre profil et vos notifications"), I18n.t("Votre nom et votre photo, en bas du menu : un clic ouvre votre compte. La cloche, en haut de la page, affiche le nombre de notifications non lues.")),
                new Step(null, Target.component("LanguageSwitch"), I18n.t("La langue"), I18n.t("Français, English ou العربية : l'application change de langue tout de suite (l'arabe s'affiche de droite à gauche). Votre choix est retenu pour vos prochaines connexions.")),
                new Step(null, Target.NONE, I18n.t("C'est parti !"), I18n.t("Vous pouvez revoir ce guide à tout moment avec le bouton <b>?</b> en haut, à côté de la cloche, ou la touche <b>F1</b>.")));
    }
}
