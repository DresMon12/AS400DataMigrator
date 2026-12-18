package ui;

import config.AppConfig;
import model.PreviewResult;

import javax.swing.BorderFactory;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JDialog;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.ListSelectionModel;
import javax.swing.event.ListSelectionEvent;
import javax.swing.event.ListSelectionListener;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public class NullDefaultsDialog extends JDialog {
    private final Map<String, String> rules = new LinkedHashMap<String, String>();
    private final List<String> rowKeys = new ArrayList<String>();
    private final PreviewResult lastPreview;

    private boolean confirmed = false;
    private boolean resultApplyEnabled = true;
    private Map<String, String> resultRules;

    private final JCheckBox applyCheck;
    private final DefaultTableModel tableModel;
    private final JTable table;
    private final JTextField colField;
    private final JTextField valField;
    private final JButton pickPreviewBtn;

    public NullDefaultsDialog(
            JFrame owner,
            boolean initialApplyEnabled,
            Map<String, String> initialRules,
            PreviewResult lastPreview) {
        super(owner, "Reglas de reemplazo NULL (" + AppConfig.DEFAULT_CONFIG_FILE + ")", true);
        this.lastPreview = lastPreview;

        if (initialRules != null) {
            for (Map.Entry<String, String> entry : initialRules.entrySet()) {
                String col = entry.getKey() == null ? "" : entry.getKey().trim().toUpperCase(Locale.ROOT);
                if (!col.isEmpty()) {
                    rules.put(col, entry.getValue() == null ? "" : entry.getValue());
                }
            }
        }

        setSize(720, 500);
        setMinimumSize(new Dimension(620, 420));
        setLocationRelativeTo(owner);

        JPanel root = new JPanel(new BorderLayout(0, 10));
        root.setBackground(UiTheme.BG_COLOR);
        root.setBorder(BorderFactory.createEmptyBorder(12, 12, 12, 12));

        // Encabezado del dialogo
        JPanel topPanel = new JPanel();
        topPanel.setLayout(new BoxLayout(topPanel, BoxLayout.Y_AXIS));
        topPanel.setBackground(UiTheme.BG_COLOR);

        applyCheck = new JCheckBox("Activar reemplazos de NULL en las migraciones (evita errores SQL0407)");
        applyCheck.setSelected(initialApplyEnabled);
        applyCheck.setFont(UiTheme.FONT_BOLD);
        applyCheck.setBackground(UiTheme.BG_COLOR);
        applyCheck.setAlignmentX(Component.LEFT_ALIGNMENT);

        JLabel infoLabel = new JLabel(
                "Las reglas se guardan localmente en " + AppConfig.DEFAULT_CONFIG_FILE
                        + " usando el prefijo " + AppConfig.NULL_DEFAULT_PREFIX + "<COLUMNA>."
        );
        infoLabel.setForeground(UiTheme.MUTED_TEXT);
        infoLabel.setFont(UiTheme.FONT_SMALL);
        infoLabel.setBorder(BorderFactory.createEmptyBorder(3, 2, 0, 0));
        infoLabel.setAlignmentX(Component.LEFT_ALIGNMENT);

        topPanel.add(applyCheck);
        topPanel.add(infoLabel);
        root.add(topPanel, BorderLayout.NORTH);

        // Tabla de reglas
        tableModel = new DefaultTableModel(new Object[] { "Columna", "Valor de reemplazo" }, 0) {
            @Override
            public boolean isCellEditable(int row, int column) {
                return false;
            }
        };
        table = new JTable(tableModel);
        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        table.setRowHeight(24);
        table.getColumnModel().getColumn(0).setPreferredWidth(220);
        table.getColumnModel().getColumn(1).setPreferredWidth(420);
        table.getColumnModel().getColumn(0).setCellRenderer(new ColumnNameRenderer());
        table.getColumnModel().getColumn(1).setCellRenderer(new ReplacementValueRenderer());

        JScrollPane tableScroll = new JScrollPane(table);

        // Formulario inferior
        JPanel formPanel = new JPanel(new GridBagLayout());
        formPanel.setBackground(UiTheme.CARD_BG);
        formPanel.setBorder(UiTheme.createCardBorder("Agregar / Editar regla"));

        colField = new JTextField();
        colField.setFont(UiTheme.FONT_MONO);
        valField = new JTextField();
        valField.setFont(UiTheme.FONT_MONO);
        valField.setToolTipText("Se conservan espacios exactos. Deja vacio para reemplazar NULL por cadena vacia \"\".");

        pickPreviewBtn = new JButton("Desde preview...");
        boolean hasPreviewCols = lastPreview != null && !lastPreview.getColumns().isEmpty();
        pickPreviewBtn.setEnabled(hasPreviewCols);
        pickPreviewBtn.setToolTipText(hasPreviewCols
                ? "Elegir una columna de la ultima vista previa ejecutada."
                : "Ejecuta 'Previsualizar (F5)' primero para elegir columnas de la lista.");

        GridBagConstraints gbc = new GridBagConstraints();
        gbc.insets = new Insets(4, 4, 4, 6);
        gbc.anchor = GridBagConstraints.WEST;

        gbc.gridx = 0; gbc.gridy = 0; gbc.weightx = 0; gbc.fill = GridBagConstraints.NONE;
        formPanel.add(new JLabel("Columna:"), gbc);
        gbc.gridx = 1; gbc.weightx = 1.0; gbc.fill = GridBagConstraints.HORIZONTAL;
        formPanel.add(colField, gbc);
        gbc.gridx = 2; gbc.weightx = 0; gbc.fill = GridBagConstraints.NONE;
        formPanel.add(pickPreviewBtn, gbc);

        gbc.gridx = 0; gbc.gridy = 1; gbc.weightx = 0; gbc.fill = GridBagConstraints.NONE;
        formPanel.add(new JLabel("Valor:"), gbc);
        gbc.gridx = 1; gbc.gridwidth = 2; gbc.weightx = 1.0; gbc.fill = GridBagConstraints.HORIZONTAL;
        formPanel.add(valField, gbc);

        JTextArea hintArea = new JTextArea(
                "Formatos soportados segun tipo DB2:  DATE -> 2001-01-01, 01/01/01 (dd/MM/yy, ventana IBM i 1940-2039), "
                        + "0001-01-01 (ISO), YYYYMMDD o CURRENT_DATE  |  TIME -> 00:00:00 o CURRENT_TIME  |  "
                        + "TIMESTAMP -> 2001-01-01 00:00:00 o CURRENT_TIMESTAMP  |  NUMERIC/DECIMAL -> 0  |  "
                        + "CHAR/VARCHAR -> texto exacto, espacio \" \" o vacio \"\"."
        );
        hintArea.setEditable(false);
        hintArea.setFocusable(false);
        hintArea.setWrapStyleWord(true);
        hintArea.setLineWrap(true);
        hintArea.setOpaque(false);
        hintArea.setFont(UiTheme.FONT_SMALL);
        hintArea.setForeground(UiTheme.MUTED_TEXT);

        gbc.gridx = 0; gbc.gridy = 2; gbc.gridwidth = 3; gbc.weightx = 1.0;
        gbc.fill = GridBagConstraints.HORIZONTAL;
        gbc.insets = new Insets(4, 4, 2, 4);
        formPanel.add(hintArea, gbc);

        JPanel formButtons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        formButtons.setBackground(UiTheme.CARD_BG);
        JButton addBtn = new JButton("Agregar / Actualizar");
        JButton delBtn = new JButton("Eliminar");
        JButton clearBtn = new JButton("Limpiar");
        formButtons.add(addBtn);
        formButtons.add(delBtn);
        formButtons.add(clearBtn);

        gbc.gridx = 0; gbc.gridy = 3; gbc.gridwidth = 3; gbc.weightx = 1.0;
        gbc.fill = GridBagConstraints.HORIZONTAL;
        gbc.insets = new Insets(4, 4, 0, 4);
        formPanel.add(formButtons, gbc);

        JPanel centerPanel = new JPanel(new BorderLayout(0, 10));
        centerPanel.setBackground(UiTheme.BG_COLOR);
        centerPanel.add(tableScroll, BorderLayout.CENTER);
        centerPanel.add(formPanel, BorderLayout.SOUTH);
        root.add(centerPanel, BorderLayout.CENTER);

        // Botones inferiores
        JPanel footer = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        footer.setBackground(UiTheme.BG_COLOR);
        JButton cancelBtn = new JButton("Cancelar");
        JButton saveBtn = UiTheme.createActionButton("Guardar cambios", UiTheme.PRIMARY, UiTheme.PRIMARY_HOVER);
        footer.add(cancelBtn);
        footer.add(saveBtn);
        root.add(footer, BorderLayout.SOUTH);

        setContentPane(root);
        refreshTable();

        table.getSelectionModel().addListSelectionListener(new ListSelectionListener() {
            @Override
            public void valueChanged(ListSelectionEvent e) {
                if (!e.getValueIsAdjusting()) {
                    loadSelectionIntoForm();
                }
            }
        });

        pickPreviewBtn.addActionListener(new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent e) {
                pickColumnFromPreview();
            }
        });

        addBtn.addActionListener(new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent e) {
                saveEntry();
            }
        });

        delBtn.addActionListener(new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent e) {
                deleteSelected();
            }
        });

        clearBtn.addActionListener(new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent e) {
                clearForm();
            }
        });

        cancelBtn.addActionListener(new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent e) {
                confirmed = false;
                resultRules = null;
                dispose();
            }
        });

        saveBtn.addActionListener(new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent e) {
                handleSaveAndClose();
            }
        });
    }

    public boolean isConfirmed() {
        return confirmed;
    }

    public boolean isApplyEnabled() {
        return resultApplyEnabled;
    }

    public Map<String, String> getResultRules() {
        return resultRules;
    }

    private void refreshTable() {
        rowKeys.clear();
        tableModel.setRowCount(0);
        for (Map.Entry<String, String> entry : rules.entrySet()) {
            rowKeys.add(entry.getKey());
            tableModel.addRow(new Object[] { entry.getKey(), entry.getValue() });
        }
    }

    private void loadSelectionIntoForm() {
        int row = table.getSelectedRow();
        if (row < 0 || row >= rowKeys.size()) {
            return;
        }
        String key = rowKeys.get(row);
        colField.setText(key);
        valField.setText(rules.get(key));
    }

    private void clearForm() {
        table.clearSelection();
        colField.setText("");
        valField.setText("");
    }

    private void pickColumnFromPreview() {
        if (lastPreview == null || lastPreview.getColumns().isEmpty()) {
            return;
        }
        List<String> cols = lastPreview.getColumns();
        List<String> types = lastPreview.getColumnTypes();
        String[] options = new String[cols.size()];
        for (int i = 0; i < cols.size(); i++) {
            String type = (types != null && i < types.size() && types.get(i) != null && !types.get(i).isEmpty())
                    ? " (" + types.get(i) + ")"
                    : "";
            options[i] = cols.get(i) + type;
        }

        Object selected = JOptionPane.showInputDialog(
                this,
                "Selecciona la columna de la vista previa:",
                "Elegir columna",
                JOptionPane.PLAIN_MESSAGE,
                null,
                options,
                options[0]
        );
        if (selected != null) {
            String text = selected.toString();
            int paren = text.indexOf(" (");
            String colName = paren > 0 ? text.substring(0, paren) : text;
            colField.setText(colName.trim().toUpperCase(Locale.ROOT));
            valField.requestFocusInWindow();
        }
    }

    private String validateColumnName(String raw) {
        String col = raw == null ? "" : raw.trim().toUpperCase(Locale.ROOT);
        if (col.isEmpty()) {
            JOptionPane.showMessageDialog(
                    this,
                    "Ingresa el nombre de la columna (ej. DEBDTX).",
                    "Dato faltante",
                    JOptionPane.WARNING_MESSAGE
            );
            return null;
        }
        for (int i = 0; i < col.length(); i++) {
            char ch = col.charAt(i);
            if (Character.isWhitespace(ch) || ch == '=' || ch == ':' || ch == '\\') {
                JOptionPane.showMessageDialog(
                        this,
                        "El nombre de columna no puede contener espacios ni los caracteres '=', ':' o '\\'.",
                        "Columna invalida",
                        JOptionPane.WARNING_MESSAGE
                );
                return null;
            }
        }
        return col;
    }

    private boolean saveEntry() {
        String col = validateColumnName(colField.getText());
        if (col == null) {
            return false;
        }
        // No se hace trim() al valor para permitir espacios intencionales (ej. " " en columnas CHAR)
        String val = valField.getText() == null ? "" : valField.getText();

        int selectedRow = table.getSelectedRow();
        if (selectedRow >= 0 && selectedRow < rowKeys.size()) {
            String oldKey = rowKeys.get(selectedRow);
            if (!oldKey.equals(col)) {
                rules.remove(oldKey);
            }
        }
        rules.put(col, val);
        refreshTable();
        clearForm();
        return true;
    }

    private void deleteSelected() {
        int selectedRow = table.getSelectedRow();
        if (selectedRow < 0 || selectedRow >= rowKeys.size()) {
            return;
        }
        String key = rowKeys.get(selectedRow);
        rules.remove(key);
        refreshTable();
        clearForm();
    }

    private void handleSaveAndClose() {
        String typedCol = colField.getText() == null ? "" : colField.getText().trim().toUpperCase(Locale.ROOT);
        String typedVal = valField.getText() == null ? "" : valField.getText();

        if (!typedCol.isEmpty()) {
            boolean isDifferent = !rules.containsKey(typedCol) || !typedVal.equals(rules.get(typedCol));
            if (isDifferent) {
                int choice = JOptionPane.showConfirmDialog(
                        this,
                        "Hay una regla sin agregar o actualizar en el formulario (" + typedCol + ").\n"
                                + "Deseas agregarla antes de guardar?",
                        "Cambios pendientes en el formulario",
                        JOptionPane.YES_NO_CANCEL_OPTION,
                        JOptionPane.QUESTION_MESSAGE
                );
                if (choice == JOptionPane.CANCEL_OPTION || choice == JOptionPane.CLOSED_OPTION) {
                    return;
                }
                if (choice == JOptionPane.YES_OPTION) {
                    if (!saveEntry()) {
                        return;
                    }
                }
            }
        }

        confirmed = true;
        resultApplyEnabled = applyCheck.isSelected();
        resultRules = new LinkedHashMap<String, String>(rules);
        dispose();
    }

    private static class ColumnNameRenderer extends DefaultTableCellRenderer {
        @Override
        public Component getTableCellRendererComponent(
                JTable table, Object value, boolean isSelected, boolean hasFocus, int row, int column) {
            super.getTableCellRendererComponent(table, value, isSelected, hasFocus, row, column);
            setFont(UiTheme.FONT_MONO);
            if (!isSelected) {
                setForeground(UiTheme.TEXT_COLOR);
            }
            return this;
        }
    }

    private static class ReplacementValueRenderer extends DefaultTableCellRenderer {
        private final Font italicFont = UiTheme.FONT_MONO.deriveFont(Font.ITALIC);

        @Override
        public Component getTableCellRendererComponent(
                JTable table, Object value, boolean isSelected, boolean hasFocus, int row, int column) {
            String raw = value == null ? "" : value.toString();
            if (raw.isEmpty()) {
                super.getTableCellRendererComponent(table, "<VACIO \"\">", isSelected, hasFocus, row, column);
                setFont(italicFont);
                setToolTipText("Cadena vacia (longitud 0)");
                if (!isSelected) {
                    setForeground(UiTheme.MUTED_TEXT);
                }
            } else if (isAllSpaces(raw)) {
                super.getTableCellRendererComponent(
                        table, "<ESPACIO x" + raw.length() + ">", isSelected, hasFocus, row, column
                );
                setFont(italicFont);
                setToolTipText("Valor compuesto solo por " + raw.length() + " espacio(s)");
                if (!isSelected) {
                    setForeground(UiTheme.MUTED_TEXT);
                }
            } else {
                super.getTableCellRendererComponent(table, raw, isSelected, hasFocus, row, column);
                setFont(UiTheme.FONT_MONO);
                setToolTipText("Valor exacto (" + raw.length() + " caracteres): [" + raw + "]");
                if (!isSelected) {
                    setForeground(UiTheme.TEXT_COLOR);
                }
            }
            return this;
        }

        private boolean isAllSpaces(String s) {
            for (int i = 0; i < s.length(); i++) {
                if (s.charAt(i) != ' ') {
                    return false;
                }
            }
            return true;
        }
    }
}
