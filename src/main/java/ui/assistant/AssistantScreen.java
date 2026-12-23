package ui.assistant;

import model.User;
import ui.common.AppShell;
import ui.common.Buttons;
import ui.common.I18n;
import ui.common.PageHeader;
import ui.common.RoundedPanel;
import ui.common.RtlBoxLayout;
import ui.common.Theme;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.JScrollPane;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Insets;

/**
 * "Maw3idi" page (all roles): a chat with Maw3idi, the app's assistant. Only the administrator chooses the AI model
 * ("Modèle IA"): the other roles just use the assistant, and see "ask the administrator" while none is set.
 *
 * The user writes in their own words ("je veux un rendez-vous à la scolarité jeudi matin"); the assistant
 * reads the real data with its tools and, for anything that changes data, shows a confirmation card:
 * nothing is saved until the user clicks "Confirmer". One page per window, kept while the window is
 * open, so the conversation survives a visit to another menu entry. The conversation itself is a
 * {@link ChatView}, shared with the small window of the round button.
 */
public class AssistantScreen extends JPanel {
    private final User user;
    private final String breadcrumbRoot;
    private final ChatView chat;                             // the conversation (shared with the small window)
    private final RoundedPanel chatCard = new RoundedPanel(22, Theme.SURFACE, Theme.BORDER);
    private final JPanel body = new JPanel(new BorderLayout());
    private boolean setupShown;
    private final boolean canChooseModel;                    // the administrator only
    private JPanel status;                                   // "Prêt · Groq" / "Pas encore disponible"

    /** The tag beside the name: ready (and with which model), or not yet. */
    private void refreshStatus() {
        if (status == null) return;
        status.removeAll();
        boolean ready = ApiKeyStore.ready();
        String model = switch (ApiKeyStore.engine()) {
            case "claude" -> "Claude";
            case "local" -> "Ollama";
            default -> {
                CloudChat.Provider p = CloudChat.Provider.of(ApiKeyStore.engine());
                yield p == null ? "" : p.title;
            }
        };
        status.add(new ui.common.ApptParts.Pill(ready ? I18n.t("En ligne") + (model.isEmpty() ? "" : " · " + model) : I18n.t("Pas encore disponible"),
                ready ? Theme.SUCCESS : Theme.MUTED));
        status.revalidate();
        status.repaint();
    }

    /** The window's assistant page: created on first visit, then reused. */
    public static JComponent of(AssistantScreen[] holder, User user, String breadcrumbRoot) {
        if (holder[0] == null) holder[0] = new AssistantScreen(user, breadcrumbRoot);
        return holder[0];
    }

    /**
     * The conversation, for the small window of the round button (compact). It is the same one as on
     * the page: it moves back to the page when the page is opened.
     */
    public static JComponent popupChat(AssistantScreen[] holder, User user, String breadcrumbRoot) {
        ChatView chat = ((AssistantScreen) of(holder, user, breadcrumbRoot)).chat;
        chat.setCompact(true);
        chat.focusInput();
        return chat;
    }

    public AssistantScreen(User user, String breadcrumbRoot) {
        this.user = user;
        this.breadcrumbRoot = breadcrumbRoot;
        this.canChooseModel = user.role() == model.Role.ADMIN;
        this.chat = new ChatView(user, this::openSetupFromChat);
        chatCard.setLayout(new BorderLayout());
        chatCard.setBorder(BorderFactory.createEmptyBorder(14, 14, 12, 14));
        setOpaque(false);
        putClientProperty(AppShell.ASSISTANT_PAGE, Boolean.TRUE);   // hides the round assistant button
        setLayout(new BorderLayout());
        setBorder(BorderFactory.createEmptyBorder(28, 40, 20, 40));

        JPanel top = new JPanel(new BorderLayout());
        top.setOpaque(false);
        // header: Maw3idi's animated face, its name, what it does, and whether it is ready
        JPanel who = new JPanel(new BorderLayout(16, 0));
        who.setOpaque(false);
        Maw3idiFace face = new Maw3idiFace(64);
        chat.setFace(face);
        JPanel faceBox = new JPanel(new java.awt.GridBagLayout());
        faceBox.setOpaque(false);
        faceBox.add(face);
        who.add(faceBox, BorderLayout.LINE_START);
        JPanel words = new JPanel();
        words.setOpaque(false);
        words.setLayout(new RtlBoxLayout(words, BoxLayout.Y_AXIS));
        JPanel nameLine = new JPanel(new FlowLayout(FlowLayout.LEADING, 0, 0));
        nameLine.setOpaque(false);
        nameLine.setAlignmentX(Component.LEFT_ALIGNMENT);
        nameLine.add(label(I18n.t("Maw3idi"), Theme.font(Font.BOLD, 30), Theme.DARK));
        nameLine.add(Box.createHorizontalStrut(12));
        status = new JPanel(new FlowLayout(FlowLayout.LEADING, 0, 0));
        status.setOpaque(false);
        nameLine.add(status);
        words.add(nameLine);
        words.add(Box.createVerticalStrut(2));
        words.add(new ui.common.WrapText(I18n.t("Votre assistant de rendez-vous. Demandez en quelques mots ; avant tout changement, il vous demande de confirmer."),
                Theme.font(Font.PLAIN, 14), Theme.MUTED, 600));
        who.add(words, BorderLayout.CENTER);
        top.add(who, BorderLayout.CENTER);
        refreshStatus();
        JPanel actions = new JPanel(new FlowLayout(FlowLayout.TRAILING, 8, 0));
        actions.setOpaque(false);
        JButton fresh = Buttons.secondary(I18n.t("Nouvelle conversation"));
        fresh.addActionListener(e -> chat.newConversation());
        JButton key = Buttons.secondary(I18n.t("Modèle IA"));
        key.addActionListener(e -> showSetup());
        for (JButton b : new JButton[]{fresh, key}) b.setPreferredSize(new Dimension(b.getPreferredSize().width + 12, 40));
        if (canChooseModel) actions.add(key);             // students and managers cannot change the model
        actions.add(fresh);
        top.add(actions, BorderLayout.LINE_END);
        top.setBorder(BorderFactory.createEmptyBorder(0, 0, 16, 0));
        add(top, BorderLayout.NORTH);

        body.setOpaque(false);
        add(body, BorderLayout.CENTER);
        if (ApiKeyStore.ready()) showChat();
        else if (canChooseModel) showSetup();
        else showUnavailable();
    }

    /** What a student or a manager sees while the administrator has not chosen a model yet. */
    private void showUnavailable() {
        setupShown = true;
        RoundedPanel card = new RoundedPanel(16, Theme.SURFACE, Theme.BORDER);
        card.setLayout(new javax.swing.BoxLayout(card, javax.swing.BoxLayout.Y_AXIS));
        card.setBorder(BorderFactory.createEmptyBorder(28, 30, 26, 30));
        JLabel t = label(I18n.t("Maw3idi n'est pas encore disponible"), Theme.font(Font.BOLD, 18), Theme.DARK);
        JLabel m = label("<html><div" + I18n.htmlAlign() + " style='width:420px'>" + I18n.t(NOT_SET) + "</div></html>",
                Theme.font(Font.PLAIN, 14), Theme.MUTED);
        JButton retry = Buttons.primary(I18n.t("Réessayer"));
        retry.setPreferredSize(new Dimension(retry.getPreferredSize().width + 20, 40));
        retry.setMaximumSize(retry.getPreferredSize());          // full height in the column
        retry.addActionListener(e -> {
            if (ApiKeyStore.ready()) showChat();
            else chat.error(I18n.t(NOT_SET));
        });
        for (javax.swing.JComponent c : new javax.swing.JComponent[]{t, m, retry}) c.setAlignmentX(I18n.rtl() ? Component.RIGHT_ALIGNMENT : Component.LEFT_ALIGNMENT);
        card.add(t);
        card.add(javax.swing.Box.createVerticalStrut(10));
        card.add(m);
        card.add(javax.swing.Box.createVerticalStrut(18));
        card.add(retry);
        JPanel holder = new JPanel(new FlowLayout(FlowLayout.LEADING, 0, 0));
        holder.setOpaque(false);
        holder.add(card);
        body.removeAll();
        body.add(holder, BorderLayout.NORTH);
        body.revalidate();
        body.repaint();
    }

    /** Said to a student or a manager when no model is ready. */
    private static final String NOT_SET = "Le modèle d'intelligence artificielle n'a pas encore été choisi. "
            + "Seul l'administrateur peut le faire : contactez l'administration, puis réessayez.";

    // =====================================================================
    // Model setup: the free local model (Ollama) or Claude (API key with credit)
    // =====================================================================
    private void useEngine(String engine) {
        if (!ApiKeyStore.engine().equals(engine)) {
            ApiKeyStore.setEngine(engine);
            chat.newConversation();                             // the other model starts a fresh conversation
        }
        showChat();
    }

    private void showSetup() {
        if (!canChooseModel) {                               // never the model choice for another role
            showUnavailable();
            return;
        }
        setupShown = true;
        body.removeAll();
        String engine = ApiKeyStore.engine();
        JPanel column = new JPanel();
        column.setOpaque(false);
        column.setLayout(new RtlBoxLayout(column, BoxLayout.Y_AXIS));

        // 1-2. free online models (recommended)
        for (CloudChat.Provider p : CloudChat.Provider.values()) {
            column.add(cloudCard(p, engine.equals(p.id)));
            column.add(Box.createVerticalStrut(14));
        }

        // 3. free local model
        boolean localActive = engine.equals("local");
        RoundedPanel localCard = setupCard(I18n.t("Modèle local gratuit (Ollama)"), localActive,
                I18n.t("Gratuit et sans Internet : le modèle tourne sur cet ordinateur avec Ollama. Il est plus lent et fait plus d'erreurs que Claude.")
                + "<br><br>" + I18n.f("Une seule fois : installez Ollama (ollama.com), puis dans le Terminal tapez : <b>ollama pull {0}</b>", ApiKeyStore.localModel()));
        if (!localActive) {
            JButton use = Buttons.secondary(I18n.t("Utiliser le modèle local"));
            use.addActionListener(e -> useEngine("local"));
            localCard.add(buttonRow(use));
        }
        column.add(localCard);
        column.add(Box.createVerticalStrut(14));

        // 4. Claude (paid)
        boolean claudeActive = engine.equals("claude");
        RoundedPanel card = setupCard(I18n.t("Claude, d'Anthropic (payant)"), claudeActive,
                I18n.t("Maw3idi utilise Claude, d'Anthropic. Il lui faut une clé API : créez-la sur console.anthropic.com (rubrique « API Keys »), puis collez-la ici. Chaque message utilise un peu de crédit sur ce compte."));
        if (ApiKeyStore.fromEnvironment()) {
            card.add(label(I18n.t("Une clé est déjà fournie par la variable d'environnement ANTHROPIC_API_KEY."), Theme.font(Font.BOLD, 13), Theme.SUCCESS));
            if (!claudeActive) {
                JButton use = Buttons.secondary(I18n.t("Utiliser Claude"));
                use.addActionListener(e -> useEngine("claude"));
                card.add(Box.createVerticalStrut(10));
                card.add(buttonRow(use));
            }
        } else {
            JPasswordField field = keyField(I18n.t("Clé API Claude"), ApiKeyStore.has(), "sk-ant-…");
            addField(card, I18n.t("Clé API Claude"), field);
            JLabel error = label(" ", Theme.font(Font.PLAIN, 13), Theme.ERROR);
            JButton save = Buttons.secondary(I18n.t("Enregistrer la clé"));
            save.addActionListener(e -> {
                String k = new String(field.getPassword()).trim();
                if (!k.startsWith("sk-ant-") || k.length() < 30) {
                    error.setText(I18n.t("Cette clé ne ressemble pas à une clé Claude (elle commence par « sk-ant- »)."));
                    return;
                }
                ApiKeyStore.save(k);
                field.setText("");
                useEngine("claude");
            });
            JPanel row = buttonRow(save);
            if (ApiKeyStore.has()) {
                if (!claudeActive) {
                    JButton use = Buttons.secondary(I18n.t("Utiliser Claude"));
                    use.addActionListener(e -> useEngine("claude"));
                    row.add(Box.createHorizontalStrut(10));
                    row.add(use);
                }
                JButton remove = Buttons.secondary(I18n.t("Supprimer la clé"));
                remove.setForeground(Theme.ERROR);
                remove.addActionListener(e -> {
                    ApiKeyStore.clear();
                    if (ApiKeyStore.engine().equals("claude")) ApiKeyStore.setEngine("local");
                    showSetup();
                });
                row.add(Box.createHorizontalStrut(10));
                row.add(remove);
            }
            card.add(row);
            card.add(Box.createVerticalStrut(8));
            card.add(error);
        }
        column.add(card);

        if (ApiKeyStore.ready()) {
            JButton back = Buttons.secondary(I18n.t("Retour à la conversation"));
            back.addActionListener(e -> showChat());
            column.add(Box.createVerticalStrut(14));
            column.add(buttonRow(back));
        }
        JPanel holder = new JPanel(new BorderLayout());
        holder.setOpaque(false);
        holder.add(column, BorderLayout.NORTH);
        JScrollPane pane = new JScrollPane(holder);
        pane.setBorder(null);
        pane.setOpaque(false);
        pane.getViewport().setOpaque(false);
        pane.getVerticalScrollBar().setUnitIncrement(18);
        body.add(pane, BorderLayout.CENTER);
        body.revalidate();
        body.repaint();
    }

    /** Card of a free online service: its key, its model name, and the buttons to use it. */
    private RoundedPanel cloudCard(CloudChat.Provider p, boolean active) {
        boolean recommended = p == CloudChat.Provider.GROQ;
        String text = (recommended
                ? I18n.t("Gratuit, très rapide et puissant. Les messages passent par les serveurs de Groq.")
                : I18n.t("Gratuit et puissant. Les messages passent par les serveurs de Google, qui peut les utiliser pour améliorer ses modèles."))
                + "<br><br>" + I18n.f("Créez une clé gratuite sur <b>{0}</b> (connexion avec un compte, sans carte bancaire), puis collez-la ici. La version gratuite a une limite de messages par minute et par jour.", p.keyPage);
        String title = p.title + " — " + (recommended ? I18n.t("gratuit, recommandé") : I18n.t("gratuit"));
        RoundedPanel card = setupCard(title, active, text);
        boolean hasKey = ApiKeyStore.cloudKey(p.id) != null;
        JPasswordField key = keyField(I18n.f("Clé {0}", p.title), hasKey, I18n.t("Collez la clé ici"));
        addField(card, I18n.f("Clé {0}", p.title), key);
        JTextField model = new JTextField(ApiKeyStore.cloudModel(p.id, p.defaultModel));
        model.putClientProperty("JTextField.padding", new Insets(0, 12, 0, 12));
        model.getAccessibleContext().setAccessibleName(I18n.t("Nom du modèle"));
        model.setMaximumSize(new Dimension(520, 38));
        model.setPreferredSize(new Dimension(520, 38));
        model.setAlignmentX(Component.LEFT_ALIGNMENT);
        card.add(label(I18n.t("Nom du modèle"), Theme.font(Font.BOLD, 13), Theme.DARK));
        card.add(Box.createVerticalStrut(6));
        card.add(model);
        card.add(Box.createVerticalStrut(14));

        JLabel error = label(" ", Theme.font(Font.PLAIN, 13), Theme.ERROR);
        JButton save = recommended && !active ? Buttons.primary(I18n.t("Enregistrer et utiliser")) : Buttons.secondary(I18n.t("Enregistrer et utiliser"));
        save.addActionListener(e -> {
            String k = new String(key.getPassword()).trim();
            if (k.isEmpty() && !hasKey) {
                error.setText(I18n.t("Collez d'abord la clé."));
                return;
            }
            if (!k.isEmpty()) {
                if (k.length() < 20 || k.contains(" ")) {
                    error.setText(I18n.t("Cette clé ne semble pas complète. Copiez-la à nouveau."));
                    return;
                }
                ApiKeyStore.saveCloudKey(p.id, k);
            }
            String m = model.getText().trim();
            ApiKeyStore.saveCloudModel(p.id, m.isEmpty() ? p.defaultModel : m);
            key.setText("");
            chat.forget(p);                                     // the next message uses the new settings
            useEngine(p.id);
            if (ApiKeyStore.engine().equals(p.id)) chat.newConversation();
        });
        JPanel row = buttonRow(save);
        if (hasKey) {
            JButton remove = Buttons.secondary(I18n.t("Supprimer la clé"));
            remove.setForeground(Theme.ERROR);
            remove.addActionListener(e -> {
                ApiKeyStore.clearCloudKey(p.id);
                if (ApiKeyStore.engine().equals(p.id)) ApiKeyStore.setEngine("local");
                showSetup();
            });
            row.add(Box.createHorizontalStrut(10));
            row.add(remove);
        }
        card.add(row);
        card.add(Box.createVerticalStrut(8));
        card.add(error);
        return card;
    }

    private static JPasswordField keyField(String name, boolean saved, String placeholder) {
        JPasswordField field = new JPasswordField();
        field.putClientProperty("JTextField.placeholderText", saved ? I18n.t("Une clé est enregistrée") : placeholder);
        field.putClientProperty("JTextField.padding", new Insets(0, 12, 0, 12));
        field.getAccessibleContext().setAccessibleName(name);
        field.setMaximumSize(new Dimension(520, 42));
        field.setPreferredSize(new Dimension(520, 42));
        field.setAlignmentX(Component.LEFT_ALIGNMENT);
        return field;
    }

    private static void addField(JPanel card, String title, JComponent field) {
        card.add(label(title, Theme.font(Font.BOLD, 13), Theme.DARK));
        card.add(Box.createVerticalStrut(6));
        card.add(field);
        card.add(Box.createVerticalStrut(6));
        card.add(label(I18n.t("La clé reste sur cet ordinateur : elle n'est enregistrée ni dans le code ni dans la base de données."),
                Theme.font(Font.PLAIN, 12), Theme.MUTED));
        card.add(Box.createVerticalStrut(14));
    }

    /** A setup card with its title (and "En service" when this model is the one answering) and text. */
    private static RoundedPanel setupCard(String title, boolean active, String text) {
        RoundedPanel card = new RoundedPanel(16, Theme.SURFACE, active ? Theme.PRIMARY : Theme.BORDER);
        card.setLayout(new RtlBoxLayout(card, BoxLayout.Y_AXIS));
        card.setBorder(BorderFactory.createEmptyBorder(20, 28, 20, 28));
        card.setAlignmentX(Component.LEFT_ALIGNMENT);
        card.add(label(active ? "<html>" + title + "&nbsp;&nbsp; " + Theme.checkHtml() + " " + I18n.t("En service") + "</html>" : title,
                Theme.font(Font.BOLD, 17), active ? Theme.PRIMARY_TEXT : Theme.DARK));
        card.add(Box.createVerticalStrut(8));
        card.add(label("<html><div" + I18n.htmlAlign() + " style='width:" + (560 * 3 / 4) + "px'>" + text + "</div></html>",
                Theme.font(Font.PLAIN, 13), Theme.MUTED));
        card.add(Box.createVerticalStrut(14));
        return card;
    }

    private static JPanel buttonRow(JButton first) {
        JPanel row = new JPanel(new FlowLayout(FlowLayout.LEADING, 0, 0));
        row.setOpaque(false);
        row.setAlignmentX(Component.LEFT_ALIGNMENT);
        row.add(first);
        return row;
    }

    // =====================================================================
    // Chat
    // =====================================================================
    /** Shows the conversation on the page (taking it back from the small window if it was there). */
    private void showChat() {
        setupShown = false;
        refreshStatus();
        chat.setCompact(false);
        chatCard.removeAll();
        chatCard.add(chat, BorderLayout.CENTER);
        body.removeAll();
        body.add(chatCard, BorderLayout.CENTER);
        body.revalidate();
        body.repaint();
        chat.focusInput();
    }

    /** A message was sent with no model ready: the page shows the "Modèle IA" cards. */
    private void openSetupFromChat() {
        if (!canChooseModel) {                               // the answer stays in the conversation
            chat.error(I18n.t(NOT_SET));
            return;
        }
        showSetup();
        if (!isShowing()) {                                  // sent from the small window: open the page
            java.awt.Container shell = SwingUtilities.getAncestorOfClass(AppShell.class, chat);
            if (shell instanceof AppShell s) s.openAssistantPage();
        }
    }

    /** Each time the page appears, it takes the conversation back from the small window. */
    @Override public void addNotify() {
        super.addNotify();
        if (!setupShown) showChat();
    }

    private static JLabel label(String text, Font f, Color c) {
        return ChatView.label(text, f, c);
    }
}
