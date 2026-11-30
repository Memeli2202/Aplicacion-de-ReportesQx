import com.intellij.uiDesigner.core.GridConstraints;
import com.intellij.uiDesigner.core.GridLayoutManager;

import javax.swing.*;
import javax.swing.event.PopupMenuEvent;
import javax.swing.event.PopupMenuListener;
import java.awt.*;
import java.awt.event.ActionListener;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;
import java.text.Normalizer;
import java.util.List;
import java.util.Locale;

/**
 * Convierte el campo de texto de ARS en una lista desplegable editable.
 *
 * El JTextField original se queda como el editor del combo, así que el resto de
 * ReportBuilder sigue usando ars.getText() / ars.setText() igual que antes, y lo que
 * se guarda en la columna "ars" sigue siendo el texto. Se puede escribir una ARS que
 * no esté en la lista (o "Privado", o dejarlo vacío), y los reportes viejos muestran
 * el valor que tengan guardado.
 *
 * Al escribir, se abre la lista y se resalta la ARS que coincide (sin importar
 * mayúsculas ni tildes); Enter la elige. Si nada coincide, Enter deja lo escrito.
 *
 * Se hace en código, así que el archivo .form no cambia.
 */
public final class SelectorArs {

    /** La lista de ARS. Para agregar o quitar una, solo se edita aquí. */
    public static final List<String> LISTA = List.of(
            "SeNaSa",
            "SEMMA",
            "CMD",
            "Plan Salud Banco Central",
            "UASD",
            "Primera ARS de Humano",
            "Humano",
            "MAPFRE Salud",
            "Universal",
            "Monumental",
            "Reservas",
            "Futuro",
            "Yunen",
            "GMA",
            "ASEMAP",
            "Renacer",
            "Meta Salud",
            "Abel González",
            "Seguros APS / APS Dominicana",
            "Bupa Dominicana",
            "BMI Companies",
            "Claria",
            "WorldWide",
            "La Colonial"
    );

    private SelectorArs() {
    }

    /**
     * Pone un combo editable en el lugar exacto del campo (mismas restricciones del
     * GridLayoutManager) y usa el mismo campo como su editor.
     *
     * @return el combo, o null si el campo no está en un panel con GridLayoutManager
     * (en ese caso el campo se queda como texto normal)
     */
    public static JComboBox<String> adjuntarA(JTextField campo) {
        Container padre = campo.getParent();
        if (padre == null || !(padre.getLayout() instanceof GridLayoutManager grid)) {
            return null;
        }
        GridConstraints restricciones = (GridConstraints) grid.getConstraintsForComponent(campo).clone();
        String textoInicial = campo.getText();

        JComboBox<String> combo = new JComboBox<>(LISTA.toArray(new String[0]));
        combo.setEditable(true);
        combo.setEditor(new EditorConCampo(campo));
        combo.setSelectedItem(null);
        //que el texto más largo de la lista no ensanche la columna del formulario
        combo.setPrototypeDisplayValue("ARS Plan Salud");
        combo.setMaximumRowCount(12);
        campo.setText(textoInicial);

        padre.remove(campo);
        padre.add(combo, restricciones);
        padre.revalidate();

        instalarBusqueda(combo, campo);
        return combo;
    }

    /** Resalta en la lista la ARS que coincide con lo que se escribe. */
    private static void instalarBusqueda(JComboBox<String> combo, JTextField campo) {
        //solo cuando el doctor teclea, no cuando el código pone el texto con setText
        //(al abrir un reporte, "Mismo paciente", o el ARS del último reporte del paciente)
        campo.addKeyListener(new KeyAdapter() {
            @Override
            public void keyTyped(KeyEvent e) {
                //invokeLater: el carácter ya está en el campo cuando esto corre
                SwingUtilities.invokeLater(() -> {
                    if (campo.getText().isBlank()) {
                        resaltar(combo, -1);
                        return;
                    }
                    if (!combo.isPopupVisible() && combo.isShowing()) {
                        combo.setPopupVisible(true);
                    }
                    resaltar(combo, mejorCoincidencia(campo.getText()));
                });
            }
        });

        //al abrir la lista con la flecha, resaltar lo que ya está escrito (si está en la lista)
        combo.addPopupMenuListener(new PopupMenuListener() {
            @Override
            public void popupMenuWillBecomeVisible(PopupMenuEvent e) {
                SwingUtilities.invokeLater(() -> resaltar(combo, mejorCoincidencia(campo.getText())));
            }

            @Override
            public void popupMenuWillBecomeInvisible(PopupMenuEvent e) {
            }

            @Override
            public void popupMenuCanceled(PopupMenuEvent e) {
            }
        });

        //Enter con la lista abierta: tomar la ARS resaltada; si no hay ninguna, dejar lo escrito
        campo.addKeyListener(new KeyAdapter() {
            @Override
            public void keyPressed(KeyEvent e) {
                if (e.getKeyCode() != KeyEvent.VK_ENTER || !combo.isPopupVisible()) {
                    return;
                }
                JList<?> lista = listaDelPopup(combo);
                Object elegido = lista == null ? null : lista.getSelectedValue();
                combo.setPopupVisible(false);
                if (elegido != null) {
                    combo.setSelectedItem(elegido);
                    campo.setText(elegido.toString());
                }
                e.consume();
            }
        });
    }

    private static void resaltar(JComboBox<String> combo, int indice) {
        JList<?> lista = listaDelPopup(combo);
        if (lista == null) {
            return;
        }
        if (indice < 0) {
            lista.clearSelection();
        } else {
            lista.setSelectedIndex(indice);
            lista.ensureIndexIsVisible(indice);
        }
    }

    private static JList<?> listaDelPopup(JComboBox<?> combo) {
        Object popup = combo.getUI().getAccessibleChild(combo, 0);
        return popup instanceof javax.swing.plaf.basic.ComboPopup p ? p.getList() : null;
    }

    /**
     * Índice de la ARS que mejor coincide con el texto, o -1 si ninguna. En orden:
     * igual, empieza así (sin contar "ARS "), una palabra empieza así, lo contiene.
     * Así "humano" da "ARS Humano" y no "Primera ARS de Humano".
     */
    static int mejorCoincidencia(String texto) {
        String buscado = normalizar(texto);
        if (buscado.isEmpty()) {
            return -1;
        }
        int porInicio = -1;
        int porPalabra = -1;
        int porContenido = -1;
        for (int i = 0; i < LISTA.size(); i++) {
            String ars = normalizar(LISTA.get(i));
            String sinPrefijo = ars.startsWith("ars ") ? ars.substring(4) : ars;
            if (ars.equals(buscado) || sinPrefijo.equals(buscado)) {
                return i;
            }
            if (porInicio < 0 && (ars.startsWith(buscado) || sinPrefijo.startsWith(buscado))) {
                porInicio = i;
            }
            if (porPalabra < 0 && ars.contains(" " + buscado)) {
                porPalabra = i;
            }
            if (porContenido < 0 && ars.contains(buscado)) {
                porContenido = i;
            }
        }
        if (porInicio >= 0) {
            return porInicio;
        }
        return porPalabra >= 0 ? porPalabra : porContenido;
    }

    /** Minúsculas, sin tildes y sin espacios repetidos: "Médico" y "medico" coinciden. */
    private static String normalizar(String s) {
        if (s == null) {
            return "";
        }
        String sinTildes = Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{M}", "");
        return sinTildes.toLowerCase(Locale.ROOT).trim().replaceAll("\\s+", " ");
    }

    /** Editor del combo que reutiliza el JTextField que ya tenía el formulario. */
    private static final class EditorConCampo implements ComboBoxEditor {
        private final JTextField campo;

        EditorConCampo(JTextField campo) {
            this.campo = campo;
            campo.setBorder(BorderFactory.createEmptyBorder(0, 2, 0, 2));
        }

        @Override
        public Component getEditorComponent() {
            return campo;
        }

        @Override
        public void setItem(Object item) {
            //el combo llama esto al elegir de la lista; si es null (nada elegido) no se borra lo escrito
            if (item == null) {
                return;
            }
            String texto = item.toString();
            if (!texto.equals(campo.getText())) {
                campo.setText(texto);
            }
        }

        @Override
        public Object getItem() {
            return campo.getText();
        }

        @Override
        public void selectAll() {
            campo.selectAll();
            campo.requestFocusInWindow();
        }

        @Override
        public void addActionListener(ActionListener l) {
            campo.addActionListener(l);
        }

        @Override
        public void removeActionListener(ActionListener l) {
            campo.removeActionListener(l);
        }
    }
}
