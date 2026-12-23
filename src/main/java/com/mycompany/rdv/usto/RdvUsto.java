package com.mycompany.rdv.usto;

import ui.common.A11y;
import com.formdev.flatlaf.themes.FlatMacLightLaf;
import ui.auth.LoginFrame;
import ui.common.I18n;
import ui.common.Theme;

import javax.swing.SwingUtilities;

public class RdvUsto {
    public static void main(String[] args) throws Exception {
        // "--web": the phone version's server (its own process, started by "Utiliser sur mon téléphone")
        if (java.util.Arrays.asList(args).contains("--web")) {
            web.WebServer.main(args);
            return;
        }
        frenchDialogs();
        FlatMacLightLaf.setup();
        ui.common.A11y.install();                    // arrow keys in button groups (keyboard-only use)
        ui.common.Brand.reload();                    // the university's name and logo chosen by the administrator
        ui.common.Brand.updateDockIcon();            // the round logo in the Dock (no white plate), in the theme colour
        ui.common.Motion.readSystemSetting();        // the Mac's "Reduce motion" (fewer animations)
        ui.common.Depth.install();                   // a dimming layer behind every dialog
        SwingUtilities.invokeLater(() -> {
            Theme.applyRemembered();                 // the login window opens in the last theme used here
            new LoginFrame().setVisible(true);
        });
    }

    /**
     * Opens the interface in the last language used on this computer (French the first time), and puts
     * Swing's ready-made windows (Oui / Non, the file chooser) in that language too.
     */
    public static void frenchDialogs() {
        I18n.applyRemembered();
    }
}
