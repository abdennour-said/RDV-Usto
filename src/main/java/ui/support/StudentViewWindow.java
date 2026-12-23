package ui.support;

import dao.SupportDao;
import model.Role;
import model.Ticket;
import model.User;
import ui.common.I18n;
import ui.common.NotificationCenter;
import ui.common.NotificationsScreen;
import ui.common.RoundedPanel;
import ui.common.RtlBoxLayout;
import ui.common.ScrollPage;
import ui.common.Theme;
import ui.student.MyAccountScreen;
import ui.student.MyAppointmentsScreen;
import ui.student.MySupportScreen;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.ButtonGroup;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JLayer;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JToggleButton;
import javax.swing.SwingUtilities;
import javax.swing.SwingWorker;
import javax.swing.plaf.LayerUI;
import java.awt.AWTEvent;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.ComponentOrientation;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.util.function.Supplier;

/**
 * "Voir comme l'étudiant": the student's own screens (appointments, notifications, support requests,
 * account), exactly as the student sees them, in a separate window, in READ-ONLY mode.
 *
 * Opened only when the student allowed it on an open help request ({@link SupportDao#openAccountView}
 * refuses otherwise); every opening is written to the audit log and the student's activity, and the student
 * is told. Read-only is enforced on the screens themselves: a transparent pane over each screen catches
 * every click (only the mouse wheel and the scroll bars still work) and the keys that would press a button
 * are swallowed, so nothing can be changed, sent or marked as read from here.
 */
public final class StudentViewWindow {
    private StudentViewWindow() {}

    /** Checks the consent (in the background), then opens the window; a refusal is explained. */
    public static void open(Component parent, User member, int studentId, String studentName) {
        new SwingWorker<Ticket, Void>() {
            @Override protected Ticket doInBackground() throws Exception {
                return new SupportDao().openAccountView(studentId, member);
            }
            @Override protected void done() {
                try {
                    show(parent, new User(studentId, studentName, "", Role.STUDENT, null), get());
                } catch (Exception ex) {
                    JOptionPane.showMessageDialog(parent,
                            I18n.t("L'étudiant n'a pas autorisé la consultation de son compte. Demandez-lui de cocher « J'autorise le support à consulter mon compte » sur sa demande d'aide."),
                            I18n.t("Voir comme l'étudiant"), JOptionPane.INFORMATION_MESSAGE);
                }
            }
        }.execute();
    }

    private static void show(Component parent, User student, Ticket allowedBy) {
        JDialog d = new JDialog(SwingUtilities.getWindowAncestor(parent),
                I18n.f("Compte de {0} (lecture seule)", student.fullName()), JDialog.ModalityType.MODELESS);
        JPanel root = new JPanel(new BorderLayout());
        root.setBackground(Theme.CREAM);

        // the orange banner: impossible to forget that this is someone else's account
        RoundedPanel banner = new RoundedPanel(0, Theme.WARNING_BG, null);
        banner.setLayout(new BorderLayout(16, 0));
        banner.setBorder(BorderFactory.createEmptyBorder(12, 20, 12, 20));
        JPanel words = new JPanel();
        words.setOpaque(false);
        words.setLayout(new RtlBoxLayout(words, BoxLayout.Y_AXIS));
        words.add(SupportUi.label(I18n.f("Mode consultation : lecture seule — compte de {0}", student.fullName()),
                Theme.font(Font.BOLD, 14), Theme.WARNING));
        words.add(SupportUi.label(I18n.f("Autorisé par l'étudiant sur la demande {0}. Rien ne peut être modifié ; l'étudiant est prévenu de cette consultation.",
                allowedBy.reference()), Theme.font(Font.PLAIN, 12), Theme.DARK));
        banner.add(words, BorderLayout.CENTER);
        JButton close = SupportUi.button(I18n.t("Fermer"), false);
        close.addActionListener(e -> d.dispose());
        JPanel end = new JPanel(new FlowLayout(FlowLayout.TRAILING, 0, 0));
        end.setOpaque(false);
        end.add(close);
        banner.add(end, BorderLayout.LINE_END);
        root.add(banner, BorderLayout.NORTH);

        // the student's pages, chosen on the left
        JPanel center = new JPanel(new BorderLayout());
        center.setOpaque(false);
        JPanel tabs = new JPanel();
        tabs.setBackground(Theme.SURFACE);
        tabs.setLayout(new RtlBoxLayout(tabs, BoxLayout.Y_AXIS));
        tabs.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createMatteBorder(0, 0, 0, 1, Theme.BORDER),
                BorderFactory.createEmptyBorder(18, 12, 18, 12)));
        tabs.add(SupportUi.label(I18n.t("Pages de l'étudiant"), Theme.font(Font.BOLD, 12), Theme.MUTED));
        tabs.add(Box.createVerticalStrut(10));
        NotificationCenter notifications = new NotificationCenter(student, key -> { });   // never started: no reminders sent
        ButtonGroup group = new ButtonGroup();
        addTab(tabs, group, center, I18n.t("Mes rendez-vous"), () -> new MyAppointmentsScreen(student), true);
        addTab(tabs, group, center, I18n.t("Notifications"), () -> new NotificationsScreen(notifications, I18n.t("Espace étudiant")), false);
        addTab(tabs, group, center, I18n.t("Support"), () -> new MySupportScreen(student), false);
        addTab(tabs, group, center, I18n.t("Mon compte"), () -> new MyAccountScreen(student), false);
        tabs.add(Box.createVerticalGlue());
        root.add(tabs, BorderLayout.LINE_START);
        root.add(center, BorderLayout.CENTER);

        d.setContentPane(root);
        d.getRootPane().registerKeyboardAction(e -> d.dispose(),
                javax.swing.KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), JComponent.WHEN_IN_FOCUSED_WINDOW);
        d.setSize(1300, 800);
        d.setLocationRelativeTo(parent);
        d.applyComponentOrientation(I18n.rtl() ? ComponentOrientation.RIGHT_TO_LEFT : ComponentOrientation.LEFT_TO_RIGHT);
        d.setVisible(true);
    }

    private static void addTab(JPanel tabs, ButtonGroup group, JPanel center, String name, Supplier<JComponent> screen, boolean first) {
        JToggleButton b = new JToggleButton(name);
        b.setFont(Theme.font(Font.BOLD, 13));
        b.setHorizontalAlignment(JToggleButton.LEADING);
        b.setFocusPainted(false);
        b.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        b.setAlignmentX(Component.LEFT_ALIGNMENT);
        b.setMaximumSize(new Dimension(200, 38));
        b.setPreferredSize(new Dimension(180, 38));
        Runnable showIt = () -> {
            center.removeAll();
            center.add(new ScrollPage(readOnly(screen.get())), BorderLayout.CENTER);
            center.applyComponentOrientation(I18n.rtl() ? ComponentOrientation.RIGHT_TO_LEFT : ComponentOrientation.LEFT_TO_RIGHT);
            center.revalidate();
            center.repaint();
        };
        b.addActionListener(e -> showIt.run());
        group.add(b);
        tabs.add(b);
        tabs.add(Box.createVerticalStrut(4));
        if (first) {
            b.setSelected(true);
            showIt.run();
        }
    }

    /**
     * The screen behind a transparent pane: clicks never reach it (the mouse wheel still scrolls the page,
     * which is outside), and Enter / Space / typing are swallowed. Also covers parts loaded later.
     */
    static JComponent readOnly(JComponent screen) {
        JLayer<JComponent> layer = new JLayer<>(screen, new LayerUI<>() {
            @Override public void installUI(JComponent c) {
                super.installUI(c);
                ((JLayer<?>) c).setLayerEventMask(AWTEvent.KEY_EVENT_MASK);
            }
            @Override public void uninstallUI(JComponent c) {
                ((JLayer<?>) c).setLayerEventMask(0);
                super.uninstallUI(c);
            }
            @Override protected void processKeyEvent(KeyEvent e, JLayer<? extends JComponent> l) {
                int k = e.getKeyCode();
                boolean move = k == KeyEvent.VK_TAB || k == KeyEvent.VK_UP || k == KeyEvent.VK_DOWN
                        || k == KeyEvent.VK_PAGE_UP || k == KeyEvent.VK_PAGE_DOWN || k == KeyEvent.VK_ESCAPE;
                if (!move || e.getID() == KeyEvent.KEY_TYPED) e.consume();
            }
        });
        JPanel glass = new JPanel();
        glass.setOpaque(false);
        // the pane takes every mouse event (having listeners is enough), then lets through only what scrolls:
        // the wheel, sent to what is under the mouse (an inner table scrolls, else the page), and the scroll bars
        MouseAdapter swallow = new MouseAdapter() {
            private Component grabbed;                       // the scroll bar being dragged

            private Component under(java.awt.event.MouseEvent e) {
                java.awt.Point p = SwingUtilities.convertPoint(glass, e.getPoint(), screen);
                Component c = SwingUtilities.getDeepestComponentAt(screen, p.x, p.y);
                return c == null ? screen : c;
            }

            private void forward(java.awt.event.MouseEvent e, Component to) {
                to.dispatchEvent(SwingUtilities.convertMouseEvent(glass, e, to));
            }

            private boolean scrollBar(Component c) {
                return c instanceof javax.swing.JScrollBar || SwingUtilities.getAncestorOfClass(javax.swing.JScrollBar.class, c) != null;
            }

            @Override public void mouseWheelMoved(java.awt.event.MouseWheelEvent e) { forward(e, under(e)); }

            @Override public void mousePressed(java.awt.event.MouseEvent e) {
                Component c = under(e);
                grabbed = scrollBar(c) ? c : null;
                if (grabbed != null) forward(e, grabbed);
            }

            @Override public void mouseDragged(java.awt.event.MouseEvent e) { if (grabbed != null) forward(e, grabbed); }

            @Override public void mouseReleased(java.awt.event.MouseEvent e) {
                if (grabbed != null) forward(e, grabbed);
                grabbed = null;
            }
        };
        glass.addMouseListener(swallow);
        glass.addMouseMotionListener(swallow);               // no hover, no drag (except a scroll bar)
        glass.addMouseWheelListener(swallow);
        glass.setCursor(Cursor.getDefaultCursor());
        layer.setGlassPane(glass);
        glass.setVisible(true);
        return layer;
    }
}
