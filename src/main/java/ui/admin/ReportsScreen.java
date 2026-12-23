package ui.admin;

import ui.common.DashTile;
import ui.common.ApptParts;
import ui.common.Charts;
import ui.common.RtlBoxLayout;
import ui.common.I18n;
import dao.AdminDao;
import dao.AdminDao.MonthCount;
import dao.AdminDao.ReportFigures;
import ui.common.Buttons;
import ui.common.RoundedPanel;
import ui.common.StatusChip;
import ui.common.Theme;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JFileChooser;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.SwingWorker;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.GridLayout;
import java.awt.Insets;
import java.awt.RenderingHints;
import java.io.BufferedWriter;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.LocalDate;
import java.util.List;

/** Administrator screen "Statistiques et rapports" (Figma 40:258). */
public class ReportsScreen extends JPanel {
    private static final Color RED = Theme.ERROR;
    private static final Color GREEN_BG = Theme.SUCCESS_BG;
    private static final Color AMBER_BG = Theme.WARNING_BG;
    private static final Color AMBER_FG = Theme.WARNING;
    private static final Color RED_BG = Theme.ERROR_BG;
    /** Jan … Déc in French; the short month names of the language otherwise (Mar, مارس…). */
    private static String[] MONTHS() {
        if (I18n.language() == I18n.Language.FR) {
            return new String[]{"Jan", "Fév", "Mar", "Avr", "Mai", "Jun", "Jul", "Aoû", "Sep", "Oct", "Nov", "Déc"};
        }
        String[] names = new String[12];
        for (int i = 0; i < 12; i++) {
            names[i] = java.time.Month.of(i + 1).getDisplayName(java.time.format.TextStyle.SHORT, I18n.locale()).replace(".", "");
        }
        return names;
    }
    private static final int MONTHS_SHOWN = 6;

    private record Loaded(ReportFigures figures, List<MonthCount> months, List<model.Appointment> all) {}

    private final AdminDao dao = new AdminDao();
    private Loaded last;

    private final JLabel totalValue = number();
    private final JLabel confirmedValue = number();
    private final JLabel pendingValue = number();
    private final JLabel cancelledValue = number();
    private final JLabel confirmedPct = percent();
    private final JLabel pendingPct = percent();
    private final JLabel cancelledPct = percent();
    private final Charts.Bars chart = new Charts.Bars();
    private final Charts.Ring ring = new Charts.Ring();
    private final Charts.HBars services = new Charts.HBars(170);
    private final Charts.HBars hours = new Charts.HBars();
    private final DashTile[] tiles = new DashTile[4];
    private final JLabel chartSub = new JLabel(" ");
    private final JLabel message = new JLabel(" ");
    private final JButton exportBtn = Buttons.secondary(I18n.t("Exporter (CSV)"));

    public ReportsScreen() {
        setOpaque(false);
        setLayout(new RtlBoxLayout(this, BoxLayout.Y_AXIS));
        setBorder(BorderFactory.createEmptyBorder(32, 40, 24, 40));

        add(label(I18n.t("Statistiques et rapports"), Theme.font(Font.BOLD, 32), Theme.DARK));   // large title, as on every page (no breadcrumb)
        add(Box.createVerticalStrut(14));
        add(subtitleRow());
        add(Box.createVerticalStrut(24));
        add(buildNumbers());
        add(Box.createVerticalStrut(20));
        add(buildBottom());
        add(Box.createVerticalStrut(20));
        add(twoCards(card(I18n.t("Services les plus demandés"), I18n.t("Rendez-vous non annulés, tous services confondus."), services),
                card(I18n.t("Heures les plus demandées"), I18n.t("Rendez-vous non annulés, par heure de début."), hours), 380));
        add(Box.createVerticalStrut(10));

        message.setFont(Theme.font(Font.PLAIN, 13));
        message.setAlignmentX(Component.LEFT_ALIGNMENT);
        add(message);

        exportBtn.setEnabled(false);
        reload();
    }

    // =====================================================================
    // Layout
    // =====================================================================
    private JPanel subtitleRow() {
        JPanel row = new JPanel(new BorderLayout());
        row.setOpaque(false);
        row.setAlignmentX(Component.LEFT_ALIGNMENT);
        row.add(label(I18n.t("Vue globale de l'activité universitaire."), Theme.font(Font.PLAIN, 15), Theme.MUTED),
                BorderLayout.LINE_START);
        exportBtn.setPreferredSize(new Dimension(exportBtn.getPreferredSize().width, 42));
        exportBtn.addActionListener(e -> exportReport());
        JPanel right = new JPanel(new FlowLayout(FlowLayout.TRAILING, 0, 0));
        right.setOpaque(false);
        right.add(exportBtn);
        row.add(right, BorderLayout.LINE_END);
        row.setMaximumSize(new Dimension(Integer.MAX_VALUE, 46));
        return row;
    }

    private JPanel buildNumbers() {
        JPanel row = new JPanel(new GridLayout(1, 4, 16, 0));
        row.setOpaque(false);
        row.setAlignmentX(Component.LEFT_ALIGNMENT);
        tiles[0] = new DashTile(ApptParts.Glyph.CAL, Theme.PRIMARY, I18n.t("Rendez-vous"), null);
        tiles[1] = new DashTile(ApptParts.Glyph.CHECK, Theme.SUCCESS, I18n.t("Confirmés"), null);
        tiles[2] = new DashTile(ApptParts.Glyph.CLOCK, Theme.WARNING, I18n.t("En attente"), null);
        tiles[3] = new DashTile(ApptParts.Glyph.TAG, Theme.ERROR, I18n.t("Annulés"), null);
        for (DashTile t : tiles) row.add(t);
        row.setMaximumSize(new Dimension(Integer.MAX_VALUE, row.getPreferredSize().height));
        return row;
    }

    private static RoundedPanel card(String title, String sub, JComponent body) {
        RoundedPanel card = new RoundedPanel(18, Theme.SURFACE, Theme.BORDER);
        card.setLayout(new BorderLayout(0, 14));
        card.setBorder(BorderFactory.createEmptyBorder(22, 24, 20, 24));
        JPanel head = new JPanel();
        head.setOpaque(false);
        head.setLayout(new RtlBoxLayout(head, BoxLayout.Y_AXIS));
        head.add(label(title, Theme.font(Font.BOLD, 18), Theme.DARK));
        if (sub != null) {
            head.add(Box.createVerticalStrut(3));
            head.add(label(sub, Theme.font(Font.PLAIN, 12), Theme.MUTED));
        }
        card.add(head, BorderLayout.NORTH);
        if (body != null) card.add(body, BorderLayout.CENTER);
        return card;
    }

    private static JPanel twoCards(JComponent left, JComponent right, int height) {
        JPanel row = new JPanel(new GridLayout(1, 2, 20, 0));
        row.setOpaque(false);
        row.setAlignmentX(Component.LEFT_ALIGNMENT);
        row.add(left);
        row.add(right);
        row.setPreferredSize(new Dimension(100, height));
        row.setMaximumSize(new Dimension(Integer.MAX_VALUE, height));
        return row;
    }

    private JPanel buildBottom() {
        JPanel row = new JPanel(new GridBagLayout());
        row.setOpaque(false);
        row.setAlignmentX(Component.LEFT_ALIGNMENT);

        GridBagConstraints g = new GridBagConstraints();
        g.fill = GridBagConstraints.BOTH;
        g.weighty = 1;
        g.gridy = 0;

        g.gridx = 0;
        g.weightx = 2;
        g.insets = new Insets(0, 0, 0, 14);
        row.add(chartCard(), g);

        g.gridx = 1;
        g.weightx = 1;
        g.insets = new Insets(0, 14, 0, 0);
        row.add(shareCard(), g);

        row.setPreferredSize(new Dimension(100, 340));
        row.setMaximumSize(new Dimension(Integer.MAX_VALUE, 340));
        return row;
    }

    private RoundedPanel chartCard() {
        chartSub.setFont(Theme.font(Font.PLAIN, 12));
        chartSub.setForeground(Theme.MUTED);
        RoundedPanel c = card(I18n.t("Évolution des rendez-vous"), null, chart);
        JPanel head = (JPanel) c.getComponent(0);
        head.add(Box.createVerticalStrut(3));
        chartSub.setAlignmentX(Component.LEFT_ALIGNMENT);
        head.add(chartSub);
        return c;
    }

    private RoundedPanel shareCard() {
        return card(I18n.t("Répartition"), I18n.t("Tous les rendez-vous, par statut."), ring);
    }

    // =====================================================================
    // Data
    // =====================================================================
    private void reload() {
        new SwingWorker<Loaded, Void>() {
            @Override protected Loaded doInBackground() throws Exception {
                return new Loaded(dao.reportFigures(), dao.monthlyCounts(MONTHS_SHOWN), new dao.AppointmentDao().findAll());
            }
            @Override protected void done() {
                try {
                    last = get();
                    fill();
                    exportBtn.setEnabled(true);
                } catch (Exception ex) {
                    ex.printStackTrace();
                    setMessage(I18n.t("Impossible de charger les statistiques."), true);
                }
            }
        }.execute();
    }

    private void fill() {
        ReportFigures f = last.figures();
        totalValue.setText(String.valueOf(f.total()));
        confirmedValue.setText(String.valueOf(f.confirmed()));
        pendingValue.setText(String.valueOf(f.pending()));
        cancelledValue.setText(String.valueOf(f.cancelled()));
        confirmedPct.setText(pct(f.confirmed(), f.total()));
        pendingPct.setText(pct(f.pending(), f.total()));
        cancelledPct.setText(pct(f.cancelled(), f.total()));
        tiles[0].set(String.valueOf(f.total()), I18n.t("depuis l'ouverture du portail"));
        tiles[1].set(String.valueOf(f.confirmed()), I18n.f("{0} du total", pct(f.confirmed(), f.total())));
        tiles[2].set(String.valueOf(f.pending()), I18n.f("{0} du total", pct(f.pending(), f.total())));
        tiles[3].set(String.valueOf(f.cancelled()), I18n.f("{0} du total", pct(f.cancelled(), f.total())));
        ring.setData(new String[]{I18n.t("Confirmés"), I18n.t("En attente"), I18n.t("Annulés")},
                new int[]{f.confirmed(), f.pending(), f.cancelled()},
                new Color[]{Theme.SUCCESS, Theme.WARNING, Theme.ERROR}, String.valueOf(f.total()), I18n.t("rendez-vous"));

        // the busiest services (top 7) and the busiest start hours
        java.util.Map<String, Integer> perService = new java.util.HashMap<>();
        int[] h = new int[9];
        for (model.Appointment a : last.all()) {
            if (a.status() == model.AppointmentStatus.CANCELLED) continue;
            perService.merge(I18n.data(a.serviceName()), 1, Integer::sum);
            int hr = a.startTime().getHour();
            if (hr >= 8 && hr <= 16) h[hr - 8]++;
        }
        List<java.util.Map.Entry<String, Integer>> top = new java.util.ArrayList<>(perService.entrySet());
        top.sort((x, y) -> y.getValue() - x.getValue());
        if (top.size() > 7) top = top.subList(0, 7);
        String[] sn = new String[top.size()];
        int[] sv = new int[top.size()];
        for (int i = 0; i < top.size(); i++) {
            String n = top.get(i).getKey();
            sn[i] = n.length() > 22 ? n.substring(0, 21) + "…" : n;
            sv[i] = top.get(i).getValue();
        }
        services.setData(sn, sv);
        String[] hn = new String[9];
        for (int i = 0; i < 9; i++) hn[i] = String.format("%02d:00", i + 8);
        hours.setData(hn, h);

        List<MonthCount> months = last.months();
        String[] labels = new String[months.size()];
        int[] values = new int[months.size()];
        for (int i = 0; i < months.size(); i++) {
            labels[i] = MONTHS()[months.get(i).month().getMonthValue() - 1];
            values[i] = months.get(i).count();
        }
        int sum = 0;
        for (int v : values) sum += v;
        chart.setData(labels, values, values.length - 1, I18n.t("Aucun rendez-vous sur la période"));
        chartSub.setText(I18n.f("{0} rendez-vous sur les {1} derniers mois", sum, values.length));
    }

    private static String pct(int part, int total) {
        return total == 0 ? "0 %" : Math.round(100.0 * part / total) + " %";
    }

    // =====================================================================
    // Export
    // =====================================================================
    private void exportReport() {
        if (last == null) return;
        JFileChooser fc = new JFileChooser();
        fc.setSelectedFile(new File("rapport-rendez-vous-" + LocalDate.now() + ".csv"));
        if (fc.showSaveDialog(this) != JFileChooser.APPROVE_OPTION) return;
        File f = fc.getSelectedFile();
        ReportFigures r = last.figures();
        try (BufferedWriter w = Files.newBufferedWriter(f.toPath(), StandardCharsets.UTF_8)) {
            w.write('\uFEFF');
            w.write(I18n.t("Indicateur;Valeur;Part\n"));
            w.write(I18n.t("Rendez-vous;") + r.total() + ";\n");
            w.write(I18n.t("Confirmés;") + r.confirmed() + ";" + csv(pct(r.confirmed(), r.total())) + "\n");
            w.write(I18n.t("En attente;") + r.pending() + ";" + csv(pct(r.pending(), r.total())) + "\n");
            w.write(I18n.t("Annulés;") + r.cancelled() + ";" + csv(pct(r.cancelled(), r.total())) + "\n");
            w.write("\n");
            w.write(I18n.t("Mois;Rendez-vous\n"));
            for (MonthCount m : last.months()) {
                w.write(MONTHS()[m.month().getMonthValue() - 1] + " " + m.month().getYear() + ";" + m.count() + "\n");
            }
            setMessage(I18n.t("Rapport exporté : ") + f.getName(), false);
        } catch (IOException ex) {
            ex.printStackTrace();
            setMessage(I18n.t("L'export a échoué."), true);
        }
    }

    private static String csv(String s) {
        return s == null ? "" : "\"" + s.replace("\"", "\"\"") + "\"";
    }

    // =====================================================================
    // Helpers
    // =====================================================================
    private static JLabel number() {
        JLabel l = new JLabel("–");
        l.setFont(Theme.font(Font.BOLD, 40));
        l.setForeground(Theme.DARK);
        return l;
    }

    private static JLabel percent() {
        JLabel l = new JLabel("–");
        l.setFont(Theme.font(Font.PLAIN, 17));
        l.setForeground(Theme.DARK);
        return l;
    }

    private static JLabel label(String text, Font f, Color c) {
        JLabel l = new JLabel(text);
        l.setFont(f);
        l.setForeground(c);
        l.setAlignmentX(Component.LEFT_ALIGNMENT);
        return l;
    }

    private void setMessage(String text, boolean error) {
        message.setText(text);
        message.setForeground(error ? RED : Theme.SUCCESS);
    }
}