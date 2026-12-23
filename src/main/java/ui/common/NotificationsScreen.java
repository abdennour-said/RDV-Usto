package ui.common;

import model.Notification;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JSeparator;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.util.List;
import java.util.function.Consumer;

/**
 * "Notifications" page, the same for the three roles: filter Toutes / Non lues, "Tout marquer comme lu",
 * then the list, newest first. Clicking a notification marks it read and opens the screen it is about.
 */
public class NotificationsScreen extends JPanel {
    private static final Color RED = Theme.ERROR;

    private final NotificationCenter center;
    private boolean unreadOnly;
    private final FilterChip all = new FilterChip(I18n.t("Toutes"), () -> setFilter(false));
    private final FilterChip unread = new FilterChip(I18n.t("Non lues"), () -> setFilter(true));
    private final JButton markAll = Buttons.secondary(I18n.t("Tout marquer comme lu"));
    private final JPanel list = new FitPanel(null);
    private final JLabel message = new JLabel(" ");
    private final Consumer<Integer> onCount = n -> {
        unread.setText(I18n.t("Non lues · ") + n);
        markAll.setEnabled(n > 0);
        reload();                                   // something changed (new notification, read elsewhere)
    };

    public NotificationsScreen(NotificationCenter center, String breadcrumbRoot) {
        this.center = center;
        setOpaque(false);
        setLayout(new RtlBoxLayout(this, BoxLayout.Y_AXIS));
        setBorder(BorderFactory.createEmptyBorder(32, 40, 24, 40));

        add(new PageHeader(breadcrumbRoot + I18n.t(" / Notifications"), I18n.t("Notifications"),
                I18n.t("Les événements qui vous concernent, du plus récent au plus ancien.")));
        add(Box.createVerticalStrut(24));

        // toolbar: filters left, "Tout marquer comme lu" right
        JPanel bar = new FitPanel(new BorderLayout());
        bar.setAlignmentX(Component.LEFT_ALIGNMENT);
        JPanel chips = new JPanel(new FlowLayout(FlowLayout.LEADING, 8, 0));
        chips.setOpaque(false);
        chips.add(all);
        chips.add(unread);
        bar.add(chips, BorderLayout.LINE_START);
        markAll.setPreferredSize(new Dimension(markAll.getPreferredSize().width + 16, 42));
        markAll.addActionListener(e -> center.markAllRead(() -> setMessage(I18n.t("Toutes les notifications sont marquées comme lues."))));
        JPanel right = new JPanel(new FlowLayout(FlowLayout.TRAILING, 0, 0));
        right.setOpaque(false);
        right.add(markAll);
        bar.add(right, BorderLayout.LINE_END);
        add(bar);
        add(Box.createVerticalStrut(16));

        RoundedPanel card = new RoundedPanel(16, Theme.SURFACE, Theme.BORDER);
        card.setLayout(new BorderLayout());
        card.setBorder(BorderFactory.createEmptyBorder(10, 10, 10, 10));
        card.setAlignmentX(Component.LEFT_ALIGNMENT);
        list.setLayout(new RtlBoxLayout(list, BoxLayout.Y_AXIS));
        card.add(list, BorderLayout.CENTER);
        add(new FitPanel(new BorderLayout()) {{
            setAlignmentX(Component.LEFT_ALIGNMENT);
            add(card, BorderLayout.CENTER);
        }});
        add(Box.createVerticalStrut(10));

        message.setFont(Theme.font(Font.PLAIN, 13));
        message.setForeground(Theme.SUCCESS);
        message.setAlignmentX(Component.LEFT_ALIGNMENT);
        add(message);
        add(Box.createVerticalGlue());

        all.setSelected(true);
        center.addListener(onCount);                // also loads the list once
    }

    @Override public void removeNotify() {
        center.removeListener(onCount);             // the page is gone: stop following the count
        super.removeNotify();
    }

    private void setFilter(boolean onlyUnread) {
        unreadOnly = onlyUnread;
        all.setSelected(!onlyUnread);
        unread.setSelected(onlyUnread);
        reload();
    }

    private void reload() {
        center.load(unreadOnly, 0, this::fill, () -> {
            list.removeAll();
            list.add(note(I18n.t("Impossible de charger les notifications. Vérifiez la connexion à la base de données."), RED));
            list.revalidate();
        });
    }

    private void fill(List<Notification> items) {
        list.removeAll();
        if (items.isEmpty()) {
            list.add(note(unreadOnly ? I18n.t("Aucune notification non lue.") : I18n.t("Aucune notification pour le moment."), Theme.MUTED));
        }
        for (int i = 0; i < items.size(); i++) {
            if (i > 0) {
                JSeparator line = new JSeparator();
                line.setForeground(Theme.BORDER);
                line.setMaximumSize(new Dimension(Integer.MAX_VALUE, 1));
                line.setAlignmentX(Component.LEFT_ALIGNMENT);
                list.add(line);
            }
            Notification n = items.get(i);
            list.add(new NotificationRow(n, 640, true, () -> center.open(n)));
        }
        list.revalidate();
        list.repaint();
    }

    private static JLabel note(String text, Color c) {
        JLabel l = new JLabel(text);
        l.setFont(Theme.font(Font.PLAIN, 14));
        l.setForeground(c);
        l.setBorder(BorderFactory.createEmptyBorder(16, 14, 16, 14));
        l.setAlignmentX(Component.LEFT_ALIGNMENT);
        return l;
    }

    private void setMessage(String text) {
        message.setText(text);
    }
}
