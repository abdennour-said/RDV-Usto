-- 15 questions students ask every service (added 11 December 2026).
-- Same texts as model.CommonFaq (the "Ajouter les questions courantes" button of the FAQ page).
-- Adds them to every service that does not have them yet, published, after its own questions.
-- Run once on the rdv_usto database:  /usr/local/mysql/bin/mysql -u root -p rdv_usto < database/faq_common.sql

INSERT INTO faqs (service_id, question, answer, position, published)
SELECT s.id, c.question, c.answer,
       COALESCE((SELECT MAX(f.position) FROM faqs f WHERE f.service_id = s.id), 0) + c.pos, TRUE
FROM services s
CROSS JOIN (
    SELECT 1 AS pos, 'Comment prendre un rendez-vous ?' AS question, 'Dans « Prendre rendez-vous », choisissez le service, puis une date et un horaire libres, décrivez votre demande et confirmez. Vous recevez une référence (RDV-…) et une notification.' AS answer
    UNION ALL
    SELECT 2 AS pos, 'Comment annuler mon rendez-vous ?' AS question, 'Ouvrez « Mes rendez-vous », cliquez sur le rendez-vous puis sur « Annuler ce rendez-vous ». Annulez le plus tôt possible : la place est rendue à un autre étudiant.' AS answer
    UNION ALL
    SELECT 3 AS pos, 'Comment changer la date ou l''heure de mon rendez-vous ?' AS question, 'Annulez le rendez-vous actuel dans « Mes rendez-vous », puis réservez un nouveau créneau. Le service peut aussi reporter votre rendez-vous : vous recevez alors une notification.' AS answer
    UNION ALL
    SELECT 4 AS pos, 'Quels documents dois-je apporter ?' AS question, 'Votre carte d''étudiant (ou une pièce d''identité) et votre justificatif de rendez-vous, en PDF ou avec son QR code. Les documents propres à votre demande sont indiqués dans « À prévoir ».' AS answer
    UNION ALL
    SELECT 5 AS pos, 'Aucun créneau n''est disponible, que faire ?' AS question, 'Inscrivez-vous sur la liste d''attente du jour qui vous intéresse : vous serez prévenu dès qu''une place se libère. De nouveaux créneaux sont ouverts régulièrement.' AS answer
    UNION ALL
    SELECT 6 AS pos, 'Mon rendez-vous est « En attente », est-ce normal ?' AS question, 'Oui. Certains services valident chaque demande. Vous recevez une notification dès que le responsable confirme ou refuse votre rendez-vous.' AS answer
    UNION ALL
    SELECT 7 AS pos, 'Que se passe-t-il si j''arrive en retard ?' AS question, 'Prévenez le service dès que possible. Au-delà de quelques minutes, votre créneau peut être donné à l''étudiant suivant et il faudra reprendre un rendez-vous.' AS answer
    UNION ALL
    SELECT 8 AS pos, 'Que se passe-t-il si je ne viens pas ?' AS question, 'Le rendez-vous est marqué « Absent ». Pensez à l''annuler si vous ne pouvez pas venir : cela permet à un autre étudiant de prendre la place.' AS answer
    UNION ALL
    SELECT 9 AS pos, 'Combien de rendez-vous puis-je avoir en même temps ?' AS question, 'Cela dépend des règles du service. Si la limite est atteinte, le portail vous le dit au moment de réserver.' AS answer
    UNION ALL
    SELECT 10 AS pos, 'Puis-je venir sans rendez-vous ?' AS question, 'Les étudiants avec rendez-vous sont reçus en priorité. Sans rendez-vous, vous serez reçu seulement si le service a du temps libre.' AS answer
    UNION ALL
    SELECT 11 AS pos, 'Comment ajouter mon rendez-vous à mon calendrier ?' AS question, 'Ouvrez le rendez-vous et cliquez sur « Ajouter à mon calendrier » : le fichier s''ouvre dans Calendrier, Outlook ou Google Agenda.' AS answer
    UNION ALL
    SELECT 12 AS pos, 'Comment suivre une demande écrite (réclamation, attestation…) ?' AS question, 'Dans « Aide », retrouvez vos demandes avec leur statut (Nouvelle, En cours d''examen, Acceptée, Refusée) et la réponse du service.' AS answer
    UNION ALL
    SELECT 13 AS pos, 'J''ai oublié mon mot de passe, que faire ?' AS question, 'Sur l''écran de connexion, cliquez sur « Mot de passe oublié » ou contactez le support, qui peut vous donner un mot de passe temporaire.' AS answer
    UNION ALL
    SELECT 14 AS pos, 'Comment donner mon avis sur un rendez-vous ?' AS question, 'Après un rendez-vous terminé, ouvrez-le dans « Mes rendez-vous » et cliquez sur « Donner mon avis ». Votre note aide le service à s''améliorer.' AS answer
    UNION ALL
    SELECT 15 AS pos, 'Le portail existe-t-il en arabe et en anglais ?' AS question, 'Oui. Changez la langue depuis l''écran de connexion ou depuis « Mon compte » : tout le portail suit.' AS answer
) c
WHERE NOT EXISTS (SELECT 1 FROM faqs f WHERE f.service_id = s.id AND f.question = c.question);
