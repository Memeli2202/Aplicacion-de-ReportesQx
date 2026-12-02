import com.formdev.flatlaf.FlatLaf;
import com.formdev.flatlaf.FlatLightLaf;
import com.formdev.flatlaf.themes.FlatMacLightLaf;
import com.formdev.flatlaf.util.SystemInfo;

import java.util.Map;

void main() {
    //the look and feel has to be installed before any window or dialog is created
    instalarAspecto();

    javax.swing.SwingUtilities.invokeLater(() -> {
        new javax.swing.SwingWorker<SesionSupabase, Void>() {
            @Override
            protected SesionSupabase doInBackground() {
                //try to silently restore a previously saved session first,
                //so the doctor doesn't have to log in on every launch
                return SupabaseAuthClient.restaurarSesion();
            }

            @Override
            protected void done() {
                SesionSupabase sesion = null;
                try {
                    sesion = get();
                } catch (Exception ignored) {
                }

                //a saved session of a not-yet-approved account can't use the
                //desktop app: explain and forget it (LogInForm checks new logins)
                if (sesion != null && !SupabaseAuthClient.puedeUsarEscritorio(sesion)) {
                    javax.swing.JOptionPane.showMessageDialog(null, SupabaseAuthClient.mensajeSinAcceso(sesion),
                            "Doctor Helper", javax.swing.JOptionPane.INFORMATION_MESSAGE);
                    SupabaseAuthClient.cerrarSesion();
                    sesion = null;
                }

                //no saved session (or it's no longer valid) - show the login dialog
                if (sesion == null) {
                    sesion = LogInForm.mostrar(null);
                }

                if (sesion != null) {
                    //doctors and admins get the report form; secretaries their own window
                    VentanaSecretaria.abrirVentanaPrincipal(sesion);
                } else {
                    //user closed the login dialog without authenticating
                    System.exit(0);
                }
            }
        }.execute();
    });
}

/**
 * Installs FlatLaf so the app looks modern and the same on Windows and macOS
 * (macOS gets the macOS-styled variant). The clinic teal is used as the accent
 * for focus rings, checkboxes, selections and progress bars.
 *
 * If FlatLaf can't be loaded for any reason, the app simply keeps the default
 * Java look and opens normally - the look is never a reason not to start.
 */
private void instalarAspecto() {
    try {
        //a slightly deeper teal than the buttons' #00ACC1, so white text on a
        //selected row or list item stays readable
        FlatLaf.setGlobalExtraDefaults(Map.of("@accentColor", "#0097A7"));

        boolean instalado = false;
        if (SystemInfo.isMacOS) {
            //light title bar even when macOS itself is in dark mode, to match the light theme
            System.setProperty("apple.awt.application.appearance", "NSAppearanceNameAqua");
            instalado = FlatMacLightLaf.setup();
        }
        if (!instalado) {
            instalado = FlatLightLaf.setup();
        }
        if (!instalado) {
            return; //FlatLaf already logged why; keep the default look
        }

        //rounded corners that match BotonColoreado's 8px buttons
        javax.swing.UIManager.put("Button.arc", 8);
        javax.swing.UIManager.put("Component.arc", 8);
        javax.swing.UIManager.put("TextComponent.arc", 8);
        javax.swing.UIManager.put("ScrollBar.showButtons", false);
        javax.swing.UIManager.put("ScrollBar.thumbArc", 999);
        javax.swing.UIManager.put("ScrollBar.thumbInsets", new java.awt.Insets(2, 2, 2, 2));
    } catch (Throwable t) {
        System.err.println("FlatLaf could not be installed, using the default look: " + t);
    }
}
