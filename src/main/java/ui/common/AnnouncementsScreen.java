package ui.common;

import dao.AnnouncementDao;
import dao.DepartmentDao;
import model.Department;
import dao.ServiceDao;
import model.Announcement;
import model.Notification;
import model.Role;
import model.Service;
import model.User;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.ButtonGroup;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.JToggleButton;
import javax.swing.SwingUtilities;
import javax.swing.SwingWorker;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Insets;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

/**
 * "Annonces" page, for administrators and service managers: write an announcement, choose which students
 * receive it, see how it will look in their notifications, send it, then follow how many have read it.
 *
 * A manager writes in the name of their service, to the students of that service or to every student,
 * and sees only their service's announcements. An administrator writes as "Administration", to every
 * student or to one service's students, and sees every announcement.
 */
public class AnnouncementsScreen extends JPanel {
    private static final int MAX_TITLE = 120;
    private static final int MAX_BODY = 1000;
    private static DateTimeFormatter WHEN() { return I18n.date("dd/MM/yyyy 'à' HH:mm"); }

    private final User user;
    private final boolean admin;
    private final Integer ownService;                  // the manager's service; null for an administrator
    private final AnnouncementDao dao = new AnnouncementDao();

    private final JLabel countLabel = new JLabel(" ");
    private final JLabel message = new JLabel(" ");
    private final JPanel list = new FitPanel(null);

    // composer
    private final RoundedPanel composer = new RoundedPanel(16, Theme.SURFACE, Theme.BORDER);
    private final JTextField titleField = new JTextField();
    private final JTextArea bodyArea = new JTextArea(5, 20);
    private final JLabel titleCount = new JLabel(" ");
    private final JLabel bodyCount = new JLabel(" ");
    private final Pill toService;                      // manager: "Étudiants de mon service"; admin: "Étudiants d'un service"
    private final Pill toAll = new Pill(I18n.t("Tous les étudiants"), null);
    private final JPanel servicePills = new FitPanel(new FlowLayout(FlowLayout.LEADING, 0, 0));
    private final List<Pill> serviceChoices = new ArrayList<>();
    private Service chosenService;
    private final JLabel audienceHint = new JLabel(" ");
    private final JCheckBox importantBox = new JCheckBox(I18n.t("Importante : mise en évidence en rouge chez les étudiants"));
    private final JPanel preview = new FitPanel(new BorderLayout());
    private final JLabel recipientsLabel = new JLabel(" ");
    private final JLabel composerError = new JLabel(" ");
    private final JButton sendButton = Buttons.primary(I18n.t("Envoyer l'annonce"));
    private int recipients = -1;                       // -1 while counting
    private int countRequest;                          // ignores the answer of an older count

    /** Department manager: the department whose students receive the announcements (null otherwise). */
    private final Integer department;

    public AnnouncementsScreen(User user, String breadcrumbRoot) { this(user, breadcrumbRoot, null); }

    /** @param department for a department manager: their department (its students are the audience) */
    public AnnouncementsScreen(User user, String breadcrumbRoot, Integer department) {
        this.user = user;
        this.department = department;
        this.admin = user.role() == Role.ADMIN;
        this.ownService = admin || department != null ? null : user.serviceId();
        this.toService = new Pill(department != null ? I18n.t("Étudiants des services du département")
                : admin ? I18n.t("Étudiants d'un service") : I18n.t("Étudiants de mon service"), null);
        if (department != null) toAll.setText(I18n.t("Tous les étudiants du département"));
        setOpaque(false);
        setLayout(new RtlBoxLayout(this, BoxLayout.Y_AXIS));
        setBorder(BorderFactory.createEmptyBorder(32, 40, 24, 40));

        add(new PageHeader(breadcrumbRoot + I18n.t(" / Annonces"), I18n.t("Annonces"),
                I18n.t("Informez les étudiants : chaque annonce arrive dans leurs notifications.")));
        add(Box.createVerticalStrut(20));

        if (!admin && department == null && ownService == null) {
            add(label(I18n.t("Aucun service n'est associé à ce compte."), Theme.BODY, Theme.MUTED));
            return;
        }

        JPanel bar = new FitPanel(new BorderLayout());
        bar.setAlignmentX(Component.LEFT_ALIGNMENT);
        countLabel.setFont(Theme.font(Font.PLAIN, 14));
        countLabel.setForeground(Theme.MUTED);
        bar.add(countLabel, BorderLayout.LINE_START);
        JButton write = Buttons.primary(I18n.t("+ Nouvelle annonce"));
        write.setPreferredSize(new Dimension(write.getPreferredSize().width, 42));
        write.addActionListener(e -> openComposer());
        JPanel right = new JPanel(new FlowLayout(FlowLayout.TRAILING, 0, 0));
        right.setOpaque(false);
        right.add(write);
        bar.add(right, BorderLayout.LINE_END);
        add(bar);
        add(Box.createVerticalStrut(10));
        message.setFont(Theme.font(Font.PLAIN, 13));
        message.setAlignmentX(Component.LEFT_ALIGNMENT);
        add(message);
        add(Box.createVerticalStrut(10));

        add(buildComposer());
        add(Box.createVerticalStrut(16));
        list.setLayout(new RtlBoxLayout(list, BoxLayout.Y_AXIS));
        list.setAlignmentX(Component.LEFT_ALIGNMENT);
        add(list);
        add(Box.createVerticalGlue());
        reload();
    }

    // =====================================================================
    // Composer (inline card)
    // =====================================================================
    private JComponent buildComposer() {
        composer.setLayout(new RtlBoxLayout(composer, BoxLayout.Y_AXIS));
        composer.setBorder(BorderFactory.createEmptyBorder(20, 24, 20, 24));
        composer.setAlignmentX(Component.LEFT_ALIGNMENT);
        JLabel heading = label(I18n.t("Nouvelle annonce"), Theme.font(Font.BOLD, 18), Theme.DARK);
        composer.add(heading);
        composer.add(Box.createVerticalStrut(2));
        composer.add(label(admin ? I18n.t("Envoyée au nom de l'administration.") : I18n.t("Envoyée au nom de votre service."),
                Theme.font(Font.PLAIN, 13), Theme.MUTED));
        composer.add(Box.createVerticalStrut(14));

        // title
        composer.add(label(I18n.t("Titre *"), Theme.font(Font.BOLD, 13), Theme.DARK));
        composer.add(Box.createVerticalStrut(6));
        titleField.putClientProperty("JTextField.placeholderText", I18n.t("Ex. Fermeture exceptionnelle du guichet jeudi"));
        titleField.putClientProperty("JTextField.padding", new Insets(0, 14, 0, 14));
        titleField.setFont(Theme.BODY);
        titleField.setBackground(Theme.CREAM);
        titleField.setAlignmentX(Component.LEFT_ALIGNMENT);
        titleField.setPreferredSize(new Dimension(100, 42));
        titleField.setMaximumSize(new Dimension(Integer.MAX_VALUE, 42));
        titleField.getAccessibleContext().setAccessibleName(I18n.t("Titre de l'annonce"));
        composer.add(titleField);
        composer.add(Box.createVerticalStrut(4));
        composer.add(counterRow(titleCount));
        composer.add(Box.createVerticalStrut(8));

        // message
        composer.add(label(I18n.t("Message *"), Theme.font(Font.BOLD, 13), Theme.DARK));
        composer.add(Box.createVerticalStrut(6));
        bodyArea.setLineWrap(true);
        bodyArea.setWrapStyleWord(true);
        bodyArea.setFont(Theme.BODY);
        bodyArea.setForeground(Theme.DARK);
        bodyArea.setBackground(Theme.CREAM);
        bodyArea.setBorder(BorderFactory.createEmptyBorder(10, 14, 10, 14));
        bodyArea.getAccessibleContext().setAccessibleName(I18n.t("Message de l'annonce"));
        RoundedPanel area = new RoundedPanel(12, Theme.CREAM, Theme.BORDER);
        area.setLayout(new BorderLayout());
        area.setBorder(BorderFactory.createEmptyBorder(2, 2, 2, 2));
        area.add(bodyArea, BorderLayout.CENTER);
        area.setAlignmentX(Component.LEFT_ALIGNMENT);
        composer.add(area);
        composer.add(Box.createVerticalStrut(4));
        composer.add(counterRow(bodyCount));
        composer.add(Box.createVerticalStrut(8));

        // audience
        composer.add(label(I18n.t("Destinataires *"), Theme.font(Font.BOLD, 13), Theme.DARK));
        composer.add(Box.createVerticalStrut(8));
        ButtonGroup audience = new ButtonGroup();
        JPanel audienceRow = new FitPanel(new FlowLayout(FlowLayout.LEADING, 0, 0));
        audienceRow.setAlignmentX(Component.LEFT_ALIGNMENT);
        // the narrow choice first for a manager, the wide one first for an administrator
        Pill first = admin ? toAll : toService, second = admin ? toService : toAll;
        audience.add(first);
        audience.add(second);
        audienceRow.add(first);
        audienceRow.add(Box.createHorizontalStrut(8));
        audienceRow.add(second);
        toAll.addActionListener(e -> audienceChanged());
        toService.addActionListener(e -> audienceChanged());
        composer.add(audienceRow);
        if (admin) {
            servicePills.setAlignmentX(Component.LEFT_ALIGNMENT);
            servicePills.setBorder(BorderFactory.createEmptyBorder(10, 0, 0, 0));
            servicePills.setVisible(false);
            composer.add(servicePills);
            loadServices();
        }
        composer.add(Box.createVerticalStrut(6));
        audienceHint.setFont(Theme.font(Font.PLAIN, 12));
        audienceHint.setForeground(Theme.MUTED);
        audienceHint.setAlignmentX(Component.LEFT_ALIGNMENT);
        composer.add(audienceHint);
        composer.add(Box.createVerticalStrut(12));

        importantBox.setOpaque(false);
        importantBox.setFont(Theme.font(Font.PLAIN, 13));
        importantBox.setForeground(Theme.DARK);
        importantBox.setAlignmentX(Component.LEFT_ALIGNMENT);
        importantBox.addActionListener(e -> updatePreview());
        composer.add(importantBox);
        composer.add(Box.createVerticalStrut(14));

        // live preview: the very row students will see
        composer.add(label(I18n.t("Aperçu chez l'étudiant"), Theme.font(Font.BOLD, 13), Theme.DARK));
        composer.add(Box.createVerticalStrut(6));
        RoundedPanel previewCard = new RoundedPanel(12, Theme.CREAM, Theme.BORDER);
        previewCard.setLayout(new BorderLayout());
        previewCard.setBorder(BorderFactory.createEmptyBorder(6, 6, 6, 6));
        previewCard.setAlignmentX(Component.LEFT_ALIGNMENT);
        preview.setOpaque(false);
        previewCard.add(preview, BorderLayout.CENTER);
        composer.add(previewCard);
        composer.add(Box.createVerticalStrut(14));

        recipientsLabel.setFont(Theme.font(Font.BOLD, 13));
        recipientsLabel.setAlignmentX(Component.LEFT_ALIGNMENT);
        composer.add(recipientsLabel);
        composer.add(Box.createVerticalStrut(6));
        composerError.setFont(Theme.font(Font.PLAIN, 13));
        composerError.setForeground(Theme.ERROR);
        composerError.setAlignmentX(Component.LEFT_ALIGNMENT);
        composer.add(composerError);
        composer.add(Box.createVerticalStrut(8));

        JButton cancel = Buttons.secondary(I18n.t("Annuler"));
        for (JButton b : new JButton[]{cancel, sendButton}) b.setPreferredSize(new Dimension(b.getPreferredSize().width + 8, 42));
        cancel.addActionListener(e -> closeComposer());
        sendButton.addActionListener(e -> send());
        JPanel buttons = new FitPanel(new FlowLayout(FlowLayout.LEADING, 0, 0));
        buttons.setAlignmentX(Component.LEFT_ALIGNMENT);
        buttons.add(sendButton);
        buttons.add(Box.createHorizontalStrut(10));
        buttons.add(cancel);
        composer.add(buttons);

        DocumentListener changes = new DocumentListener() {
            @Override public void insertUpdate(DocumentEvent e) { textChanged(); }
            @Override public void removeUpdate(DocumentEvent e) { textChanged(); }
            @Override public void changedUpdate(DocumentEvent e) { textChanged(); }
        };
        titleField.getDocument().addDocumentListener(changes);
        bodyArea.getDocument().addDocumentListener(changes);
        composer.setVisible(false);
        return composer;
    }

    private void loadServices() {
        new SwingWorker<List<Service>, Void>() {
            @Override protected List<Service> doInBackground() throws Exception { return new ServiceDao().findAll(); }
            @Override protected void done() {
                try {
                    ButtonGroup group = new ButtonGroup();
                    for (Service s : get()) {
                        if (!s.active()) continue;
                        Pill p = new Pill(I18n.data(s.name()), ServiceIcon.of(s, 16, null));
                        p.getAccessibleContext().setAccessibleName(I18n.t("Service ") + s.name());
                        p.addActionListener(e -> {
                            chosenService = s;
                            audienceChanged();
                        });
                        group.add(p);
                        serviceChoices.add(p);
                        if (servicePills.getComponentCount() > 0) servicePills.add(Box.createHorizontalStrut(8));
                        servicePills.add(p);
                    }
                    servicePills.revalidate();
                } catch (Exception ex) {
                    ex.printStackTrace();
                    audienceHint.setText(I18n.t("Impossible de charger les services."));
                }
            }
        }.execute();
    }

    private static JPanel counterRow(JLabel counter) {
        JPanel row = new FitPanel(new BorderLayout());
        row.setAlignmentX(Component.LEFT_ALIGNMENT);
        counter.setFont(Theme.font(Font.PLAIN, 12));
        row.add(counter, BorderLayout.LINE_END);
        return row;
    }

    private void openComposer() {
        titleField.setText("");
        bodyArea.setText("");
        importantBox.setSelected(false);
        composerError.setText(" ");
        chosenService = null;
        for (Pill p : serviceChoices) p.setSelected(false);
        (admin ? toAll : toService).setSelected(true);
        audienceChanged();
        textChanged();
        resizeComposer();
        composer.setVisible(true);
        revalidate();
        repaint();
        SwingUtilities.invokeLater(() -> {
            composer.scrollRectToVisible(new Rectangle(0, 0, composer.getWidth(), composer.getHeight()));
            titleField.requestFocusInWindow();
        });
    }

    private void closeComposer() {
        composer.setVisible(false);
        revalidate();
        repaint();
    }

    /** The composer's height changes (service row, preview): keep its maximum equal to what it needs. */
    private void resizeComposer() {
        composer.setMaximumSize(null);
        composer.setMaximumSize(new Dimension(Integer.MAX_VALUE, composer.getPreferredSize().height));
        composer.revalidate();
        revalidate();
        repaint();
    }

    private void textChanged() {
        int t = titleField.getText().length(), b = bodyArea.getText().length();
        titleCount.setText(t + " / " + MAX_TITLE);
        titleCount.setForeground(t > MAX_TITLE ? Theme.ERROR : Theme.MUTED);
        bodyCount.setText(b + " / " + MAX_BODY);
        bodyCount.setForeground(b > MAX_BODY ? Theme.ERROR : Theme.MUTED);
        updatePreview();
    }

    private void updatePreview() {
        String title = titleField.getText().strip();
        String body = bodyArea.getText().strip();
        String sender = admin ? I18n.t("l'administration") : I18n.t("votre service");
        Notification fake = new Notification(0, 0, Notification.ANNOUNCEMENT,
                I18n.t("Annonce · ") + (admin ? I18n.t("Administration") : serviceNameOrDefault()) + " : "
                        + (title.isEmpty() ? I18n.t("Titre de l'annonce") : title),
                null, LocalDateTime.now(), false,
                body.isEmpty() ? I18n.t("Le message de ") + sender + I18n.t(" s'affichera ici.") : body,
                importantBox.isSelected());
        NotificationRow row = new NotificationRow(fake, 560, true, () -> {});
        row.setFocusable(false);
        row.getAccessibleContext().setAccessibleName(I18n.t("Aperçu : ") + row.getAccessibleContext().getAccessibleName());
        preview.removeAll();
        preview.add(row, BorderLayout.CENTER);
        resizeComposer();
    }

    private String serviceName;                         // the manager's service, read from the first history load

    private String serviceNameOrDefault() { return serviceName != null ? serviceName : I18n.t("Mon service"); }

    private void audienceChanged() {
        boolean service = toService.isSelected();
        if (admin) {
            servicePills.setVisible(service);
            audienceHint.setText(service
                    ? (chosenService == null ? I18n.t("Choisissez le service : ses étudiants sont ceux qui y ont eu un rendez-vous ou une demande.")
                                             : I18n.t("Les étudiants qui ont eu un rendez-vous ou une demande avec « ") + chosenService.name() + " ».")
                    : I18n.t("Tous les comptes étudiants actifs."));
        } else if (department != null) {
            audienceHint.setText(service
                    ? I18n.t("Les étudiants qui ont eu un rendez-vous ou une demande avec un service du département.")
                    : I18n.t("Tous les étudiants inscrits dans le département."));
        } else {
            audienceHint.setText(service
                    ? I18n.t("Les étudiants qui ont eu un rendez-vous ou une demande avec votre service.")
                    : I18n.t("Tous les comptes étudiants actifs de l'université."));
        }
        resizeComposer();
        countRecipients();
    }

    private String departmentAudience() {
        return toService.isSelected() ? Announcement.DEPT_SERVICES : Announcement.DEPARTMENT;
    }

    private Integer audienceService() {
        if (!toService.isSelected()) return null;
        if (department != null) return department;               // the department stands for "its services"
        return admin ? (chosenService == null ? null : chosenService.id()) : ownService;
    }

    private void countRecipients() {
        String audience = toService.isSelected() ? Announcement.SERVICE : Announcement.ALL;
        Integer svc = audienceService();
        int request = ++countRequest;
        if (Announcement.SERVICE.equals(audience) && svc == null) {
            recipients = -1;
            showRecipients();
            return;
        }
        recipients = -1;
        recipientsLabel.setText(I18n.t("Calcul des destinataires…"));
        recipientsLabel.setForeground(Theme.MUTED);
        new SwingWorker<Integer, Void>() {
            @Override protected Integer doInBackground() throws Exception {
                if (department != null) return dao.countDepartmentRecipients(departmentAudience(), department);
                return dao.countRecipients(audience, svc);
            }
            @Override protected void done() {
                if (request != countRequest) return;          // the choice changed meanwhile
                try {
                    recipients = get();
                } catch (Exception ex) {
                    ex.printStackTrace();
                    recipients = -1;
                }
                showRecipients();
            }
        }.execute();
    }

    private void showRecipients() {
        if (recipients < 0) {
            recipientsLabel.setText(toService.isSelected() && audienceService() == null
                    ? I18n.t("Choisissez un service pour voir le nombre de destinataires.") : I18n.t("Nombre de destinataires indisponible."));
            recipientsLabel.setForeground(Theme.MUTED);
        } else if (recipients == 0) {
            recipientsLabel.setText(I18n.t("Aucun étudiant ne correspond à ce choix pour le moment."));
            recipientsLabel.setForeground(Theme.ERROR);
        } else {
            recipientsLabel.setText(I18n.t("Sera envoyée à ") + recipients + (recipients > 1 ? I18n.t(" étudiants.") : I18n.t(" étudiant.")));
            recipientsLabel.setForeground(Theme.SUCCESS);
        }
    }

    private void send() {
        String title = titleField.getText().strip();
        String body = bodyArea.getText().strip();
        boolean important = importantBox.isSelected();
        String problem = null;
        if (title.length() < 3) problem = I18n.t("Écrivez le titre (3 caractères minimum).");
        else if (title.length() > MAX_TITLE) problem = I18n.t("Le titre est trop long (") + MAX_TITLE + I18n.t(" caractères maximum).");
        else if (body.length() < 5) problem = I18n.t("Écrivez le message.");
        else if (body.length() > MAX_BODY) problem = I18n.t("Le message est trop long (") + MAX_BODY + I18n.t(" caractères maximum).");
        else if (toService.isSelected() && audienceService() == null) problem = I18n.t("Choisissez le service dont les étudiants recevront l'annonce.");
        else if (recipients == 0) problem = I18n.t("Aucun étudiant ne recevrait cette annonce : choisissez d'autres destinataires.");
        if (problem != null) {
            composerError.setText(problem);
            return;
        }
        composerError.setText(" ");
        String who = recipients > 0 ? recipients + (recipients > 1 ? I18n.t(" étudiants") : I18n.t(" étudiant")) : I18n.t("les étudiants choisis");
        int ok = JOptionPane.showConfirmDialog(this,
                I18n.t("Envoyer « ") + title + I18n.t(" » à ") + who + I18n.t(" ?\nL'annonce ne pourra plus être modifiée, seulement retirée."),
                I18n.t("Confirmation"), JOptionPane.YES_NO_OPTION);
        if (ok != JOptionPane.YES_OPTION) return;

        String audience = toService.isSelected() ? Announcement.SERVICE : Announcement.ALL;
        Integer svc = audienceService();
        sendButton.setEnabled(false);
        new SwingWorker<Integer, Void>() {
            @Override protected Integer doInBackground() throws Exception {
                if (department != null) return dao.sendDepartment(user.id(), department, departmentAudience(), title, body, important);
                return dao.send(user.id(), ownService, audience, svc, title, body, important);
            }
            @Override protected void done() {
                sendButton.setEnabled(true);
                try {
                    int n = get();
                    closeComposer();
                    setMessage(I18n.t("Annonce envoyée à ") + n + (n > 1 ? I18n.t(" étudiants.") : I18n.t(" étudiant.")), false);
                    reload();
                } catch (Exception ex) {
                    ex.printStackTrace();
                    composerError.setText(I18n.t("L'envoi a échoué. Vérifiez la connexion à la base de données."));
                }
            }
        }.execute();
    }

    // =====================================================================
    // History
    // =====================================================================
    private void reload() {
        new SwingWorker<List<Announcement>, Void>() {
            @Override protected List<Announcement> doInBackground() throws Exception {
                return department != null ? dao.historyDepartment(department) : dao.history(ownService);
            }
            @Override protected void done() {
                try {
                    fill(get());
                } catch (Exception ex) {
                    ex.printStackTrace();
                    setMessage(I18n.t("Impossible de charger les annonces."), true);
                }
            }
        }.execute();
        if (!admin && serviceName == null) {
            new SwingWorker<String, Void>() {
                @Override protected String doInBackground() throws Exception {
                    if (department != null) {                    // the sender shown in the preview: the department
                        Department d = new DepartmentDao().find(department);
                        return d == null ? null : I18n.data(d.name());
                    }
                    for (Service s : new ServiceDao().findAll()) if (s.id() == ownService) return I18n.data(s.name());
                    return null;
                }
                @Override protected void done() {
                    try {
                        serviceName = get();
                        if (composer.isVisible()) updatePreview();
                    } catch (Exception ignored) {
                        // the preview keeps "Mon service"
                    }
                }
            }.execute();
        }
    }

    private void fill(List<Announcement> items) {
        list.removeAll();
        countLabel.setText(items.isEmpty() ? I18n.t("Aucune annonce envoyée pour le moment.")
                : items.size() + (items.size() > 1 ? I18n.t(" annonces envoyées") : I18n.t(" annonce envoyée")));
        if (items.isEmpty()) {
            RoundedPanel empty = new RoundedPanel(16, Theme.SURFACE, Theme.BORDER);
            empty.setLayout(new RtlBoxLayout(empty, BoxLayout.Y_AXIS));
            empty.setBorder(BorderFactory.createEmptyBorder(24, 24, 24, 24));
            empty.setAlignmentX(Component.LEFT_ALIGNMENT);
            empty.add(label(I18n.t("Prévenez les étudiants d'un changement, d'une fermeture ou d'une date limite."),
                    Theme.font(Font.BOLD, 15), Theme.DARK));
            empty.add(Box.createVerticalStrut(6));
            empty.add(label(I18n.t("Ils la reçoivent tout de suite dans leurs notifications (la cloche en haut de l'écran)."),
                    Theme.font(Font.PLAIN, 13), Theme.MUTED));
            empty.setMaximumSize(new Dimension(Integer.MAX_VALUE, empty.getPreferredSize().height));
            list.add(empty);
        }
        for (Announcement a : items) {
            list.add(card(a));
            list.add(Box.createVerticalStrut(12));
        }
        list.revalidate();
        list.repaint();
        revalidate();
    }

    private JComponent card(Announcement a) {
        RoundedPanel card = new RoundedPanel(16, Theme.SURFACE, a.important() ? Theme.ERROR : Theme.BORDER);
        card.setLayout(new BorderLayout(16, 0));
        card.setBorder(BorderFactory.createEmptyBorder(18, 22, 18, 18));
        card.setAlignmentX(Component.LEFT_ALIGNMENT);

        JPanel texts = new JPanel();
        texts.setOpaque(false);
        texts.setLayout(new RtlBoxLayout(texts, BoxLayout.Y_AXIS));
        JPanel chips = new JPanel(new FlowLayout(FlowLayout.LEADING, 0, 0));
        chips.setOpaque(false);
        chips.setAlignmentX(Component.LEFT_ALIGNMENT);
        if (a.important()) {
            chips.add(new StatusChip(I18n.t("Importante"), Theme.ERROR_BG, Theme.ERROR));
            chips.add(Box.createHorizontalStrut(6));
        }
        chips.add(new StatusChip(a.audienceLabel(), Theme.NEUTRAL_BG, Theme.DARK));
        if (admin) {
            chips.add(Box.createHorizontalStrut(6));
            chips.add(new StatusChip(I18n.t("De : ") + a.sender(), Theme.HIGHLIGHT, Theme.PRIMARY_TEXT));
        }
        texts.add(chips);
        texts.add(Box.createVerticalStrut(8));
        texts.add(label("<html><div" + I18n.htmlAlign() + " style='width:390px'>" + NotificationRow.escape(a.title()) + "</div></html>",
                Theme.font(Font.BOLD, 15), Theme.DARK));
        texts.add(Box.createVerticalStrut(6));
        String body = a.body().length() > 260 ? a.body().substring(0, 257).strip() + "…" : a.body();
        texts.add(label("<html><div" + I18n.htmlAlign() + " style='width:390px'>" + NotificationRow.escape(body).replace("\n", "<br>") + "</div></html>",
                Theme.font(Font.PLAIN, 13), Theme.MUTED));
        texts.add(Box.createVerticalStrut(10));
        texts.add(label(I18n.t("Envoyée le ") + a.createdAt().format(WHEN()) + (a.authorName() != null ? I18n.t(" par ") + a.authorName() : ""),
                Theme.font(Font.PLAIN, 12), Theme.MUTED));
        texts.add(Box.createVerticalStrut(8));

        // read progress
        JPanel readRow = new JPanel(new FlowLayout(FlowLayout.LEADING, 0, 0));
        readRow.setOpaque(false);
        readRow.setAlignmentX(Component.LEFT_ALIGNMENT);
        ProgressBar bar = new ProgressBar(6);
        bar.setPreferredSize(new Dimension(160, 6));
        bar.setRatio(a.recipients() == 0 ? 0 : (double) a.readCount() / a.recipients());
        bar.setFill(Theme.SUCCESS);
        JPanel barBox = new JPanel(new BorderLayout());
        barBox.setOpaque(false);
        barBox.setBorder(BorderFactory.createEmptyBorder(6, 0, 0, 10));
        barBox.add(bar, BorderLayout.CENTER);
        readRow.add(barBox);
        readRow.add(label(I18n.t("Lue par ") + a.readCount() + I18n.t(" sur ") + a.recipients()
                + (a.recipients() > 1 ? I18n.t(" étudiants") : I18n.t(" étudiant")), Theme.font(Font.BOLD, 12), Theme.DARK));
        texts.add(readRow);
        card.add(texts, BorderLayout.CENTER);

        JButton remove = Buttons.secondary(I18n.t("Retirer"));
        remove.setForeground(Theme.ERROR);
        remove.setPreferredSize(new Dimension(remove.getPreferredSize().width + 8, 38));
        remove.getAccessibleContext().setAccessibleName(I18n.t("Retirer l'annonce « ") + a.title() + " »");
        remove.addActionListener(e -> remove(a));
        JPanel actions = new JPanel(new FlowLayout(FlowLayout.TRAILING, 0, 0));
        actions.setOpaque(false);
        actions.add(remove);
        card.add(actions, BorderLayout.LINE_END);
        card.setMaximumSize(new Dimension(Integer.MAX_VALUE, card.getPreferredSize().height));
        return card;
    }

    private void remove(Announcement a) {
        int ok = JOptionPane.showConfirmDialog(this,
                I18n.t("Retirer l'annonce « ") + a.title() + I18n.t(" » ?\nElle disparaîtra des notifications des étudiants."),
                I18n.t("Confirmation"), JOptionPane.YES_NO_OPTION);
        if (ok != JOptionPane.YES_OPTION) return;
        new SwingWorker<Integer, Void>() {
            @Override protected Integer doInBackground() throws Exception {
                return department != null ? dao.deleteDepartment(a.id(), department) : dao.delete(a.id(), ownService);
            }
            @Override protected void done() {
                try {
                    get();
                    setMessage(I18n.t("Annonce retirée."), false);
                    reload();
                } catch (Exception ex) {
                    ex.printStackTrace();
                    setMessage(I18n.t("Le retrait a échoué."), true);
                }
            }
        }.execute();
    }

    // =====================================================================
    // Helpers
    // =====================================================================
    private void setMessage(String text, boolean error) {
        message.setText(text);
        message.setForeground(error ? Theme.ERROR : Theme.SUCCESS);
    }

    private static JLabel label(String text, Font f, Color c) {
        JLabel l = new JLabel(text);
        l.setFont(f);
        l.setForeground(c);
        l.setAlignmentX(Component.LEFT_ALIGNMENT);
        return l;
    }

    /** A round choice button (keyboard and screen-reader friendly), optionally with a service icon. */
    private static final class Pill extends JToggleButton {
        private final ServiceIcon icon;

        Pill(String text, ServiceIcon icon) {
            super(text);
            this.icon = icon;
            setFont(Theme.font(Font.BOLD, 13));
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setOpaque(false);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            setBorder(BorderFactory.createEmptyBorder(9, icon == null ? 18 : 38, 9, 18));
            getModel().addChangeListener(e -> repaint());
            addFocusListener(new FocusAdapter() {
                @Override public void focusGained(FocusEvent e) { repaint(); }
                @Override public void focusLost(FocusEvent e) { repaint(); }
            });
        }

        /** Room for the icon on the starting side: left, or right in Arabic. */
        @Override public void setComponentOrientation(java.awt.ComponentOrientation o) {
            super.setComponentOrientation(o);
            int start = icon == null ? 18 : 38;
            setBorder(o.isLeftToRight() ? BorderFactory.createEmptyBorder(9, start, 9, 18)
                                        : BorderFactory.createEmptyBorder(9, 18, 9, start));
        }

        @Override protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            int w = getWidth(), h = getHeight();
            boolean on = isSelected();
            g2.setColor(on ? Theme.PRIMARY : getModel().isRollover() ? Theme.HOVER : Theme.SURFACE);
            g2.fillRoundRect(0, 0, w - 1, h - 1, h, h);
            g2.setColor(isFocusOwner() ? Theme.ACCENT : on ? Theme.PRIMARY : Theme.BORDER);
            g2.setStroke(new BasicStroke(isFocusOwner() ? 2f : 1f));
            g2.drawRoundRect(0, 0, w - 1, h - 1, h, h);
            if (icon != null) (on ? icon.withColor(Color.WHITE) : icon).paintIcon(this, g2, getComponentOrientation().isLeftToRight() ? 14 : w - 14 - 16, (h - 16) / 2);
            g2.dispose();
            setForeground(on ? Color.WHITE : Theme.DARK);
            super.paintComponent(g);
        }
    }
}
