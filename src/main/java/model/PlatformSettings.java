package model;

import java.util.Arrays;
import java.util.List;

/**
 * The administrator's settings for the whole platform.
 *
 * @param maintenance        when true, only administrators can sign in
 * @param registrationOpen   when false, students cannot create an account themselves
 * @param allowedDomains     e-mail domains accepted for new student accounts, comma-separated
 * @param idleLogoutMinutes  sign out after this many minutes without activity (0 = never)
 * @param maxFailedLogins    wrong passwords in a row before the account is locked (0 = never)
 * @param lockoutMinutes     how long a locked account stays locked
 */
public record PlatformSettings(boolean maintenance, String maintenanceMessage, boolean registrationOpen,
                               String allowedDomains, int idleLogoutMinutes, int maxFailedLogins,
                               int lockoutMinutes) {

    /** The allowed domains as a clean list (lower case, without "@"). */
    public List<String> domains() {
        return Arrays.stream(allowedDomains == null ? new String[0] : allowedDomains.split("[,;\\s]+"))
                .map(s -> s.trim().toLowerCase().replaceFirst("^@", ""))
                .filter(s -> !s.isEmpty())
                .toList();
    }

    /** True when the e-mail ends with one of the allowed domains (any e-mail when the list is empty). */
    public boolean emailAllowed(String email) {
        List<String> d = domains();
        if (d.isEmpty()) return true;
        String e = email == null ? "" : email.trim().toLowerCase();
        return d.stream().anyMatch(dom -> e.endsWith("@" + dom));
    }
}
