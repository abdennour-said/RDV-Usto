package ui.common;

import model.User;

import javax.swing.JComponent;
import javax.swing.JFrame;
import javax.swing.JLayeredPane;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.Font;

public class AppShell extends JFrame {
    private final JPanel content = new JPanel(new BorderLayout());
    private AssistantBubble bubble;                            // the round assistant button, if any
    private boolean assistantPageShown;
    private Runnable openAssistantPage;
    private java.util.function.Supplier<JComponent> popupContent;
    private RoundedPanel popup;                                // the small chat window above the button
    private final JPanel popupBody = new JPanel(new BorderLayout());
    private final SidebarMenu sidebar;
    private User guideUser;                                    // the guide: for whom, and how it opens pages
    /** True while the guide runs: pages then open at once, without the glass transition. */
    private boolean guiding;
    /** Speed of the page change (seconds): pages change many times a day, so a space may want it quicker. */
    private double pageResponse = 0.32;   // page change: the same glass effect, a little quicker
    private java.util.function.Consumer<String> guidePages;

    /** The page area, with the assistant button floating above it in the bottom corner. */
    private final JLayeredPane stage = new JLayeredPane() {
        @Override public void doLayout() {
            content.setBounds(0, 0, getWidth(), getHeight());
            if (bubble != null) {
                int margin = 22, s = AssistantBubble.SIZE;
                boolean ltr = getComponentOrientation().isLeftToRight();
                int x = ltr ? getWidth() - s - margin : margin;
                bubble.setBounds(x, getHeight() - s - margin, s, s);
                if (popup != null) {
                    int w = Math.min(390, getWidth() - 2 * margin);
                    int h = Math.min(560, getHeight() - s - margin - 10 - 12);
                    int px = ltr ? getWidth() - w - margin : margin;
                    popup.setBounds(px, getHeight() - s - margin - 10 - h, w, h);
                    if (popupShadow != null) {                   // the shadow layer: around the window, a bit larger
                        int d = 24;
                        popupShadow.setBounds(px - d, getHeight() - s - margin - 10 - h - d, w + 2 * d, h + 2 * d);
                    }
                }
            }
        }

        @Override public Dimension getPreferredSize() { return content.getPreferredSize(); }

    };
    private static java.awt.Rectangle keptBounds;
    private static int keptState;

    /** The next window opens exactly where this one is (used when it is rebuilt in another language). */
    public static void keepBoundsOf(JFrame old) {
        keptBounds = old.getBounds();
        keptState = old.getExtendedState();
    }

    public AppShell(User user, String spaceName, SidebarMenu sidebar) {
        this(user, spaceName, sidebar, null);
    }

    /** {@code notifications} may be null (no bell). */
    public AppShell(User user, String spaceName, SidebarMenu sidebar, NotificationCenter notifications) {
        super(Brand.shortName() + " — " + spaceName);
        setDefaultCloseOperation(EXIT_ON_CLOSE);
        setLayout(new BorderLayout());
        getContentPane().setBackground(Theme.CREAM);
        this.sidebar = sidebar;
        // USTO-Pay's layout: the menu runs from the top to the bottom of the window (logo at its top, the
        // person at its bottom); the page column has only a slim tool row (guide, bell) and the footer
        JPanel column = new JPanel(new BorderLayout());
        column.setBackground(Theme.CREAM);
        column.add(new TopBar(user, notifications, sidebar != null), BorderLayout.NORTH);
        content.setBackground(Theme.CREAM);
        stage.add(content, JLayeredPane.DEFAULT_LAYER);
        column.add(stage, BorderLayout.CENTER);
        column.add(new Footer(), BorderLayout.SOUTH);
        if (sidebar != null) {
            add(sidebar, BorderLayout.LINE_START);
            sidebar.showUser(user, notifications == null ? null : notifications::openProfile);
        }
        add(column, BorderLayout.CENTER);
        setSize(1280, 800);
        setMinimumSize(new Dimension(1100, 700));
        setLocationRelativeTo(null);
        if (keptBounds != null) {
            setBounds(keptBounds);
            setExtendedState(keptState);
            keptBounds = null;
        }
    }

    /** Replaces the page shown in the middle of the window. */
    public void showScreen(JComponent screen) {
        // never a hard cut between pages: see Glass
        // (not while the guide runs: it jumps from page to page and must not wait for the transition)
        java.awt.image.BufferedImage before = !guiding && isShowing() && content.getComponentCount() > 0 && content.getWidth() > 0
                ? Transitions.snapshot(content) : null;
        content.removeAll();
        content.add(screen, BorderLayout.CENTER);
        A11y.retrofit(screen);                                           // spoken names, keyboard links
        javax.swing.SwingUtilities.invokeLater(() -> A11y.retrofit(screen));          // and what was added on load
        new javax.swing.Timer(2500, e -> A11y.retrofit(screen)) {{ setRepeats(false); start(); }};   // after the data arrived
        // the assistant page marks itself: no need for the button there
        assistantPageShown = Boolean.TRUE.equals(screen.getClientProperty(ASSISTANT_PAGE));
        if (bubble != null) bubble.setVisible(!assistantPageShown);
        if (assistantPageShown) closeAssistantPopupNow();
        content.revalidate();
        content.repaint();
        if (before != null) {
            // the liquid-glass change: the old page frosts over and sinks back, the new one comes into focus
            content.validate();
            Glass.morph(stage, content.getBounds(), before, content, 0, pageResponse);
        }
    }

    // =====================================================================
    // The step-by-step guide
    // =====================================================================
    /**
     * Turns on the guide of this window: F1 and the footer's "Guide" start it. With {@code firstLogin},
     * it also starts by itself (after the welcome animation) when this user has never seen it.
     * @param openPage opens a page by its menu key (the guide walks through the pages)
     */
    public void enableGuide(User user, java.util.function.Consumer<String> openPage, boolean firstLogin) {
        this.guideUser = user;
        this.guidePages = openPage;
        getRootPane().getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW)
                .put(javax.swing.KeyStroke.getKeyStroke(java.awt.event.KeyEvent.VK_F1, 0), "startGuide");
        getRootPane().getActionMap().put("startGuide", new javax.swing.AbstractAction() {
            @Override public void actionPerformed(java.awt.event.ActionEvent e) { startGuide(); }
        });
        if (!firstLogin) return;
        new javax.swing.SwingWorker<Boolean, Void>() {
            @Override protected Boolean doInBackground() { return new dao.UserDao().guideSeen(user.id()); }
            @Override protected void done() {
                try {
                    if (get()) return;
                } catch (Exception ex) {
                    return;
                }
                // wait for the "Bienvenue" animation to end, then start
                javax.swing.Timer wait = new javax.swing.Timer(300, null);
                wait.addActionListener(e -> {
                    if (!isDisplayable()) {
                        wait.stop();
                        return;
                    }
                    if (getGlassPane() instanceof WelcomeOverlay && getGlassPane().isVisible()) return;
                    wait.stop();
                    startGuide();
                });
                wait.start();
            }
        }.execute();
    }

    /** Starts the guide (F1, the footer's "Guide", or the first login); at the end, the page shown before comes back. */
    public void startGuide() {
        if (guideUser == null) return;
        closeAssistantPopup();
        String before = sidebar == null ? null : sidebar.activeKey();
        User user = guideUser;
        guiding = true;
        GuideOverlay.start(this, sidebar, GuideSteps.forRole(user.role()), guidePages, () -> {
            if (before != null) guidePages.accept(before);
            guiding = false;
            new Thread(() -> new dao.UserDao().markGuideSeen(user.id()), "guide-seen").start();   // not again at login
        });
    }

    /** True while the step-by-step guide is running over this window. */
    public boolean isGuiding() { return guiding; }

    /** How fast pages change, in seconds (default 0.46). */
    public void setPageResponse(double seconds) { this.pageResponse = seconds; }

    /** True when this window has a guide (the footer shows its "Guide" link). */
    public boolean hasGuide() { return guideUser != null; }

    /** Client property set on the assistant page. */
    public static final String ASSISTANT_PAGE = "rdv.assistantPage";

    /**
     * Shows the round assistant button on every page. A click opens a small chat window above it
     * ({@code chat} gives its content); "Agrandir" in that window calls {@code openPage}.
     */
    public void enableAssistantButton(Runnable openPage, java.util.function.Supplier<JComponent> chat) {
        if (bubble != null) return;
        this.openAssistantPage = openPage;
        this.popupContent = chat;
        bubble = new AssistantBubble(this::toggleAssistantPopup);
        installVoiceShortcut();
        bubble.setVisible(!assistantPageShown);
        stage.add(bubble, JLayeredPane.PALETTE_LAYER);
        stage.revalidate();
    }

    // =====================================================================
    // Automatic sign-out after inactivity (administrator's "Sessions" setting)
    // =====================================================================
    private java.awt.event.AWTEventListener activityListener;
    private javax.swing.Timer idleTimer;
    private volatile long lastActivity = System.currentTimeMillis();

    /**
     * Signs the user out after the number of minutes without mouse or keyboard activity set by the
     * administrator (nothing happens when the setting is 0). {@code logout} is the menu's "Se
     * déconnecter"; a message then explains why the login window came back.
     */
    public void enableIdleLogout(Runnable logout) {
        new javax.swing.SwingWorker<Integer, Void>() {
            @Override protected Integer doInBackground() { return new dao.PlatformDao().settingsOrDefaults().idleLogoutMinutes(); }
            @Override protected void done() {
                int minutes;
                try {
                    minutes = get();
                } catch (Exception ex) {
                    return;
                }
                if (minutes <= 0 || !isDisplayable()) return;
                long limit = minutes * 60_000L;
                activityListener = e -> lastActivity = System.currentTimeMillis();
                java.awt.Toolkit.getDefaultToolkit().addAWTEventListener(activityListener,
                        java.awt.AWTEvent.MOUSE_EVENT_MASK | java.awt.AWTEvent.MOUSE_MOTION_EVENT_MASK
                      | java.awt.AWTEvent.KEY_EVENT_MASK | java.awt.AWTEvent.MOUSE_WHEEL_EVENT_MASK);
                idleTimer = new javax.swing.Timer(15_000, t -> {
                    if (System.currentTimeMillis() - lastActivity < limit) return;
                    stopIdleWatch();
                    logout.run();
                    JOptionPane.showMessageDialog(null,
                            I18n.f("Vous avez été déconnecté après {0} minutes sans activité.", minutes),
                            I18n.t("Session expirée"), JOptionPane.INFORMATION_MESSAGE);
                });
                idleTimer.start();
            }
        }.execute();
    }

    private void stopIdleWatch() {
        if (idleTimer != null) idleTimer.stop();
        if (activityListener != null) java.awt.Toolkit.getDefaultToolkit().removeAWTEventListener(activityListener);
        idleTimer = null;
        activityListener = null;
    }

    @Override public void dispose() {
        stopIdleWatch();
        super.dispose();
    }

    /** Opens the full "Assistant" page (from the small window). */
    public void openAssistantPage() {
        closeAssistantPopup();
        if (openAssistantPage != null) openAssistantPage.run();
    }

    private void toggleAssistantPopup() {
        if (popup != null && popup.isVisible()) {
            closeAssistantPopup();
            return;
        }
        if (popup == null) {
            popup = buildPopup();
            popupShadow = new PopupShadow();
            stage.add(popupShadow, Integer.valueOf(JLayeredPane.POPUP_LAYER - 1));   // just under the window
        }
        popupBody.removeAll();
        popupBody.add(popupContent.get(), BorderLayout.CENTER);   // the conversation comes here
        stage.doLayout();                                          // the window's place, above the button
        if (grow == null) grow = new Transitions.Grow(stage, popup, bubble);
        java.awt.Component focus = popupContent.get();
        grow.open(() -> {                                          // grows out of the round button
            stage.repaint();
            if (focus instanceof ui.common.VoiceTarget) javax.swing.SwingUtilities.invokeLater(focus::requestFocusInWindow);
        });
    }

    private Transitions.Grow grow;
    private PopupShadow popupShadow;

    /**
     * The soft shadow under the open assistant window: its own transparent layer just below the window, so
     * the page keeps Swing's normal painting (only the parts that change are repainted). Never takes clicks.
     */
    private final class PopupShadow extends JComponent {
        @Override public boolean contains(int x, int y) { return false; }
        @Override protected void paintComponent(java.awt.Graphics g) {
            if (popup == null || !popup.isVisible()) return;
            int d = 24;
            Depth.shadow((java.awt.Graphics2D) g, d, d, getWidth() - 2 * d, getHeight() - 2 * d, 18, 18);
        }
    }

    /** Closes at once, with no motion (when the conversation moves to the Assistant page). */
    private void closeAssistantPopupNow() {
        if (popup == null || !popup.isVisible()) return;
        popup.setVisible(false);
        stage.repaint();
    }

    /**
     * Ctrl+Maj+V (⌃⇧V on a Mac), from any page: opens the assistant and starts listening, so a person
     * who cannot see the screen does not have to find the round button. Pressed again: stops.
     */
    private void installVoiceShortcut() {
        javax.swing.KeyStroke key = javax.swing.KeyStroke.getKeyStroke(java.awt.event.KeyEvent.VK_V,
                java.awt.event.InputEvent.CTRL_DOWN_MASK | java.awt.event.InputEvent.SHIFT_DOWN_MASK);
        getRootPane().getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).put(key, "assistantVoice");
        getRootPane().getActionMap().put("assistantVoice", new javax.swing.AbstractAction() {
            @Override public void actionPerformed(java.awt.event.ActionEvent e) { voiceShortcut(); }
        });
        if (bubble != null) bubble.getAccessibleContext().setAccessibleDescription(
                I18n.f("Raccourci pour parler à Maw3idi : {0}", VoiceTarget.shortcutName()));
    }

    private void voiceShortcut() {
        if (popupContent == null) return;
        if (!assistantPageShown && (popup == null || !popup.isVisible())) toggleAssistantPopup();
        VoiceTarget target = findVoiceTarget(assistantPageShown ? content : popupBody);
        if (target != null) target.toggleVoice();
    }

    private static VoiceTarget findVoiceTarget(java.awt.Container c) {
        if (c instanceof VoiceTarget v) return v;
        for (java.awt.Component k : c.getComponents()) {
            if (k instanceof java.awt.Container cc) {
                VoiceTarget v = findVoiceTarget(cc);
                if (v != null) return v;
            }
        }
        return null;
    }

    private void closeAssistantPopup() {
        if (popup == null || !popup.isVisible()) return;
        if (grow == null) grow = new Transitions.Grow(stage, popup, bubble);
        grow.close(() -> {                                         // shrinks back into the round button
            if (bubble != null && bubble.isVisible()) bubble.requestFocusInWindow();
        });
    }

    private RoundedPanel buildPopup() {
        RoundedPanel p = new RoundedPanel(18, Theme.SURFACE, Theme.WARM_BORDER);
        p.setLayout(new BorderLayout());
        p.setBorder(javax.swing.BorderFactory.createEmptyBorder(10, 10, 8, 10));
        p.getAccessibleContext().setAccessibleName(I18n.t("Maw3idi"));

        JPanel header = new JPanel(new BorderLayout(8, 0));
        header.setOpaque(false);
        header.setBorder(javax.swing.BorderFactory.createCompoundBorder(
                javax.swing.BorderFactory.createMatteBorder(0, 0, 1, 0, Theme.BORDER),
                javax.swing.BorderFactory.createEmptyBorder(2, 6, 8, 2)));
        javax.swing.JLabel title = new javax.swing.JLabel(I18n.t("Maw3idi"));
        title.setFont(Theme.font(java.awt.Font.BOLD, 15));
        title.setForeground(Theme.DARK);
        header.add(title, BorderLayout.CENTER);
        JPanel tools = new JPanel(new java.awt.FlowLayout(java.awt.FlowLayout.TRAILING, 2, 0));
        tools.setOpaque(false);
        javax.swing.JButton expand = headerButton("↗", I18n.t("Agrandir"));
        expand.addActionListener(e -> openAssistantPage());
        javax.swing.JButton close = headerButton("✕", I18n.t("Fermer"));
        close.addActionListener(e -> closeAssistantPopup());
        tools.add(expand);
        tools.add(close);
        header.add(tools, BorderLayout.LINE_END);
        p.add(header, BorderLayout.NORTH);

        popupBody.setOpaque(false);
        p.add(popupBody, BorderLayout.CENTER);

        // Échap closes the small window
        p.getInputMap(JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT)
                .put(javax.swing.KeyStroke.getKeyStroke(java.awt.event.KeyEvent.VK_ESCAPE, 0), "closeAssistant");
        p.getActionMap().put("closeAssistant", new javax.swing.AbstractAction() {
            @Override public void actionPerformed(java.awt.event.ActionEvent e) { closeAssistantPopup(); }
        });
        p.setVisible(false);
        stage.add(p, JLayeredPane.POPUP_LAYER);
        return p;
    }

    private static javax.swing.JButton headerButton(String symbol, String name) {
        javax.swing.JButton b = new javax.swing.JButton(symbol);
        b.putClientProperty("JButton.buttonType", "toolBarButton");
        b.setFont(Theme.symbolFont(Font.PLAIN, 15));          // ✕ and ↗ are not in the app's fonts
        b.setForeground(Theme.MUTED);
        b.setToolTipText(name);
        b.getAccessibleContext().setAccessibleName(name);
        b.setPreferredSize(new Dimension(32, 30));
        b.setCursor(java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.HAND_CURSOR));
        return b;
    }
}