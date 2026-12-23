package ui.support;

import dao.AppointmentDao;
import dao.SupportDao;
import dao.SupportDao.Activity;
import dao.SupportDao.StudentFile;
import model.Appointment;
import model.Ticket;
import model.TicketMessage;
import model.User;
import ui.assistant.OneShot;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * "Proposer une réponse": the AI writes a DRAFT of the support member's reply. It reads the request, the
 * conversation (internal notes included, as context it must not quote), the state of the student's
 * account and its recent activity. The draft only fills the reply box: the member reads it, changes it,
 * and sends it themself. The model has no tools: it cannot change anything.
 *
 * Only what the reply needs is sent to the model: no e-mail, phone or student number.
 */
public final class ReplyDraft {
    private ReplyDraft() {}

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final DateTimeFormatter WHEN = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");

    static final String INSTRUCTIONS = """
            You help a member of the support team of RDV USTO, the appointment portal of the Université des
            Sciences et de la Technologie d'Oran Mohamed-Boudiaf (USTO-MB). Students book appointments with
            university services (Scolarité, Bourses, Orientation…), download a PDF receipt (justificatif) for each
            appointment, and write help requests to the support team.

            Write the support member's NEXT reply to the student, as a draft they will check before sending.
            Rules:
            - Write in the language the student wrote in (French if unsure; Arabic or English if the student used it).
            - Polite, warm and short: 3 to 6 sentences. Address the student by first name. Sign nothing.
            - Use the facts given (account state, activity, appointments) to explain the cause when it is visible,
              e.g. several wrong passwords locked the account.
            - What support can really do: give a temporary password, unlock the account, send a receipt again,
              look at the account (read only, with the student's consent), pass the request on to a service.
              Support cannot change an appointment, a grade or a decision of a service.
            - Never invent a fact, a date or a step that is not in the information. If something is unknown,
              ask the student one clear question.
            - Never ask for the student's password or e-mail address: support already sees the account.
            - Do NOT say that an action has been done (unlocked, password given, receipt sent, request transferred)
              unless the account activity or the conversation shows it was done. The support member does the
              actions with buttons, after or before sending: when one is needed, write it as what support is doing
              now ("je débloque votre compte") or offer it, never as a finished fact you cannot see.
            - NEVER write a password, a code or any secret, not even an example. If the reply must give a temporary
              password, write exactly [MOT DE PASSE TEMPORAIRE] where it goes: the support member pastes the real one.
            - Internal notes are for the team only: use them as context, never quote or mention them.
            - Answer with the text of the reply only: no title, no quotes, no explanation, no Markdown.
            """;

    /** The draft (to put in the reply box), or an exception whose message can be shown as it is. */
    static String write(Ticket t, User member) throws Exception {
        SupportDao dao = new SupportDao();
        StringBuilder q = new StringBuilder();
        q.append("Help request ").append(t.reference()).append(" — subject: ").append(t.subject())
         .append(" — category: ").append(t.category().name()).append(" — status: ").append(t.status().name()).append('\n');
        q.append("Student first name: ").append(firstName(t.studentName())).append('\n');
        q.append("Support member writing the reply: ").append(firstName(member.fullName())).append('\n');

        StudentFile s = dao.student(t.studentId());
        if (s != null) {
            q.append("Account: ").append(!s.active() ? "deactivated" : s.locked() ? "locked until " + s.lockedUntil().format(WHEN)
                    : s.mustChangePassword() ? "active, must choose a new password at next sign-in" : "active").append('\n');
            q.append("Faculty / level: ").append(nz(s.faculty())).append(" / ").append(nz(s.studyLevel())).append('\n');
        }

        List<Appointment> appointments = new AppointmentDao().findByStudent(t.studentId());
        if (!appointments.isEmpty()) {
            q.append("\nAppointments (newest first):\n");
            appointments.stream().limit(8).forEach(a -> q.append("- ").append(a.reference()).append(", ").append(a.serviceName())
                    .append(", ").append(a.date().format(DAY)).append(' ').append(a.startTime()).append(", ").append(a.status().name()).append('\n'));
        }

        List<Activity> activity = dao.activity(t.studentId(), 15);
        if (!activity.isEmpty()) {
            q.append("\nRecent account activity (newest first):\n");
            for (Activity a : activity) {
                q.append("- ").append(a.when().format(WHEN)).append(": ").append(french(a)).append('\n');
            }
        }

        if (t.transcript() != null && !t.transcript().isBlank()) {
            String tr = t.transcript();
            if (tr.length() > 3000) tr = "…" + tr.substring(tr.length() - 3000);
            q.append("\nConversation the student had with the AI assistant before asking support:\n").append(tr).append('\n');
        }

        q.append("\nConversation of this help request (oldest first):\n");
        for (TicketMessage m : dao.messages(t.id(), member)) {
            String who = m.internal() ? "INTERNAL NOTE (team only, do not mention)" : m.fromSupport() ? "Support" : "Student";
            q.append("[").append(who).append(", ").append(m.createdAt().format(WHEN)).append("] ").append(m.body()).append('\n');
        }
        q.append("\nWrite the next reply from support to the student.");
        return clean(OneShot.complete(INSTRUCTIONS, q.toString()));
    }

    /** No Markdown left in the draft (a student sees "**" as it is). */
    static String clean(String draft) {
        return draft.replace("**", "").replace("__", "").replaceAll("(?m)^#+\\s*", "").strip();
    }

    /** An activity line in plain French, its {0}, {1}… filled in. */
    static String french(Activity a) {
        String s = a.text();
        Object[] args = a.args();
        for (int i = 0; i < args.length; i++) {
            Object v = args[i];
            String text = v instanceof LocalDate d ? d.format(DAY) : v instanceof LocalTime tm ? tm.toString()
                    : v instanceof Enum<?> e ? e.name() : String.valueOf(v);
            s = s.replace("{" + i + "}", text);
        }
        return a.actor() == null ? s : s + " (par " + a.actor() + ")";
    }

    private static String firstName(String full) {
        if (full == null || full.isBlank()) return "";
        return full.strip().split("\\s+")[0];
    }

    private static String nz(String s) { return s == null ? "?" : s; }
}
