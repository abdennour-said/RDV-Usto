package ui.common;

import javax.swing.JTable;
import java.awt.Component;

/** Table cell "icon + service name": the icon the admin chose for that service, or guessed from the name. */
public class ServiceCell extends TableStyle.TextCell {
    public ServiceCell(boolean bold) { super(bold); }

    @Override public Component getTableCellRendererComponent(JTable t, Object v, boolean sel, boolean foc, int r, int c) {
        super.getTableCellRendererComponent(t, v, sel, foc, r, c);
        String name = v == null ? "" : v.toString();
        boolean real = !name.isBlank() && !name.equals(I18n.t("Non affecté")) && !name.equals("—");
        setIcon(real ? ServiceIcon.forName(name, 18, null) : null);
        setIconTextGap(8);
        return this;
    }
}
