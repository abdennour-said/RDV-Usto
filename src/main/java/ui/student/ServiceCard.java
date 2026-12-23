package ui.student;

import ui.common.Feedback;
import ui.common.I18n;
import model.Service;
import ui.common.StatusChip;
import ui.common.ServiceIcon;
import ui.common.Theme;

import javax.swing.BorderFactory;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextArea;
import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Container;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FlowLayout;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.RoundRectangle2D;

public class ServiceCard extends JPanel {
    private final Service service;
    private boolean selected;
    private final Feedback.Press press = new Feedback.Press(this, 0.97);

    @Override public void paint(java.awt.Graphics g) {
        java.awt.Graphics2D g2 = press.scaled(g);
        super.paint(g2);
        g2.dispose();
    }

    public ServiceCard(Service service, Runnable onClick) {
        this.service = service;
        setOpaque(false);
        setLayout(new BorderLayout(14, 0));
        setBorder(BorderFactory.createEmptyBorder(20, 20, 20, 20));
        setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));

        add(icon(), BorderLayout.LINE_START);
        add(texts(), BorderLayout.CENTER);

        MouseAdapter click = new MouseAdapter() {
            @Override public void mousePressed(MouseEvent e) { onClick.run(); }
        };
        attachClick(this, click); // every child forwards the click too
        attachClick(this, press.listener()); // and the press: the card sinks a little under the finger

        // keyboard: Tab reaches the card, Entrée or Espace chooses it (as a click)
        setFocusable(true);
        for (String k : new String[]{"ENTER", "SPACE"}) {
            getInputMap(WHEN_FOCUSED).put(javax.swing.KeyStroke.getKeyStroke(k), "choose");
        }
        getActionMap().put("choose", new javax.swing.AbstractAction() {
            @Override public void actionPerformed(java.awt.event.ActionEvent e) { onClick.run(); }
        });
        addFocusListener(new java.awt.event.FocusAdapter() {
            @Override public void focusGained(java.awt.event.FocusEvent e) { repaint(); scrollRectToVisible(new java.awt.Rectangle(getSize())); }
            @Override public void focusLost(java.awt.event.FocusEvent e) { repaint(); }
        });
    }

    /** A screen reader hears "Scolarité, 30 min, Inscriptions…, bouton radio, coché" instead of "panneau". */
    @Override public javax.accessibility.AccessibleContext getAccessibleContext() {
        if (accessibleContext == null) {
            accessibleContext = new AccessibleJPanel() {
                @Override public javax.accessibility.AccessibleRole getAccessibleRole() { return javax.accessibility.AccessibleRole.RADIO_BUTTON; }
                @Override public javax.accessibility.AccessibleStateSet getAccessibleStateSet() {
                    javax.accessibility.AccessibleStateSet set = super.getAccessibleStateSet();
                    if (selected) set.add(javax.accessibility.AccessibleState.CHECKED);
                    return set;
                }
            };
            accessibleContext.setAccessibleName(I18n.data(service.name()) + ", " + service.durationMin() + I18n.t(" min")
                    + (service.description() == null ? "" : ", " + I18n.data(service.description())));
        }
        return accessibleContext;
    }

    public Service service() { return service; }

    public void setSelected(boolean selected) {
        this.selected = selected;
        repaint();
    }

    private static void attachClick(Component c, MouseAdapter l) {
        c.addMouseListener(l);
        if (c instanceof Container ct) {
            for (Component child : ct.getComponents()) attachClick(child, l);
        }
    }

    /** The service's icon (cap, compass, people, globe or building) on a rounded tile. */
    private JPanel icon() {
        final ServiceIcon onLight = ServiceIcon.of(service, 24, null);          // primary colour
        final ServiceIcon onDark = ServiceIcon.of(service, 24, Color.WHITE);     // when selected
        JComponent box = new JComponent() {
            { setPreferredSize(new Dimension(44, 44)); }
            @Override protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(selected ? Theme.PRIMARY : Theme.PEACH);
                g2.fillRoundRect(0, 0, getWidth(), getHeight(), 14, 14);
                (selected ? onDark : onLight).paintIcon(this, g2, (getWidth() - 24) / 2, (getHeight() - 24) / 2);
                g2.dispose();
            }
        };
        JPanel wrap = new JPanel(new FlowLayout(FlowLayout.LEADING, 0, 0));
        wrap.setOpaque(false);
        wrap.add(box);
        return wrap;
    }

    private JPanel texts() {
        JPanel p = new JPanel(new BorderLayout(0, 6));
        p.setOpaque(false);
        p.setBorder(I18n.rtl() ? BorderFactory.createEmptyBorder(0, 36, 0, 0)    // room for the check circle,
                                : BorderFactory.createEmptyBorder(0, 0, 0, 36));  // which is on the left in Arabic

        JLabel name = new JLabel(I18n.data(service.name()));
        name.setFont(Theme.font(Font.BOLD, 17));
        name.setForeground(Theme.DARK);
        p.add(name, BorderLayout.NORTH);

        JTextArea desc = new JTextArea();
        desc.setLineWrap(true);
        desc.setWrapStyleWord(true);
        desc.setEditable(false);
        ((javax.swing.text.DefaultCaret) desc.getCaret()).setUpdatePolicy(javax.swing.text.DefaultCaret.NEVER_UPDATE);   // read-only: setting the text must not scroll the page
        desc.setText(I18n.data(service.description()));
        desc.setFocusable(false);
        desc.setOpaque(false);
        desc.setBorder(null);
        desc.setFont(Theme.font(Font.PLAIN, 13));
        desc.setForeground(Theme.MUTED);
        desc.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        p.add(desc, BorderLayout.CENTER);

        JPanel meta = new JPanel(new FlowLayout(FlowLayout.LEADING, 0, 0));
        meta.setOpaque(false);
        meta.add(new StatusChip(I18n.t("Sur le campus · ") + service.durationMin() + I18n.t(" min"), Theme.SOFT, Theme.PRIMARY_TEXT));
        p.add(meta, BorderLayout.SOUTH);
        return p;
    }

    @Override protected void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        float w = getWidth() - 1, h = getHeight() - 1;

        g2.setColor(selected ? Theme.PEACH : Theme.SURFACE);
        g2.fill(new RoundRectangle2D.Float(0, 0, w, h, 18, 18));

        boolean ring = selected || isFocusOwner();                 // the keyboard focus shows like the choice
        g2.setColor(ring ? Theme.ACCENT : Theme.BORDER);
        g2.setStroke(new BasicStroke(isFocusOwner() ? 3f : selected ? 2f : 1f));
        float o = ring ? 1.5f : 0;
        g2.draw(new RoundRectangle2D.Float(o, o, w - 2 * o, h - 2 * o, 18, 18));

        boolean rtl = !getComponentOrientation().isLeftToRight();
        int d = 22, cx = rtl ? 16 : getWidth() - d - 16, cy = 16; // check circle, top right (top left in Arabic)
        if (selected) {
            g2.setColor(Theme.PRIMARY);
            g2.fillOval(cx, cy, d, d);
            g2.setColor(Color.WHITE);
            g2.setStroke(new BasicStroke(2.2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g2.drawLine(cx + 6, cy + 11, cx + 10, cy + 15);
            g2.drawLine(cx + 10, cy + 15, cx + 16, cy + 7);
        } else {
            g2.setColor(Theme.BORDER);
            g2.setStroke(new BasicStroke(2f));
            g2.drawOval(cx, cy, d, d);
        }
        g2.dispose();
    }
}