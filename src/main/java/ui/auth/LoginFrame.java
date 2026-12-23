package ui.auth;

import ui.common.ScrollPage;

import ui.common.Motion;

import ui.common.Slide;

import ui.common.A11y;

import ui.common.RtlBoxLayout;
import ui.common.I18n;
import ui.common.LanguageSwitch;
import dao.UserDao;
import model.User;
import ui.common.RoleRouter;
import ui.common.RoundedPanel;
import ui.common.Theme;
import ui.common.Brand;
import ui.common.ServiceIcon;
import ui.common.Depth;
import ui.common.Buttons;
import ui.common.NavIcon;
import ui.common.TouchId;

import javax.swing.*;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.Ellipse2D;
import java.net.URL;
import java.util.Optional;

public class LoginFrame extends JFrame {
    /** Small texts on the coloured left panel: a soft white, readable on every accent and mode. */
    private static final Color ON_PANEL = new Color(255, 255, 255, 200);

    private final JTextField emailField = new JTextField();
    private final JPasswordField passField = new JPasswordField();
    private final JLabel errorLabel = label(" ", Theme.SMALL, Theme.ERROR);
    private final JButton loginBtn = new JButton(I18n.t("Se connecter"));
    /** "Continuer avec Touch ID": shown only on a Mac where an account turned Touch ID on. */
    private final JButton touchBtn = Buttons.secondary(I18n.t("Se connecter avec Touch ID"));
    private final Component touchGap = Box.createVerticalStrut(10);
    /** The Touch ID button inside its press wrapper (shown and hidden together). */
    private JComponent touchHolder;
    /** Fast-turning arc shown in the sign-in button while the server checks the password. */
    private final LoginMotion.Spinner spinner = new LoginMotion.Spinner(loginBtn, 18, Color.WHITE);
    /** The form side settles in once when the window opens (not after a language or light/dark change). */
    private final LoginMotion.Entrance entrance = new LoginMotion.Entrance();
    private static boolean rebuilding;
    /** True while the server checks a password: the button keeps its colour (spinner inside) but ignores clicks. */
    private boolean busy;
    private final UserDao userDao = new UserDao();
    private final dao.PlatformDao platformDao = new dao.PlatformDao();
    /** Shown above the form while the administrator has put the platform in maintenance. */
    private final RoundedPanel maintenanceBanner = new RoundedPanel(12, Theme.WARNING_BG, Theme.WARNING);
    private final JLabel maintenanceText = new JLabel();

    public LoginFrame() {
        this(null, false);
    }

    /** Used after sign-up: opens the login with the new account's email already filled in. */
    public LoginFrame(String prefilledEmail) {
        this(prefilledEmail, false);
    }

    /** @param registering open on the "Créer un compte" form */
    public LoginFrame(String prefilledEmail, boolean registering) {
        super(Brand.shortName() + " — " + I18n.t("Connexion"));
        setDefaultCloseOperation(EXIT_ON_CLOSE);
        // USTO-Pay's sign-in: the coloured artwork on one half, the form on the other (mirrored in Arabic)
        JPanel halves = new JPanel(new GridLayout(1, 2));
        halves.add(new ArtPanel());
        halves.add(entrance.wrap(buildFormSide()));
        setContentPane(halves);

        setSize(1280, 800);
        setMinimumSize(new Dimension(980, 720));
        setLocationRelativeTo(null);
        getRootPane().setDefaultButton(loginBtn); // Enter key = login
        // a new language: rebuild this window at the same place, keeping the e-mail typed so far
        I18n.setReloader(this::rebuild);
        if (prefilledEmail != null) emailField.setText(prefilledEmail);
        showForm(registering, false);
        if (!rebuilding) addWindowListener(new java.awt.event.WindowAdapter() {
            @Override public void windowOpened(java.awt.event.WindowEvent e) { entrance.play(); }
        });
    }

    /** The same window again (new language or light/dark), at the same place, with the e-mail kept. */
    private void rebuild() {
        java.awt.Rectangle bounds = getBounds();
        String email = emailField.getText();
        dispose();
        rebuilding = true;
        LoginFrame again;
        try {
            again = new LoginFrame(email, registering);
        } finally {
            rebuilding = false;
        }
        again.setBounds(bounds);
        again.setVisible(true);
    }

    // =====================================================================
    // The artwork half: logo, the live booking demo, the slogan
    // =====================================================================
    private static final class ArtPanel extends JPanel {
        ArtPanel() {
            super(new BorderLayout());
            setBorder(BorderFactory.createEmptyBorder(52, 56, 60, 56));
            getAccessibleContext().setAccessibleName(Brand.fullName());

            JPanel brand = new JPanel(new FlowLayout(FlowLayout.LEADING, 0, 0));
            brand.setOpaque(false);
            javax.swing.Icon logo = Brand.logo(60);
            if (logo != null) {
                JLabel l = new JLabel(logo);
                l.setBorder(BorderFactory.createEmptyBorder(0, 0, 0, 14));
                brand.add(l);
            }
            JPanel names = new JPanel();
            names.setOpaque(false);
            names.setLayout(new RtlBoxLayout(names, BoxLayout.Y_AXIS));
            names.add(label(Brand.shortName(), Theme.font(Font.BOLD, 26), Color.WHITE));
            names.add(label(I18n.t("Portail de rendez-vous"), Theme.font(Font.PLAIN, 15), ON_PANEL));
            brand.add(names);
            add(brand, BorderLayout.NORTH);

            add(new BookingDemo(), BorderLayout.CENTER);   // the app booking an appointment by itself

            JPanel words = new JPanel();
            words.setOpaque(false);
            words.setLayout(new RtlBoxLayout(words, BoxLayout.Y_AXIS));
            words.add(lines(I18n.t("<html>Votre université,<br>votre espace.</html>"), Theme.font(Font.BOLD, 40), Color.WHITE));
            words.add(Box.createVerticalStrut(12));
            words.add(lines("<html>" + I18n.t("<html>Accédez à votre portail de rendez-vous<br>").replace("<html>", "")
                    + I18n.t("universitaires et gérez vos démarches<br>")
                    + I18n.t("en toute simplicité.</html>"), Theme.font(Font.PLAIN, 16), ON_PANEL));
            add(words, BorderLayout.SOUTH);
        }

        /** The accent towards indigo, with two large soft circles (USTO-Pay's background). */
        @Override protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            int w = getWidth(), h = getHeight();
            g2.setPaint(new GradientPaint(0, 0, Theme.PRIMARY, w, h, Theme.GRADIENT_END));
            g2.fillRect(0, 0, w, h);
            g2.setColor(new Color(255, 255, 255, 18));
            g2.fill(new Ellipse2D.Float(w * 0.55f, -h * 0.18f, w * 0.9f, w * 0.9f));
            g2.setColor(new Color(255, 255, 255, 14));
            g2.fill(new Ellipse2D.Float(-w * 0.35f, h * 0.62f, w * 0.85f, w * 0.85f));
            g2.dispose();
        }
    }

    // =====================================================================
    // The form half
    // =====================================================================
    private final Tabs tabs = new Tabs();
    private JPanel loginForm;
    private boolean registering;
    private final JPanel holder = new JPanel(new GridBagLayout());
    private final ScrollPage scroller = new ScrollPage(holder);
    /** The area where the forms change places; the slide plays over it. */
    private final JLayeredPane formStage = new JLayeredPane() {
        @Override public void doLayout() { scroller.setBounds(0, 0, getWidth(), getHeight()); }
    };

    private JPanel buildFormSide() {
        JPanel side = new JPanel(new BorderLayout());
        side.setBackground(Theme.CREAM);

        JPanel north = new JPanel();
        north.setOpaque(false);
        north.setLayout(new BoxLayout(north, BoxLayout.Y_AXIS));
        JPanel top = new JPanel(new FlowLayout(FlowLayout.TRAILING, 10, 0));
        top.setOpaque(false);
        top.setBorder(BorderFactory.createEmptyBorder(28, 32, 0, 28));
        top.add(new LanguageSwitch(false));
        top.add(LoginMotion.pressable(new ModeButton(this::toggleMode), 0.92));
        north.add(top);
        JPanel tabRow = new JPanel(new FlowLayout(FlowLayout.CENTER, 0, 0));
        tabRow.setOpaque(false);
        tabRow.setBorder(BorderFactory.createEmptyBorder(26, 0, 4, 0));
        tabRow.add(tabs);
        north.add(tabRow);
        side.add(north, BorderLayout.NORTH);

        holder.setOpaque(false);
        holder.setBorder(BorderFactory.createEmptyBorder(18, 32, 32, 32));
        scroller.setOpaque(false);
        scroller.getViewport().setOpaque(false);
        formStage.add(scroller, JLayeredPane.DEFAULT_LAYER);
        side.add(formStage, BorderLayout.CENTER);
        loginForm = buildForm();
        return side;
    }

    /**
     * Shows the sign-in or the sign-up form in place (no other window). With {@code animate}, the forms slide
     * like pages on a phone: sign-up comes in from the reading side, sign-in comes back from the other.
     */
    private void showForm(boolean register, boolean animate) {
        java.awt.image.BufferedImage before = animate && scroller.isShowing() ? Slide.snapshot(scroller) : null;
        registering = register;
        holder.removeAll();
        JComponent form;
        if (register) {
            RegisterForm r = new RegisterForm(() -> showForm(false, true), email -> {
                emailField.setText(email);                     // the new account, ready to sign in
                passField.setText("");
                showForm(false, true);
            });
            getRootPane().setDefaultButton(r.submitButton());
            form = r;
        } else {
            getRootPane().setDefaultButton(loginBtn);
            form = loginForm;
        }
        holder.add(form);
        tabs.select(register, animate);
        setTitle(Brand.shortName() + " — " + (register ? I18n.t("Créer un compte") : I18n.t("Connexion")));
        holder.revalidate();
        scroller.validate();
        scroller.getVerticalScrollBar().setValue(0);
        holder.repaint();
        if (before != null) Slide.push(formStage, scroller.getBounds(), before, scroller, register ? 1 : -1);
        SwingUtilities.invokeLater(() -> {                     // the keyboard starts in the first field
            if (!register) (emailField.getText().isBlank() ? emailField : passField).requestFocusInWindow();
            else form.transferFocus();
        });
    }

    private static final int FORM_WIDTH = RegisterForm.WIDTH;

    private JPanel buildForm() {
        JPanel form = new JPanel() {
            @Override public Dimension getPreferredSize() { return new Dimension(FORM_WIDTH, super.getPreferredSize().height); }
        };
        form.setOpaque(false);
        form.setLayout(new RtlBoxLayout(form, BoxLayout.Y_AXIS));

        form.add(label(I18n.t("Bienvenue !"), Theme.font(Font.BOLD, 36), Theme.DARK));
        form.add(Box.createVerticalStrut(8));
        form.add(lines(I18n.t("Connectez-vous avec vos identifiants pour continuer."), Theme.font(Font.PLAIN, 15), Theme.MUTED));
        form.add(Box.createVerticalStrut(22));
        JComponent banner = maintenanceBanner();
        banner.setAlignmentX(Component.LEFT_ALIGNMENT);
        banner.setMaximumSize(new Dimension(FORM_WIDTH, Integer.MAX_VALUE));
        form.add(banner);
        form.add(Box.createVerticalStrut(6));

        form.add(label(I18n.t("E-mail ou matricule"), Theme.font(Font.BOLD, 13), Theme.MUTED));
        form.add(Box.createVerticalStrut(7));
        styleField(emailField, "prenom.nom@univ-usto.dz", I18n.t("E-mail ou matricule"));
        emailField.setToolTipText(I18n.t("prenom.nom@univ-usto.dz ou matricule (étudiants)"));
        form.add(emailField);
        form.add(Box.createVerticalStrut(16));
        form.add(label(I18n.t("Mot de passe"), Theme.font(Font.BOLD, 13), Theme.MUTED));
        form.add(Box.createVerticalStrut(7));
        styleField(passField, I18n.t("Votre mot de passe"), I18n.t("Mot de passe"));
        form.add(passField);
        form.add(Box.createVerticalStrut(10));

        JLabel forgot = label(I18n.t("Mot de passe oublié ?"), Theme.font(Font.PLAIN, 13), Theme.ACCENT);
        forgot.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        forgot.addMouseListener(new MouseAdapter() {
            @Override public void mouseEntered(MouseEvent e) { underline(forgot, true); }
            @Override public void mouseExited(MouseEvent e) { underline(forgot, false); }
            @Override public void mouseClicked(MouseEvent e) {
                JOptionPane.showMessageDialog(LoginFrame.this,
                    I18n.t("Contactez l'administration de l'université pour réinitialiser votre mot de passe."));
            }
        });
        JPanel forgotRow = new JPanel(new BorderLayout());
        forgotRow.setOpaque(false);
        forgotRow.setAlignmentX(Component.LEFT_ALIGNMENT);
        forgotRow.add(forgot, BorderLayout.LINE_END);
        forgotRow.setMaximumSize(new Dimension(FORM_WIDTH, 20));
        form.add(forgotRow);
        form.add(Box.createVerticalStrut(8));
        errorLabel.setAlignmentX(Component.LEFT_ALIGNMENT);
        form.add(errorLabel);
        form.add(Box.createVerticalStrut(14));

        loginBtn.setFont(Theme.font(Font.BOLD, 16));
        loginBtn.setBackground(Theme.PRIMARY);
        loginBtn.setForeground(Color.WHITE);
        loginBtn.setFocusPainted(false);
        loginBtn.putClientProperty("FlatLaf.style", "borderWidth: 0; arc: 14");
        loginBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        loginBtn.setAlignmentX(Component.LEFT_ALIGNMENT);
        loginBtn.setPreferredSize(new Dimension(FORM_WIDTH, 50));
        loginBtn.setMaximumSize(new Dimension(FORM_WIDTH, 50));
        loginBtn.addActionListener(e -> attemptLogin());
        form.add(LoginMotion.pressable(loginBtn, 0.97));
        form.add(touchGap);
        NavIcon finger = new NavIcon("fingerprint", 22);
        finger.setColor(Theme.PRIMARY_TEXT);
        touchBtn.setIcon(finger);
        touchBtn.setIconTextGap(10);
        touchBtn.setFont(Theme.font(Font.BOLD, 15));
        touchBtn.setAlignmentX(Component.LEFT_ALIGNMENT);
        touchBtn.setPreferredSize(new Dimension(FORM_WIDTH, 50));
        touchBtn.setMaximumSize(new Dimension(FORM_WIDTH, 50));
        touchBtn.getAccessibleContext().setAccessibleName(I18n.t("Se connecter avec Touch ID"));
        touchBtn.addActionListener(e -> attemptTouchId());
        touchHolder = touchBtn;                            // Buttons already gives it the press
        form.add(touchHolder);
        showTouchId(false);
        checkTouchId();
        form.add(Box.createVerticalStrut(16));
        form.add(label(I18n.t("Accès sécurisé pour les utilisateurs autorisés"), Theme.font(Font.PLAIN, 13), Theme.MUTED));
        return form;
    }

    /**
     * "Se connecter | Créer un compte": a segmented control whose white pill slides (a spring) to the chosen
     * side, as in Instagram or Strava. Each half is a real button (Tab, Space, screen readers).
     */
    private final class Tabs extends JPanel {
        private final JToggleButton in = tab(I18n.t("Se connecter"));
        private final JToggleButton up = tab(I18n.t("Créer un compte"));
        private double thumb;                                  // 0 = first half, 1 = second half
        private final Motion.Spring slide = new Motion.Spring(0, 0.82, 0.34, 0.002, v -> {
            thumb = v;
            repaint();
        });

        Tabs() {
            super(new GridLayout(1, 2, 0, 0));
            setOpaque(false);
            setBorder(BorderFactory.createEmptyBorder(3, 3, 3, 3));
            ButtonGroup group = new ButtonGroup();
            group.add(in);
            group.add(up);
            in.addActionListener(e -> { if (registering) showForm(false, true); });
            up.addActionListener(e -> { if (!registering) showForm(true, true); });
            add(in);
            add(up);
            int half = Math.max(in.getPreferredSize().width, up.getPreferredSize().width);
            Dimension d = new Dimension(Math.max(340, 2 * half + 6), 46);
            setPreferredSize(d);
            setMaximumSize(d);
            getAccessibleContext().setAccessibleName(I18n.t("Connexion"));
        }

        void select(boolean second, boolean animate) {
            (second ? up : in).setSelected(true);
            if (animate) slide.animateTo(second ? 1 : 0);
            else slide.jumpTo(second ? 1 : 0);
        }

        private JToggleButton tab(String text) {
            JToggleButton b = new JToggleButton(text) {
                @Override protected void paintComponent(Graphics g) {
                    // the label darkens as the pill arrives under it, instead of switching at the click
                    double near = 1 - Math.min(1, Math.abs(thumb - (this == up ? 1 : 0)));
                    setForeground(mix(Theme.MUTED, Theme.DARK, near));
                    super.paintComponent(g);
                }
            };
            b.setFont(Theme.font(Font.BOLD, 14));
            b.setContentAreaFilled(false);
            b.setBorderPainted(false);
            b.setFocusPainted(false);
            b.setOpaque(false);
            b.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            b.setBorder(BorderFactory.createEmptyBorder(6, 22, 6, 22));
            b.getModel().addChangeListener(e -> repaint());
            b.addFocusListener(new java.awt.event.FocusAdapter() {
                @Override public void focusGained(java.awt.event.FocusEvent e) { repaint(); }
                @Override public void focusLost(java.awt.event.FocusEvent e) { repaint(); }
            });
            return b;
        }

        /** The grey track, then the pill at its sliding place (under the two labels). */
        @Override protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            int w = getWidth(), h = getHeight();
            g2.setColor(Theme.isDark() ? Theme.SOFT : Theme.NEUTRAL_BG);
            g2.fillRoundRect(0, 0, w - 1, h - 1, 14, 14);
            int pw = (w - 6) / 2, ph = h - 6;
            boolean ltr = getComponentOrientation().isLeftToRight();
            double t = ltr ? thumb : 1 - thumb;
            int px = 3 + (int) Math.round(t * pw);
            // a little stretch while it moves: the "liquid" feel
            double stretch = Math.sin(Math.PI * Math.max(0, Math.min(1, thumb))) * 10;
            g2.setColor(new Color(0, 0, 0, Theme.isDark() ? 60 : 22));
            g2.fillRoundRect((int) (px - stretch / 2), 4, (int) (pw + stretch), ph, 11, 11);
            g2.setColor(Theme.isDark() ? new Color(0x636366) : Theme.SURFACE);
            g2.fillRoundRect((int) (px - stretch / 2), 3, (int) (pw + stretch), ph - 1, 11, 11);
            for (JToggleButton b : new JToggleButton[]{in, up}) {
                if (!b.isFocusOwner()) continue;
                g2.setColor(Theme.ACCENT);
                g2.setStroke(new BasicStroke(2f));
                g2.drawRoundRect(b.getX() + 1, b.getY() + 1, b.getWidth() - 3, b.getHeight() - 3, 11, 11);
            }
            g2.dispose();
        }
    }

    /** Light ↔ dark, remembered on this computer (each account then opens in its own saved choice). */
    private void toggleMode() {
        Theme.apply(Theme.isDark() ? Theme.Mode.LIGHT : Theme.Mode.DARK, Theme.accent());
        Theme.rememberLocally();
        rebuild();
    }

    /** The round moon (or sun, in dark mode) button beside the languages. */
    private static final class ModeButton extends JButton {
        ModeButton(Runnable toggle) {
            String name = Theme.isDark() ? I18n.t("Mode clair") : I18n.t("Mode sombre");
            setToolTipText(name);
            getAccessibleContext().setAccessibleName(name);
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setOpaque(false);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            setPreferredSize(new Dimension(40, 40));
            getModel().addChangeListener(e -> repaint());
            addFocusListener(new java.awt.event.FocusAdapter() {
                @Override public void focusGained(java.awt.event.FocusEvent e) { repaint(); }
                @Override public void focusLost(java.awt.event.FocusEvent e) { repaint(); }
            });
            addActionListener(e -> SwingUtilities.invokeLater(toggle));
        }

        @Override protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            int w = getWidth(), h = getHeight(), cx = w / 2, cy = h / 2;
            if (getModel().isRollover() || isFocusOwner()) {
                g2.setColor(Theme.isDark() ? Theme.SOFT : Theme.NEUTRAL_BG);
                g2.fillOval(0, 0, w - 1, h - 1);
            }
            if (isFocusOwner()) {
                g2.setColor(Theme.ACCENT);
                g2.setStroke(new BasicStroke(2f));
                g2.drawOval(1, 1, w - 3, h - 3);
            }
            g2.setColor(Theme.DARK);
            g2.setStroke(new BasicStroke(1.7f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            if (Theme.isDark()) {                                    // a sun: back to light
                g2.drawOval(cx - 5, cy - 5, 10, 10);
                for (int i = 0; i < 8; i++) {
                    double a = Math.PI / 4 * i;
                    g2.drawLine((int) Math.round(cx + Math.cos(a) * 8), (int) Math.round(cy + Math.sin(a) * 8),
                                (int) Math.round(cx + Math.cos(a) * 10.5), (int) Math.round(cy + Math.sin(a) * 10.5));
                }
            } else {                                                 // a crescent moon: to dark
                java.awt.geom.Area moon = new java.awt.geom.Area(new Ellipse2D.Float(cx - 8, cy - 8, 16, 16));
                moon.subtract(new java.awt.geom.Area(new Ellipse2D.Float(cx - 3, cy - 12, 16, 16)));
                g2.draw(moon);
            }
            g2.dispose();
        }
    }

    private void styleField(JTextField f, String placeholder, String name) {
        f.putClientProperty("JTextField.placeholderText", I18n.rtl() && !placeholder.matches("[\\x00-\\x7F]*") ? "\u200F" + placeholder : placeholder);
        f.getAccessibleContext().setAccessibleName(name);
        f.setFont(Theme.font(Font.PLAIN, 15));
        f.setBackground(Theme.SURFACE);                      // white fields on the grey half, as in USTO-Pay
        f.putClientProperty("FlatLaf.style", "arc: 14; margin: 0,14,0,14");
        f.setAlignmentX(Component.LEFT_ALIGNMENT);
        f.setPreferredSize(new Dimension(FORM_WIDTH, 50));
        f.setMaximumSize(new Dimension(FORM_WIDTH, 50));
    }

    /** "Plateforme en maintenance" box: hidden, shown once the settings say maintenance is on. */
    private JComponent maintenanceBanner() {
        maintenanceBanner.setLayout(new BorderLayout());
        maintenanceBanner.setBorder(BorderFactory.createEmptyBorder(10, 14, 10, 14));
        maintenanceBanner.setAlignmentX(Component.LEFT_ALIGNMENT);
        maintenanceText.setFont(Theme.font(Font.PLAIN, 13));
        maintenanceText.setForeground(Theme.WARNING);
        maintenanceBanner.add(maintenanceText, BorderLayout.CENTER);
        maintenanceBanner.setVisible(false);
        new SwingWorker<model.PlatformSettings, Void>() {
            @Override protected model.PlatformSettings doInBackground() { return platformDao.settingsOrDefaults(); }
            @Override protected void done() {
                try {
                    model.PlatformSettings ps = get();
                    if (!ps.maintenance()) return;
                    String msg = ps.maintenanceMessage() == null || ps.maintenanceMessage().isBlank()
                            ? I18n.t("La plateforme est en maintenance. Merci de revenir un peu plus tard.") : ps.maintenanceMessage();
                    maintenanceText.setText("<html><div" + I18n.htmlAlign() + " style='width:300px'><b>"
                            + I18n.t("Plateforme en maintenance") + "</b><br>" + escape(msg) + "</div></html>");
                    maintenanceBanner.setMaximumSize(new Dimension(Integer.MAX_VALUE, maintenanceBanner.getPreferredSize().height));
                    maintenanceBanner.setVisible(true);
                    maintenanceBanner.revalidate();
                } catch (Exception ignored) {
                    // no banner: the login still works
                }
            }
        }.execute();
        return maintenanceBanner;
    }

    private static String escape(String s) { return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;"); }

    // ---------- Login logic ----------
    /**
     * Signs in, following the administrator's settings: a locked account waits; after too many wrong
     * passwords the account is locked; during maintenance only administrators get in.
     */
    private void attemptLogin() {
        if (busy) return;
        String email = emailField.getText().trim();
        String pass = new String(passField.getPassword());
        if (email.isEmpty() || pass.isEmpty()) {
            showError(I18n.t("Veuillez remplir tous les champs."));
            LoginMotion.shake(loginForm);
            (email.isEmpty() ? emailField : passField).requestFocusInWindow();
            return;
        }
        setBusy(true);
        new SwingWorker<Object, Void>() { // DB call off the UI thread; result: the User, or the error to show
            @Override protected Object doInBackground() throws Exception {
                model.PlatformSettings ps = platformDao.settingsOrDefaults();
                String account = userDao.loginEmail(email);          // a student's matricule -> their e-mail
                int locked = userDao.lockedMinutes(account);
                dao.AccountEventDao events = new dao.AccountEventDao();      // for the support team's activity timeline
                if (locked > 0) {
                    events.recordByEmail(account, dao.AccountEventDao.LOGIN_BLOCKED);
                    return I18n.f("Trop de mots de passe erronés : ce compte est bloqué pendant encore {0} min.", locked);
                }
                Optional<User> user = userDao.authenticate(email, pass);
                if (user.isEmpty()) {
                    events.recordByEmail(account, dao.AccountEventDao.LOGIN_FAILED);
                    if (userDao.recordFailedLogin(account, ps.maxFailedLogins(), ps.lockoutMinutes())) {
                        events.recordByEmail(account, dao.AccountEventDao.LOCKED);
                        return I18n.f("Trop de mots de passe erronés : ce compte est bloqué pendant {0} min.", ps.lockoutMinutes());
                    }
                    return I18n.t("Identifiant ou mot de passe incorrect.");
                }
                userDao.clearFailedLogins(user.get().id());
                events.record(user.get().id(), dao.AccountEventDao.LOGIN, null, null);
                if (ps.maintenance() && user.get().role() != model.Role.ADMIN) {
                    return I18n.t("La plateforme est en maintenance : seuls les administrateurs peuvent se connecter pour le moment.");
                }
                return user.get();
            }
            @Override protected void done() {
                try {
                    Object result = get();
                    if (result instanceof User user) {
                        openAfterPasswordCheck(user);
                    } else {
                        showError((String) result);
                        setBusy(false);
                        LoginMotion.shake(loginForm);              // "no", like a Mac login window
                        passField.requestFocusInWindow();
                        passField.selectAll();                     // typing again replaces the wrong password
                    }
                } catch (Exception ex) {
                    ex.printStackTrace();
                    // no settings file at all: say exactly where it goes (the installed app reads ~/.rdv-usto/)
                    showError(dao.Db.configured() ? I18n.t("Connexion à la base de données impossible.")
                            : I18n.t("Réglages de la base introuvables : copiez db.properties dans le dossier .rdv-usto de votre dossier personnel."));
                    setBusy(false);
                }
            }
        }.execute();
    }

    // ---------- Touch ID ----------
    private void showTouchId(boolean show) {
        touchBtn.setVisible(show);
        if (touchHolder != null) touchHolder.setVisible(show);
        touchGap.setVisible(show);
        touchBtn.revalidate();
    }

    /** Shows the button when this Mac has Touch ID and an account turned it on (checked off the EDT). */
    private void checkTouchId() {
        if (TouchId.email() == null) return;
        new SwingWorker<Boolean, Void>() {
            @Override protected Boolean doInBackground() { return TouchId.available(); }
            @Override protected void done() {
                try {
                    if (!get()) return;
                } catch (Exception ex) {
                    return;
                }
                String name = TouchId.firstName();
                touchBtn.setText(name.isEmpty() ? I18n.t("Se connecter avec Touch ID")
                                                : I18n.f("Continuer en tant que {0} avec Touch ID", name));
                showTouchId(true);
            }
        }.execute();
    }

    /**
     * Signs in with the finger: macOS's prompt, then this Mac's token, checked by the server. The same
     * rules as with the password: a locked account waits; during maintenance only administrators get in.
     */
    private void attemptTouchId() {
        if (busy) return;
        setBusy(true);
        new SwingWorker<Object, Void>() {
            @Override protected Object doInBackground() throws Exception {
                TouchId.Read read = TouchId.signIn(I18n.t("vous connecter à RDV USTO"));
                if (read.outcome() == TouchId.Outcome.NOT_ENROLLED) TouchId.forget();
                if (read.outcome() != TouchId.Outcome.OK) {
                    String why = TouchId.message(read.outcome());
                    return why == null ? "" : why;                     // cancelled: nothing to say
                }
                Optional<User> user = new dao.TrustedDeviceDao().userForToken(read.token());
                if (user.isEmpty()) {                                  // password changed or reset, account closed
                    TouchId.forget();
                    return I18n.t("Touch ID a été désactivé pour ce compte (mot de passe changé ou réinitialisé). Connectez-vous avec votre mot de passe, puis réactivez-le dans Mon compte › Sécurité.");
                }
                dao.AccountEventDao events = new dao.AccountEventDao();
                int locked = userDao.lockedMinutes(user.get().email());
                if (locked > 0) {
                    events.recordByEmail(user.get().email(), dao.AccountEventDao.LOGIN_BLOCKED);
                    return I18n.f("Trop de mots de passe erronés : ce compte est bloqué pendant encore {0} min.", locked);
                }
                events.record(user.get().id(), dao.AccountEventDao.LOGIN_TOUCH_ID, null, TouchId.deviceName());
                if (platformDao.settingsOrDefaults().maintenance() && user.get().role() != model.Role.ADMIN) {
                    return I18n.t("La plateforme est en maintenance : seuls les administrateurs peuvent se connecter pour le moment.");
                }
                return user.get();
            }
            @Override protected void done() {
                try {
                    Object result = get();
                    if (result instanceof User user) {
                        openAfterPasswordCheck(user);
                        return;
                    }
                    String msg = (String) result;
                    if (!msg.isEmpty()) showError(msg);
                } catch (Exception ex) {
                    ex.printStackTrace();
                    showError(I18n.t("Connexion à la base de données impossible."));
                }
                setBusy(false);
                if (TouchId.email() == null) showTouchId(false);
            }
        }.execute();
    }

    /**
     * After a password sign-in on a Mac with Touch ID: offers it once ("Plus tard" is remembered for this
     * account on this Mac; it can still be turned on in Mon compte › Sécurité). Then {@code then} runs.
     */
    private void offerTouchId(User user, Runnable then) {
        if (!TouchId.available() || TouchId.onFor(user.email()) || TouchId.declined(user.email())) {
            then.run();
            return;
        }
        NavIcon icon = new NavIcon("fingerprint", 44);
        icon.setColor(Theme.PRIMARY);
        String[] options = {I18n.t("Activer Touch ID"), I18n.t("Plus tard")};
        int choice = JOptionPane.showOptionDialog(this,
                "<html><div" + I18n.htmlAlign() + " style='width:300px'><b>" + escape(I18n.t("Se connecter avec votre empreinte ?"))
                + "</b><br><br>" + escape(I18n.t("La prochaine fois, posez simplement votre doigt sur Touch ID au lieu de taper votre mot de passe. Votre empreinte reste dans le Mac : RDV USTO ne la voit jamais."))
                + "</div></html>",
                I18n.t("Touch ID"), JOptionPane.DEFAULT_OPTION, JOptionPane.PLAIN_MESSAGE, icon, options, options[0]);
        if (choice != 0) {
            if (choice == 1) TouchId.setDeclined(user.email());
            then.run();
            return;
        }
        new SwingWorker<TouchId.Outcome, Void>() {
            @Override protected TouchId.Outcome doInBackground() throws Exception { return TouchId.enable(user); }
            @Override protected void done() {
                try {
                    String why = TouchId.message(get());
                    if (why != null) JOptionPane.showMessageDialog(LoginFrame.this, why, I18n.t("Touch ID"), JOptionPane.WARNING_MESSAGE);
                } catch (Exception ex) {
                    ex.printStackTrace();
                }
                then.run();
            }
        }.execute();
    }

    /**
     * After a reset by the administrator, the person first chooses their own password (the one they
     * received is temporary); then their space opens.
     */
    private void openAfterPasswordCheck(User user) {
        new SwingWorker<Boolean, Void>() {
            @Override protected Boolean doInBackground() throws Exception { return userDao.mustChangePassword(user.id()); }
            @Override protected void done() {
                boolean must;
                try {
                    must = get();
                } catch (Exception ex) {
                    must = false;
                }
                if (must && !NewPasswordDialog.ask(LoginFrame.this, user, userDao)) {
                    showError(I18n.t("Choisissez votre nouveau mot de passe pour accéder à votre espace."));
                    setBusy(false);
                    return;
                }
                offerTouchId(user, () -> {
                    dispose();
                    RoleRouter.open(user);
                });
            }
        }.execute();
    }

    private void showError(String msg) {
        errorLabel.setText("<html><div" + I18n.htmlAlign() + " style='width:300px'>" + escape(msg) + "</div></html>");
        LoginMotion.fadeIn(errorLabel, Theme.ERROR);
    }

    private static Color mix(Color a, Color b, double t) {
        t = Math.max(0, Math.min(1, t));
        return new Color((int) Math.round(a.getRed() + (b.getRed() - a.getRed()) * t),
                (int) Math.round(a.getGreen() + (b.getGreen() - a.getGreen()) * t),
                (int) Math.round(a.getBlue() + (b.getBlue() - a.getBlue()) * t));
    }

    private static void underline(JLabel l, boolean on) {
        java.util.Map<java.awt.font.TextAttribute, Object> attrs = new java.util.HashMap<>(l.getFont().getAttributes());
        if (on) attrs.put(java.awt.font.TextAttribute.UNDERLINE, java.awt.font.TextAttribute.UNDERLINE_ON);
        else attrs.remove(java.awt.font.TextAttribute.UNDERLINE);
        l.setFont(new Font(attrs));
    }

    private void setBusy(boolean busy) {
        this.busy = busy;                                  // stays blue: the spinner shows the work going on
        touchBtn.setEnabled(!busy);
        loginBtn.setText(busy ? I18n.t("Connexion…") : I18n.t("Se connecter"));
        loginBtn.setIcon(busy ? spinner : null);
        loginBtn.setDisabledIcon(busy ? spinner : null);
        loginBtn.setIconTextGap(10);
        if (busy) spinner.start(); else spinner.stop();
        if (busy) errorLabel.setText(" ");
    }

    /**
     * A text of several lines ("…<br>…"), one plain label per line. One HTML label would do in French,
     * but Swing's HTML breaks Arabic badly (the "،" alone on a line, the "." at the wrong end).
     */
    private static JPanel lines(String html, Font f, Color c) {
        JPanel box = new JPanel();
        box.setOpaque(false);
        box.setLayout(new RtlBoxLayout(box, BoxLayout.Y_AXIS));
        box.setAlignmentX(Component.LEFT_ALIGNMENT);
        for (String line : html.replaceAll("(?i)</?html>", "").split("(?i)<br\\s*/?>")) {
            if (line.isBlank()) continue;
            box.add(label(line.strip(), f, c));
        }
        box.setMaximumSize(new Dimension(Integer.MAX_VALUE, box.getPreferredSize().height));
        return box;
    }

    private static JLabel label(String text, Font f, Color c) {
        JLabel l = new JLabel(text);
        l.setFont(f);
        l.setForeground(c);
        l.setAlignmentX(Component.LEFT_ALIGNMENT);
        return l;
    }

    /** When the window opens: spoken names for the fields, links usable with the keyboard. */
    @Override public void addNotify() {
        super.addNotify();
        A11y.retrofit(getContentPane());
    }
}
