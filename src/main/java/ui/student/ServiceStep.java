package ui.student;

import ui.common.Feedback;
import ui.common.RtlBoxLayout;
import ui.common.I18n;
import dao.ServiceDao;
import model.Service;
import ui.common.Theme;

import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.SwingWorker;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.GridLayout;
import java.util.ArrayList;
import java.util.List;

public class ServiceStep extends JPanel {
    private final BookingState state;
    private final Runnable onChange;
    private final JPanel grid = new JPanel(new GridLayout(0, 2, 16, 16));
    private final JLabel error = label(" ", Theme.SMALL, Theme.ERROR);
    private final List<ServiceCard> cards = new ArrayList<>();

    private final int studentId;                         // the student only sees their department's services + university-wide ones

    public ServiceStep(BookingState state, int studentId, Runnable onChange) {
        this.studentId = studentId;
        this.state = state;
        this.onChange = onChange;
        setOpaque(false);
        setLayout(new BorderLayout());

        JPanel top = new JPanel();
        top.setOpaque(false);
        top.setLayout(new RtlBoxLayout(top, BoxLayout.Y_AXIS));
        top.add(label(I18n.t("Quel service souhaitez-vous rencontrer ?"), Theme.font(Font.BOLD, 20), Theme.DARK));
        top.add(Box.createVerticalStrut(4));
        top.add(label(I18n.t("Sélectionnez un service pour continuer."), Theme.BODY, Theme.MUTED));
        top.add(Box.createVerticalStrut(20));
        grid.setOpaque(false);
        grid.setAlignmentX(Component.LEFT_ALIGNMENT);
        top.add(grid);
        top.add(Box.createVerticalStrut(8));
        top.add(error);
        add(top, BorderLayout.NORTH);

        load();
    }

    private void load() {
        new SwingWorker<List<Service>, Void>() {
            @Override protected List<Service> doInBackground() throws Exception {
                return new ServiceDao().findForStudent(studentId);
            }
            @Override protected void done() {
                try {
                    for (Service s : get()) {
                        ServiceCard card = new ServiceCard(s, () -> select(s));
                        card.setPreferredSize(new Dimension(100, 140));
                        if (state.service != null && state.service.id() == s.id()) card.setSelected(true);
                        cards.add(card);
                        grid.add(card);
                    }
                    grid.revalidate();
                    grid.repaint();
                } catch (Exception ex) {
                    ex.printStackTrace();
                    Feedback.error(error, I18n.t("Impossible de charger les services."), null);
                }
            }
        }.execute();
    }

    private void select(Service s) {
        if (state.service == null || state.service.id() != s.id()) {
            state.date = state.wantedDate; // a new service means new available dates (the day picked in the calendar is tried first)
            state.time = null;
        }
        state.service = s;
        for (ServiceCard c : cards) c.setSelected(c.service().id() == s.id());
        onChange.run();
    }

    private static JLabel label(String text, Font f, Color c) {
        JLabel l = new JLabel(text);
        l.setFont(f);
        l.setForeground(c);
        l.setAlignmentX(Component.LEFT_ALIGNMENT);
        return l;
    }
}