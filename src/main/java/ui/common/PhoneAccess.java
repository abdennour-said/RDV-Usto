package ui.common;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.event.KeyEvent;
import java.io.BufferedReader;
import java.io.File;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * "Sur mon téléphone": starts the phone version (the small web server of the package {@code web}) in a
 * separate process, then shows its address and a QR code to scan with the phone's camera.
 *
 * <p>A separate process because the web pages are translated per request, while the desktop window
 * keeps its own language. The server stops with the app (or with the "Arrêter" button).
 */
public final class PhoneAccess {
    private PhoneAccess() {}

    private static Process server;                           // null: not started by this app

    private static synchronized boolean running() { return server != null && server.isAlive(); }

    /** Starts the server if needed; returns null when it runs, else the reason it could not start. */
    private static synchronized String start() {
        if (running()) return null;
        try {
            List<String> cmd = new ArrayList<>();
            String self = ProcessHandle.current().info().command().orElse("java");
            if (new File(self).getName().startsWith("java")) {   // from NetBeans or "java -jar"
                cmd.add(self);
                cmd.add("-cp");
                cmd.add(System.getProperty("java.class.path"));
                cmd.add("com.mycompany.rdv.usto.RdvUsto");
            } else {                                         // the installed app: its own launcher
                cmd.add(self);
            }
            cmd.add("--web");
            cmd.add("--child");
            Process p = new ProcessBuilder(cmd).redirectErrorStream(true).start();
            BufferedReader out = new BufferedReader(new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8));
            String line;
            while ((line = out.readLine()) != null) {
                if (line.contains("READY")) break;
                if (line.contains("PORT-BUSY")) return "busy";       // another window already serves it: fine
            }
            if (line == null) return I18n.t("La version téléphone n'a pas pu démarrer.");
            server = p;
            Thread drain = new Thread(() -> { try { while (out.readLine() != null) { } } catch (Exception ignored) { } }, "web-out");
            drain.setDaemon(true);
            drain.start();
            Runtime.getRuntime().addShutdownHook(new Thread(p::destroy));
            return null;
        } catch (Exception e) {
            return I18n.t("La version téléphone n'a pas pu démarrer.");
        }
    }

    private static synchronized void stop() {
        if (server != null) server.destroy();
        server = null;
    }

    /** Opens the window (and starts the server in the background). */
    public static void show(Component parent) {
        JDialog d = new JDialog(SwingUtilities.getWindowAncestor(parent), I18n.t("Utiliser sur mon téléphone"),
                JDialog.ModalityType.APPLICATION_MODAL);
        JPanel root = new JPanel(new BorderLayout());
        root.setBackground(Theme.SURFACE);
        root.setBorder(BorderFactory.createEmptyBorder(24, 28, 20, 28));

        JPanel body = new JPanel();
        body.setOpaque(false);
        body.setLayout(new BoxLayout(body, BoxLayout.Y_AXIS));
        JLabel title = new JLabel(I18n.t("Utiliser sur mon téléphone"));
        title.setFont(Theme.font(Font.BOLD, 22));
        title.setForeground(Theme.DARK);
        body.add(left(title));
        body.add(Box.createVerticalStrut(6));
        body.add(left(new WrapText(I18n.t("Scannez ce code avec l'appareil photo du téléphone, puis connectez-vous avec votre compte habituel."), Theme.font(Font.PLAIN, 14), Theme.MUTED, 420)));
        body.add(Box.createVerticalStrut(18));

        QrView qr = new QrView();
        JPanel qrRow = new JPanel(new FlowLayout(FlowLayout.CENTER, 0, 0));
        qrRow.setOpaque(false);
        qrRow.add(qr);
        body.add(left(qrRow));
        body.add(Box.createVerticalStrut(12));

        JLabel address = new JLabel(I18n.t("Démarrage…"), JLabel.CENTER);
        address.setFont(Theme.font(Font.BOLD, 17));
        address.setForeground(Theme.DARK);
        JPanel addrRow = new JPanel(new FlowLayout(FlowLayout.CENTER, 0, 0));
        addrRow.setOpaque(false);
        addrRow.add(address);
        body.add(left(addrRow));
        body.add(Box.createVerticalStrut(16));

        WrapText notes = new WrapText("• " + I18n.t("Le téléphone et cet ordinateur doivent être sur le même Wi-Fi.") + "\n• "
                + I18n.t("Laissez l'application ouverte : la version téléphone s'arrête avec elle.") + "\n• "
                + I18n.t("La connexion n'est pas chiffrée : utilisez-la seulement sur un Wi-Fi de confiance."), Theme.font(Font.PLAIN, 13), Theme.MUTED, 420);
        body.add(left(notes));
        root.add(body, BorderLayout.CENTER);

        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.TRAILING, 8, 0));
        buttons.setOpaque(false);
        buttons.setBorder(BorderFactory.createEmptyBorder(18, 0, 0, 0));
        JButton stopButton = new JButton(I18n.t("Arrêter"));
        JButton close = new JButton(I18n.t("Fermer"));
        stopButton.setEnabled(false);
        stopButton.addActionListener(e -> { stop(); d.dispose(); });
        close.addActionListener(e -> d.dispose());
        buttons.add(stopButton);
        buttons.add(close);
        root.add(buttons, BorderLayout.SOUTH);

        d.setContentPane(root);
        d.getRootPane().setDefaultButton(close);
        d.getRootPane().registerKeyboardAction(e -> d.dispose(), KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), JComponent.WHEN_IN_FOCUSED_WINDOW);
        d.applyComponentOrientation(I18n.rtl() ? java.awt.ComponentOrientation.RIGHT_TO_LEFT : java.awt.ComponentOrientation.LEFT_TO_RIGHT);

        String online = dao.Db.setting("phone.url");        // the fixed https address (Tailscale tunnel), when there is one
        if (online != null) {
            address.setText(online.replaceFirst("^https?://", ""));
            qr.setText(online);
            notes.setText("• " + I18n.t("Cette adresse ne change pas et marche partout (Wi-Fi ou données mobiles).") + "\n• "
                    + I18n.t("Ce Mac doit rester allumé et éveillé : c'est lui le serveur.") + "\n• "
                    + I18n.t("Pour l'installer : ouvrez-la dans Safari, touchez Partager, puis « Sur l'écran d'accueil »."));
            stopButton.setVisible(false);
            new Thread(PhoneAccess::start, "phone-start").start();   // nothing to do when the background server runs
        } else new Thread(() -> {                            // starting takes about a second: not on the UI thread
            String problem = start();
            List<String> urls = web.WebServer.addresses();
            SwingUtilities.invokeLater(() -> {
                if (problem != null && !problem.equals("busy")) {
                    address.setText(problem);
                    address.setForeground(Theme.ERROR);
                } else if (urls.isEmpty()) {
                    address.setText(I18n.t("Aucun réseau Wi-Fi trouvé."));
                    address.setForeground(Theme.ERROR);
                } else {
                    address.setText(urls.get(0));
                    qr.setText(urls.get(0));
                    if (urls.size() > 1) address.setToolTipText(String.join("  ·  ", urls));
                    stopButton.setEnabled(running());
                }
                d.pack();
            });
        }, "phone-start").start();

        d.pack();
        d.setMinimumSize(new Dimension(480, d.getHeight()));
        d.setLocationRelativeTo(parent);
        d.setVisible(true);
    }

    private static JComponent left(JComponent c) {
        c.setAlignmentX(Component.LEFT_ALIGNMENT);
        return c;
    }

    /** The QR code of the address (empty square while the server starts). */
    private static final class QrView extends JComponent {
        private boolean[][] modules;

        QrView() { setPreferredSize(new Dimension(200, 200)); }

        void setText(String text) {
            modules = QrCode.encode(text);
            repaint();
        }

        @Override protected void paintComponent(Graphics g0) {
            Graphics2D g = (Graphics2D) g0.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_OFF);
            if (modules == null) {
                g.setColor(Theme.CREAM);
                g.fillRoundRect(0, 0, getWidth(), getHeight(), 16, 16);
            } else {
                QrCode.draw(g, modules, 0, 0, Math.min(getWidth(), getHeight()));
            }
            g.dispose();
        }
    }
}
