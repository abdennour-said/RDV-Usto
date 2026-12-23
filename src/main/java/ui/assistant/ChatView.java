package ui.assistant;

import ui.common.Motion;
import ui.common.Maw3idiMark;
import model.Role;
import model.User;
import ui.common.Buttons;
import ui.common.FitPanel;
import ui.common.I18n;
import ui.common.RoundedPanel;
import ui.common.RtlBoxLayout;
import ui.common.Theme;
import ui.common.VoiceTarget;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import ui.support.NewTicketDialog;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Insets;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

/**
 * The conversation itself: messages, confirmation cards and the input line. One per window, shown
 * either on the "Assistant" page (wide) or in the small window of the round button (compact): the
 * same conversation follows the user from one to the other.
 */
public class ChatView extends JPanel implements AssistantChat.Listener, VoiceTarget {
    private final User user;
    private final Runnable needSetup;                        // no model ready: show the "Modèle IA" page
    private ClaudeChat claude;                               // one conversation per model, created when first used
    private LocalChat local;
    private final Map<CloudChat.Provider, CloudChat> clouds = new EnumMap<>(CloudChat.Provider.class);

    private final JPanel messages = new JPanel();
    private final JScrollPane scroll = new JScrollPane();
    private final JTextField input = new JTextField();
    private final JButton send = Buttons.primary(I18n.t("Envoyer"));
    private final JLabel status = new JLabel(" ");
    private final JPanel suggestions = new FitPanel(null);
    private final List<Runnable> resizers = new ArrayList<>();   // re-wrap the texts when the width changes
    private boolean compact;
    private Timer dots;
    private Maw3idiFace face;                                 // the page header's face (null in the small window)
    private JComponent thinkingRow, typingRow;               // the animated "…" bubbles
    private final Timer typingStop = new Timer(1200, e -> hideTyping());
    private CompletableFuture<Boolean> pending;              // a confirmation card still waiting for an answer
    private JButton pendingYes, pendingNo;                   // its buttons, clicked by a spoken "oui" / "non"

    // voice mode: the user speaks (microphone button or Ctrl+Maj+V) and the answers are read aloud
    private final VoiceInput voice = new VoiceInput();
    private final JButton mic = new JButton();
    private boolean voiceMode;                               // the last message was spoken: answer aloud

    public ChatView(User user, Runnable needSetup) {
        super(new BorderLayout());
        this.user = user;
        this.needSetup = needSetup;
        setOpaque(false);

        messages.setOpaque(false);
        messages.setLayout(new RtlBoxLayout(messages, BoxLayout.Y_AXIS));
        messages.setBorder(BorderFactory.createEmptyBorder(12, 12, 12, 12));
        JPanel top = new WidthTracking();                      // keeps the messages at the top, as wide as the area
        top.setOpaque(false);
        top.add(messages, BorderLayout.NORTH);
        scroll.setViewportView(top);
        scroll.setBorder(null);
        scroll.setOpaque(false);
        scroll.getViewport().setOpaque(false);
        scroll.getVerticalScrollBar().setUnitIncrement(18);
        scroll.setHorizontalScrollBarPolicy(JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        add(scroll, BorderLayout.CENTER);

        // input row
        // the input line: one rounded bar with the text, the microphone and the send button
        RoundedPanel bottom = new RoundedPanel(26, Theme.CREAM, Theme.BORDER);   // a soft grey bar inside the white card
        bottom.setLayout(new BorderLayout(8, 0));
        bottom.setBorder(BorderFactory.createEmptyBorder(5, 16, 5, 6));
        input.putClientProperty("JTextField.placeholderText", I18n.t("Écrivez votre message…"));
        input.putClientProperty("FlatLaf.style", "borderWidth: 0; focusWidth: 0; innerFocusWidth: 0");
        input.setBorder(BorderFactory.createEmptyBorder(0, 2, 0, 2));
        input.setOpaque(false);
        input.setFont(Theme.BODY);
        input.addFocusListener(new java.awt.event.FocusAdapter() {
            @Override public void focusGained(java.awt.event.FocusEvent e) { bottom.setBorderColor(Theme.ACCENT); }
            @Override public void focusLost(java.awt.event.FocusEvent e) { bottom.setBorderColor(Theme.BORDER); }
        });
        typingStop.setRepeats(false);
        input.getDocument().addDocumentListener(new javax.swing.event.DocumentListener() {
            private void typed() {
                if (input.getText().isBlank()) { hideTyping(); return; }
                if (face != null) face.heardKey();
                showTyping();
                typingStop.restart();
            }
            @Override public void insertUpdate(javax.swing.event.DocumentEvent e) { typed(); }
            @Override public void removeUpdate(javax.swing.event.DocumentEvent e) { typed(); }
            @Override public void changedUpdate(javax.swing.event.DocumentEvent e) { }
        });
        input.getAccessibleContext().setAccessibleName(I18n.t("Message pour Maw3idi"));
        input.addActionListener(e -> submit());
        send.addActionListener(e -> submit());
        bottom.add(input, BorderLayout.CENTER);
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.TRAILING, 6, 0));
        buttons.setOpaque(false);
        buttons.add(mic);
        buttons.add(send);
        bottom.add(buttons, BorderLayout.LINE_END);
        setUpMic();
        status.setFont(Theme.font(Font.ITALIC, 12));
        status.setForeground(Theme.MUTED);
        status.setBorder(BorderFactory.createEmptyBorder(0, 10, 0, 10));
        JPanel south = new JPanel(new BorderLayout());
        south.setOpaque(false);
        JPanel statusRow = new JPanel(new BorderLayout());
        statusRow.setOpaque(false);
        statusRow.add(status, BorderLayout.CENTER);
        if (user.role() == Role.STUDENT) statusRow.add(supportLink(), BorderLayout.LINE_END);
        south.add(statusRow, BorderLayout.NORTH);
        JPanel bottomBox = new JPanel(new BorderLayout());
        bottomBox.setOpaque(false);
        bottomBox.setBorder(BorderFactory.createEmptyBorder(8, 6, 4, 6));
        bottomBox.add(bottom, BorderLayout.CENTER);
        south.add(bottomBox, BorderLayout.CENTER);
        south.add(privacyLine(), BorderLayout.SOUTH);
        add(south, BorderLayout.SOUTH);

        sizeInputRow();
        welcome();
    }

    // =====================================================================
    // Wide (page) or compact (small window)
    // =====================================================================
    /** Compact: narrower messages, for the small window of the round button. */
    public void setCompact(boolean compact) {
        if (this.compact == compact) return;
        this.compact = compact;
        sizeInputRow();
        resizers.forEach(Runnable::run);
        refreshMessages();
    }

    private int bubbleMax() { return compact ? 250 : 560; }
    private int detailsWidth() { return compact ? 230 : 440; }

    private void sizeInputRow() {
        int h = compact ? 36 : 40;
        input.setPreferredSize(new Dimension(100, h));
        mic.setPreferredSize(new Dimension(h, h));
        send.putClientProperty("JButton.buttonType", "roundRect");
        send.setPreferredSize(new Dimension(Buttons.primary(I18n.t("Envoyer")).getPreferredSize().width + (compact ? 8 : 20), h));
        revalidate();
    }

    public void focusInput() {
        SwingUtilities.invokeLater(input::requestFocusInWindow);
    }

    /** The page header's face: it listens while the user types and thinks with the model. */
    public void setFace(Maw3idiFace f) { this.face = f; }

    /** "…" on the user's side while they type (gone 1.2 s after the last key, or when sent). */
    private void showTyping() {
        if (typingRow != null) return;
        typingRow = row(new TypingDots(true), true, false);
        messages.add(typingRow);
        refreshMessages();
    }

    private void hideTyping() {
        typingStop.stop();
        if (typingRow == null) return;
        messages.remove(typingRow);
        typingRow = null;
        refreshMessages();
    }

    /** "…" on Maw3idi's side while the model works. */
    private void showThinking() {
        hideThinking();
        hideTyping();
        thinkingRow = row(new TypingDots(false), false, true);
        messages.add(thinkingRow);
        refreshMessages();
    }

    private void hideThinking() {
        if (thinkingRow == null) return;
        messages.remove(thinkingRow);
        thinkingRow = null;
        messages.revalidate();
        messages.repaint();
    }

    /** Three dots that bounce one after the other: grey on Maw3idi's side, tinted on the user's. */
    private static final class TypingDots extends JPanel {
        private final boolean mine;
        private final Timer timer;
        private final long start = System.currentTimeMillis();

        TypingDots(boolean mine) {
            this.mine = mine;
            setOpaque(false);
            setPreferredSize(new Dimension(64, 38));
            getAccessibleContext().setAccessibleName(mine ? I18n.t("Vous écrivez…") : I18n.t("Maw3idi réfléchit"));
            timer = new Timer(33, e -> repaint());
        }

        @Override public void addNotify() { super.addNotify(); if (!Motion.reduced()) timer.start(); }
        @Override public void removeNotify() { timer.stop(); super.removeNotify(); }

        @Override protected void paintComponent(java.awt.Graphics g) {
            java.awt.Graphics2D g2 = (java.awt.Graphics2D) g.create();
            g2.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING, java.awt.RenderingHints.VALUE_ANTIALIAS_ON);
            int w = getWidth(), h = getHeight();
            Color bg = mine ? new Color(Theme.PRIMARY.getRed(), Theme.PRIMARY.getGreen(), Theme.PRIMARY.getBlue(), 40) : Theme.CREAM;
            g2.setColor(bg);
            g2.fillRoundRect(0, 0, w - 1, h - 1, 18, 18);
            if (!mine) {
                g2.setColor(Theme.BORDER);
                g2.drawRoundRect(0, 0, w - 1, h - 1, 18, 18);
            }
            double t = (System.currentTimeMillis() - start) / 1000.0;
            for (int i = 0; i < 3; i++) {
                double phase = t * 2 * Math.PI * 1.4 - i * 0.7;              // a wave from left to right
                double up = Motion.reduced() ? 0 : Math.max(0, Math.sin(phase));
                float alpha = (float) (0.45 + 0.55 * up);
                Color c = mine ? Theme.PRIMARY : Theme.MUTED;
                g2.setColor(new Color(c.getRed(), c.getGreen(), c.getBlue(), (int) (255 * alpha)));
                int cx = w / 2 - 14 + i * 14, cy = (int) (h / 2 - 4 * up);
                g2.fillOval(cx - 4, cy - 4, 8, 8);
            }
            g2.dispose();
        }
    }

    // =====================================================================
    // Model
    // =====================================================================
    /** The conversation of the chosen model. */
    private AssistantChat chat() {
        String engine = ApiKeyStore.engine();
        switch (engine) {
            case "claude" -> {
                if (claude == null) claude = new ClaudeChat(user);
                return claude;
            }
            case "local" -> {
                if (local == null) local = new LocalChat(user);
                return local;
            }
            default -> {
                CloudChat.Provider p = CloudChat.Provider.of(engine);
                if (p == null) p = CloudChat.Provider.GROQ;
                return clouds.computeIfAbsent(p, k -> new CloudChat(k, user));
            }
        }
    }

    /** After a change of key or model name: the next message uses the new settings. */
    void forget(CloudChat.Provider p) {
        clouds.remove(p);
    }

    /** "Nouvelle conversation": forgets everything and shows the welcome message again. */
    public void newConversation() {
        if (pending != null && !pending.isDone()) pending.complete(false);   // a waiting card counts as "Annuler"
        VoiceOutput.stop();
        voice.stop();
        if (claude != null) claude.reset();
        if (local != null) local.reset();
        clouds.values().forEach(CloudChat::reset);
        welcome();
        status.setText(" ");
    }

    // =====================================================================
    // Conversation
    // =====================================================================
    private void welcome() {
        messages.removeAll();
        resizers.clear();
        addBubble(I18n.f("Bonjour {0} ! Je suis Maw3idi, l'assistant de RDV USTO. Que puis-je faire pour vous ?", firstName()), false);
        Handoff.clear();                                        // the greeting says nothing about the problem
        suggestions.removeAll();
        suggestions.setLayout(new FlowLayout(FlowLayout.LEADING, 0, 0));
        suggestions.setOpaque(false);
        suggestions.setAlignmentX(Component.LEFT_ALIGNMENT);
        for (String s : suggestionsFor(user.role())) {
            JButton chip = new JButton(s);
            chip.setFont(Theme.font(Font.PLAIN, 13));
            chip.setForeground(Theme.PRIMARY_TEXT);
            chip.putClientProperty("FlatLaf.style", "arc: 999; borderWidth: 1; focusWidth: 0");
            chip.setCursor(java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.HAND_CURSOR));
            chip.addActionListener(e -> {
                input.setText(s);
                submit();
            });
            chip.setPreferredSize(new Dimension(chip.getPreferredSize().width + 16, 34));
            JPanel cell = new JPanel(new FlowLayout(FlowLayout.LEADING, 0, 0));
            cell.setOpaque(false);
            cell.setBorder(BorderFactory.createEmptyBorder(0, 0, 6, 6));
            cell.add(chip);
            suggestions.add(cell);
        }
        suggestions.setBorder(BorderFactory.createEmptyBorder(0, 42, 0, 0));   // under the bubble, after the avatar
        messages.add(suggestions);
        refreshMessages();
    }

    private static List<String> suggestionsFor(Role role) {
        return switch (role) {
            case STUDENT -> List.of(I18n.t("Je veux un rendez-vous à la Scolarité"), I18n.t("Quels sont mes rendez-vous ?"),
                    I18n.t("Comment obtenir une attestation de scolarité ?"));
            case MANAGER, DEPT_MANAGER -> List.of(I18n.t("Quels rendez-vous sont en attente ?"), I18n.t("Montre-moi les nouvelles demandes"),
                    I18n.t("Annonce une fermeture du guichet jeudi"));
            case ADMIN -> List.of(I18n.t("Résume l'activité d'aujourd'hui"), I18n.t("Quels services n'ont pas de responsable ?"),
                    I18n.t("Envoie une annonce à tous les étudiants"));
            case SUPPORT -> List.of(I18n.t("Comment un étudiant change-t-il son mot de passe ?"),
                    I18n.t("Que signifie un rendez-vous « En attente » ?"), I18n.t("Quels services existent ?"));
        };
    }

    private String firstName() {
        String n = user.fullName().trim();
        int space = n.indexOf(' ');
        return space > 0 ? n.substring(0, space) : n;
    }

    private void submit() {
        sendText(input.getText().strip(), false);
    }

    /** Sends a message; {@code spoken}: it came from the microphone, so the answer is read aloud. */
    private void sendText(String text, boolean spoken) {
        if (text.isEmpty() || !send.isEnabled()) return;
        if (!ApiKeyStore.ready()) {
            needSetup.run();
            return;
        }
        voiceMode = spoken;
        if (!spoken) VoiceOutput.stop();
        messages.remove(suggestions);
        input.setText("");
        hideTyping();
        addBubble(text, true);
        chat().send(spoken ? AssistantChat.VOICE_MARK + text : text, this);
    }

    // =====================================================================
    // AssistantChat.Listener (called from the background thread)
    // =====================================================================
    @Override public void assistantText(String text) {
        SwingUtilities.invokeLater(() -> {
            addBubble(text, false);
            if (voiceMode) VoiceOutput.speak(text, null);
        });
    }

    @Override public void confirm(AssistantTools.Confirmation c, CompletableFuture<Boolean> answer) {
        SwingUtilities.invokeLater(() -> {
            addConfirmation(c, answer);
            if (voiceMode) askByVoice(c, answer, 0);
        });
    }

    @Override public void actionDone(String summary, boolean ok) {
        SwingUtilities.invokeLater(() -> {
            addNote(summary, ok, ok ? Theme.SUCCESS : Theme.MUTED);
            if (voiceMode) VoiceOutput.speak(summary, null);
        });
    }

    @Override public void busy(boolean busy) {
        SwingUtilities.invokeLater(() -> {
            send.setEnabled(!busy);
            input.setEnabled(!busy);
            if (dots != null) dots.stop();
            if (face != null) face.setThinking(busy);
            if (busy) showThinking(); else hideThinking();
            if (busy) {
                String base = I18n.t("Maw3idi réfléchit");
                int[] n = {0};
                status.setText(base + "…");
                dots = new Timer(450, e -> status.setText(base + ".".repeat(1 + (n[0]++ % 3))));
                dots.start();
            } else {
                status.setText(" ");
                input.requestFocusInWindow();
            }
        });
    }

    @Override public void error(String message) {
        SwingUtilities.invokeLater(() -> {
            addNote(message, false, Theme.ERROR);
            if (voiceMode) VoiceOutput.speak(message, null);
        });
    }

    // =====================================================================
    // Voice mode
    // =====================================================================
    private void setUpMic() {
        mic.setIcon(new MicIcon(false));
        mic.putClientProperty("JButton.buttonType", "roundRect");
        mic.setFocusPainted(true);
        mic.setCursor(java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.HAND_CURSOR));
        mic.addActionListener(e -> toggleVoice());
        micState(false);
        // Échap: silences the voice or closes the microphone (when neither, Échap does what it did before)
        javax.swing.Action quiet = new javax.swing.AbstractAction() {
            @Override public void actionPerformed(java.awt.event.ActionEvent e) {
                VoiceOutput.stop();
                voice.stop();
            }
            @Override public boolean isEnabled() { return VoiceOutput.isSpeaking() || voice.isRecording(); }
        };
        getInputMap(WHEN_ANCESTOR_OF_FOCUSED_COMPONENT).put(javax.swing.KeyStroke.getKeyStroke(java.awt.event.KeyEvent.VK_ESCAPE, 0), "voiceQuiet");
        getActionMap().put("voiceQuiet", quiet);
    }

    private void micState(boolean listening) {
        mic.setIcon(new MicIcon(listening));
        mic.setBackground(listening ? Theme.ERROR : null);
        String name = listening ? I18n.t("Arrêter l'écoute") : I18n.f("Parler à Maw3idi ({0})", VoiceTarget.shortcutName());
        mic.setToolTipText(name);
        mic.getAccessibleContext().setAccessibleName(name);
    }

    /**
     * The microphone button and the shortcut: starts listening; while the assistant speaks, silences it;
     * while listening, stops and sends what was said.
     */
    @Override public void toggleVoice() {
        if (VoiceOutput.isSpeaking()) {
            VoiceOutput.stop();
            return;
        }
        if (voice.isRecording()) {
            voice.stop();
            return;
        }
        if (!send.isEnabled()) return;                         // the assistant is still answering
        if (!ApiKeyStore.ready()) {
            needSetup.run();
            return;
        }
        listen(this::heard);
    }

    /** Opens the microphone (after the "bip"), then gives what was said ("" for nothing) to {@code then}. */
    private void listen(java.util.function.Consumer<String> then) {
        VoiceOutput.stop();
        VoiceOutput.listeningSound();
        micState(true);
        status.setText(I18n.t("Je vous écoute… parlez, puis faites une pause."));
        Timer afterBip = new Timer(260, e -> voice.start(wav -> {
            VoiceOutput.doneSound();
            if (wav == null) {
                SwingUtilities.invokeLater(() -> {
                    micState(false);
                    status.setText(" ");
                    then.accept("");
                });
                return;
            }
            SwingUtilities.invokeLater(() -> status.setText(I18n.t("Transcription…")));
            try {
                String text = voice.transcribe(wav);
                SwingUtilities.invokeLater(() -> {
                    micState(false);
                    status.setText(" ");
                    then.accept(text);
                });
            } catch (Exception ex) {
                SwingUtilities.invokeLater(() -> voiceProblem(ex.getMessage()));
            }
        }, ex -> SwingUtilities.invokeLater(() -> voiceProblem(I18n.t(
                "Le micro n'est pas disponible. Vérifiez qu'il est branché et que l'application a le droit de l'utiliser "
                + "(Mac : Réglages Système › Confidentialité › Micro).")))));
        afterBip.setRepeats(false);
        afterBip.start();
    }

    private void voiceProblem(String message) {
        micState(false);
        status.setText(" ");
        addNote(message == null ? I18n.t("La reconnaissance vocale a échoué.") : message, false, Theme.ERROR);
        VoiceOutput.speak(message, null);
    }

    private void heard(String text) {
        if (text.isBlank()) {
            VoiceOutput.speak(I18n.f("Je n'ai rien entendu. Appuyez sur {0} pour parler.", spokenShortcut()), null);
            return;
        }
        sendText(text, true);
    }

    /** Reads a confirmation card aloud, then listens for "oui" or "non". */
    private void askByVoice(AssistantTools.Confirmation c, CompletableFuture<Boolean> answer, int tries) {
        StringBuilder say = new StringBuilder();
        if (tries == 0) {
            say.append(c.title()).append(' ');
            for (String[] d : c.details()) say.append(d[0]).append(" : ").append(d[1]).append(". ");
            say.append(I18n.t("Dites oui pour confirmer, ou non pour annuler."));
        } else {
            say.append(I18n.t("Je n'ai pas compris. Dites oui ou non."));
        }
        VoiceOutput.speak(say.toString(), () -> {
            if (answer.isDone()) return;                        // already answered with a button
            listen(heard -> {
                if (answer.isDone()) return;
                Boolean yes = yesOrNo(heard);
                if (yes != null) {
                    (yes ? pendingYes : pendingNo).doClick();
                } else if (tries < 2) {
                    askByVoice(c, answer, tries + 1);
                } else {
                    VoiceOutput.speak(I18n.t("Utilisez le bouton Confirmer ou Annuler, ou appuyez sur Échap."), null);
                }
            });
        });
    }

    /** true for "oui", false for "non", null when it is neither (in French, English, Arabic or Darija). */
    static Boolean yesOrNo(String heard) {
        String s = " " + heard.toLowerCase(java.util.Locale.ROOT).replaceAll("[\\p{Punct}،؟]", " ").replaceAll("\\s+", " ") + " ";
        String[] no = {" non ", " no ", " nope ", " annule", " annuler ", " cancel", " لا ", " لاا ", " الغ", " ألغ", " إلغاء ", " pas ça "};
        String[] yes = {" oui ", " ouais ", " ouai ", " yes ", " yeah ", " yep ", " ok ", " okay ", " d accord ", " daccord ", " confirme",
                " vas y ", " sure ", " confirm", " نعم ", " أجل ", " اجل ", " ايه ", " إيه ", " اه ", " آه ", " واه ", " أكد", " اكد", " مؤكد ", " wah ", " iyeh "};
        for (String w : no) if (s.contains(w)) return false;
        for (String w : yes) if (s.contains(w)) return true;
        return null;
    }

    private static String spokenShortcut() {
        return I18n.t("Contrôle, Majuscule, V");
    }

    /** A microphone drawn with lines, white on red while listening. */
    private static final class MicIcon implements javax.swing.Icon {
        private final boolean on;
        MicIcon(boolean on) { this.on = on; }
        @Override public int getIconWidth() { return 20; }
        @Override public int getIconHeight() { return 20; }
        @Override public void paintIcon(Component c, java.awt.Graphics g, int x, int y) {
            java.awt.Graphics2D g2 = (java.awt.Graphics2D) g.create();
            g2.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING, java.awt.RenderingHints.VALUE_ANTIALIAS_ON);
            g2.translate(x, y);
            g2.setColor(on ? Color.WHITE : Theme.PRIMARY_TEXT);
            g2.setStroke(new java.awt.BasicStroke(1.7f, java.awt.BasicStroke.CAP_ROUND, java.awt.BasicStroke.JOIN_ROUND));
            g2.draw(new java.awt.geom.RoundRectangle2D.Float(7, 2, 6, 10, 6, 6));
            g2.draw(new java.awt.geom.Arc2D.Float(4, 5, 12, 10, 180, 180, java.awt.geom.Arc2D.OPEN));
            g2.drawLine(10, 15, 10, 18);
            g2.drawLine(7, 18, 13, 18);
            g2.dispose();
        }
    }

    // =====================================================================
    // Message parts
    // =====================================================================
    // =====================================================================
    // "Parler au support": a person of the support team takes over, with this conversation attached
    // =====================================================================
    /** One small grey line under the message bar: where the messages go (ApiKeyStore.privacyNotice). */
    private JComponent privacyLine() {
        javax.swing.JTextArea text = new javax.swing.JTextArea(ApiKeyStore.privacyNotice());
        text.setEditable(false);
        text.setFocusable(false);
        text.setLineWrap(true);
        text.setWrapStyleWord(true);
        text.setOpaque(false);
        text.setFont(Theme.font(Font.PLAIN, 11));
        text.setForeground(Theme.MUTED);
        text.setBorder(BorderFactory.createEmptyBorder(0, 16, 6, 16));
        text.setComponentOrientation(I18n.orientation());
        text.getAccessibleContext().setAccessibleName(I18n.t("Confidentialité"));
        return text;
    }

    private JButton supportLink() {
        JButton b = new JButton(I18n.t("Parler au support"));
        b.setFont(Theme.font(Font.BOLD, 12));
        b.setForeground(Theme.PRIMARY_TEXT);
        b.setContentAreaFilled(false);
        b.setBorderPainted(false);
        b.setCursor(java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.HAND_CURSOR));
        b.setToolTipText(I18n.t("Une personne de l'équipe support reprend votre demande, avec cette conversation."));
        b.getAccessibleContext().setAccessibleDescription(b.getToolTipText());
        b.addActionListener(e -> contactSupport());
        return b;
    }

    private void contactSupport() {
        String transcript = Handoff.transcript();
        String subject = Handoff.lastFrom(user.fullName());
        if (subject.length() > 90) subject = subject.substring(0, 89) + "…";
        NewTicketDialog.show(this, user, subject, model.TicketCategory.guess(transcript), transcript,
                id -> addNote(I18n.f("Demande {0} envoyée au support. La réponse arrivera dans « Support » et dans vos notifications.",
                        model.Ticket.reference(id)), true, Theme.SUCCESS));
    }

    private void addBubble(String text, boolean mine) {
        if (!mine) hideThinking();
        Handoff.add(mine ? user.fullName() : I18n.t("Maw3idi"), text);
        Color bg = mine ? Theme.PRIMARY : Theme.CREAM;
        Color fg = mine ? Color.WHITE : Theme.DARK;
        RoundedPanel bubble = new RoundedPanel(16, bg, mine ? null : Theme.BORDER);
        bubble.setLayout(new BorderLayout());
        bubble.setBorder(BorderFactory.createEmptyBorder(10, 14, 10, 14));
        JLabel l = new JLabel();
        l.setFont(Theme.BODY);
        l.setForeground(fg);
        FontMetrics fm = l.getFontMetrics(l.getFont());
        String html = mine ? escape(text).replace("\n", "<br>") : markdown(text);
        Runnable wrap = () -> {
            boolean wide = fm.stringWidth(text) > bubbleMax() || text.contains("\n");
            if (!wide && mine) l.setText(AssistantChat.plainText(text));   // short: plain text, one line (HTML mismeasures Arabic)
            else l.setText("<html><div" + I18n.htmlAlign() + (wide ? " style='width:" + (bubbleMax() * 3 / 4) + "px'" : "") + ">"
                    + html + "</div></html>");
        };
        wrap.run();
        resizers.add(wrap);
        l.getAccessibleContext().setAccessibleName((mine ? I18n.t("Vous : ") : I18n.t("Maw3idi : ")) + text);
        bubble.add(l, BorderLayout.CENTER);
        addRow(bubble, mine);
    }

    private void addConfirmation(AssistantTools.Confirmation c, CompletableFuture<Boolean> answer) {
        hideThinking();
        pending = answer;
        RoundedPanel card = new RoundedPanel(16, Theme.SURFACE, Theme.ACCENT);
        card.setLayout(new RtlBoxLayout(card, BoxLayout.Y_AXIS));
        card.setBorder(BorderFactory.createEmptyBorder(14, 18, 14, 18));
        card.add(label(c.title(), Theme.font(Font.BOLD, 15), Theme.DARK));
        card.add(Box.createVerticalStrut(10));
        for (String[] d : c.details()) {
            JLabel line = label("", Theme.font(Font.PLAIN, 13), Theme.DARK);
            Runnable wrap = () -> line.setText("<html><div" + I18n.htmlAlign() + " style='width:" + (detailsWidth() * 3 / 4) + "px'><b>"
                    + escape(d[0]) + "</b> : " + escape(d[1]).replace("\n", "<br>") + "</div></html>");
            wrap.run();
            resizers.add(wrap);
            card.add(line);
            card.add(Box.createVerticalStrut(4));
        }
        card.add(Box.createVerticalStrut(10));
        JButton yes = Buttons.primary(I18n.t("Confirmer"));
        JButton no = Buttons.secondary(I18n.t("Annuler"));
        pendingYes = yes;
        pendingNo = no;
        JPanel row = new JPanel(new FlowLayout(FlowLayout.LEADING, 0, 0));
        row.setOpaque(false);
        row.setAlignmentX(Component.LEFT_ALIGNMENT);
        row.add(yes);
        row.add(Box.createHorizontalStrut(8));
        row.add(no);
        card.add(row);
        yes.addActionListener(e -> {
            yes.setEnabled(false);
            no.setEnabled(false);
            answer.complete(true);
        });
        no.addActionListener(e -> {
            yes.setEnabled(false);
            no.setEnabled(false);
            answer.complete(false);
        });
        addRow(card, false);
        SwingUtilities.invokeLater(yes::requestFocusInWindow);
    }

    private void addNote(String text, boolean check, Color color) {
        JLabel l = label("", Theme.font(Font.BOLD, 12), color);
        String mark = check ? Theme.checkHtml() + "&nbsp; " : "";
        Runnable wrap = () -> l.setText("<html><div" + I18n.htmlAlign() + " style='width:" + (bubbleMax() * 3 / 4) + "px'>" + mark + escape(text) + "</div></html>");
        wrap.run();
        resizers.add(wrap);
        l.setBorder(BorderFactory.createEmptyBorder(2, 6, 2, 6));
        addRow(l, false);
    }

    /** One line of the conversation: the user's side (trailing) or the assistant's side (leading). */
    private void addRow(JComponent part, boolean mine) {
        boolean bubble = part instanceof RoundedPanel && !mine;
        JComponent row = row(part, mine, bubble);
        boolean typing = typingRow != null;
        if (typing) messages.remove(typingRow);             // the "…" bubbles always stay last
        messages.add(row);
        messages.add(Box.createVerticalStrut(10));
        if (typing) messages.add(typingRow);
        refreshMessages();
    }

    /** A line of the conversation; Maw3idi's bubbles get its small face on the starting side. */
    private JComponent row(JComponent part, boolean mine, boolean avatar) {
        JPanel row = new FitPanel(new FlowLayout(mine ? FlowLayout.TRAILING : FlowLayout.LEADING, 0, 0));
        row.setAlignmentX(Component.LEFT_ALIGNMENT);
        if (!mine) {
            JLabel face = new JLabel(avatar ? Maw3idiMark.badge(32) : (javax.swing.Icon) null);
            face.setPreferredSize(new Dimension(42, 32));
            face.setVerticalAlignment(JLabel.TOP);
            face.setHorizontalAlignment(JLabel.LEADING);
            row.add(face);
        }
        row.add(part);
        row.setComponentOrientation(I18n.orientation());
        return row;
    }

    private void refreshMessages() {
        messages.revalidate();
        messages.repaint();
        SwingUtilities.invokeLater(() -> {
            var bar = scroll.getVerticalScrollBar();
            bar.setValue(bar.getMaximum());
        });
    }

    /** The scrolled content: always exactly as wide as the visible area, so long lines wrap instead of hiding. */
    private static final class WidthTracking extends JPanel implements javax.swing.Scrollable {
        WidthTracking() { super(new BorderLayout()); }
        @Override public Dimension getPreferredScrollableViewportSize() { return getPreferredSize(); }
        @Override public int getScrollableUnitIncrement(java.awt.Rectangle r, int o, int d) { return 18; }
        @Override public int getScrollableBlockIncrement(java.awt.Rectangle r, int o, int d) { return r.height - 40; }
        @Override public boolean getScrollableTracksViewportWidth() { return true; }
        @Override public boolean getScrollableTracksViewportHeight() { return false; }
    }

    // =====================================================================
    // Helpers
    // =====================================================================
    static JLabel label(String text, Font f, Color c) {
        JLabel l = new JLabel(text);
        l.setFont(f);
        l.setForeground(c);
        l.setAlignmentX(Component.LEFT_ALIGNMENT);
        return l;
    }

    /**
     * Text made safe for the HTML of a label: special spaces and hyphens become ordinary ones
     * ({@link AssistantChat#plainText}), and any character the app's font does not have (an emoji, a
     * rare symbol) is drawn with the system font instead of showing an empty box.
     */
    private static String escape(String s) {
        s = AssistantChat.plainText(s).replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
        Font font = Theme.font(Font.PLAIN, 13);
        StringBuilder out = new StringBuilder(s.length());
        s.codePoints().forEach(cp -> {
            String ch = new String(Character.toChars(cp));
            if (cp < 128 || cp == '\n' || font.canDisplay(cp)) out.append(ch);
            else out.append("<span style='font-family:Dialog'>").append(ch).append("</span>");
        });
        return out.toString();
    }

    /** The little Markdown the model uses: **bold**, *italic*, "- " lists, titles, line breaks. Everything else is shown as text. */
    private static String markdown(String text) {
        StringBuilder out = new StringBuilder();
        for (String line : escape(text).split("\n", -1)) {
            String l = line.replaceAll("\\*\\*(.+?)\\*\\*", "<b>$1</b>");
            l = l.replaceAll("(?<![*\\w])\\*(?!\\s)([^*]+?)(?<!\\s)\\*(?![*\\w])", "<i>$1</i>");
            if (l.matches("\\s*[-*] .*")) l = "•&nbsp;" + l.replaceFirst("\\s*[-*] ", "");
            if (l.matches("#{1,4} .*")) l = "<b>" + l.replaceFirst("#{1,4} ", "") + "</b>";
            if (out.length() > 0) out.append("<br>");
            out.append(l);
        }
        return out.toString();
    }
}
