package ui.manager;

import ui.common.I18n;

/**
 * The start of the "Mon service / …" path above the service pages. A service manager sees
 * "Mon service"; the head of a department, who moves between services, sees the service's name
 * ("Scolarité / Paramètres").
 */
public final class Crumbs {
    private Crumbs() {}

    private static String serviceName;   // null: "Mon service"

    /** Set by the window before it builds a page: the service shown, or null for a service manager. */
    public static void setServiceName(String name) { serviceName = name; }

    /** The translated path, with "Mon service" replaced by the service's name when there is one. */
    static String t(String frPath) {
        String path = I18n.t(frPath), mine = I18n.t("Mon service");
        if (serviceName == null || !path.startsWith(mine)) return path;
        return serviceName + path.substring(mine.length());
    }
}
