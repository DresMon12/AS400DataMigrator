package ui;

import model.ServerAlias;
import service.SqlValidator;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.ListSelectionModel;
import javax.swing.event.ListSelectionEvent;
import javax.swing.event.ListSelectionListener;
import javax.swing.table.DefaultTableModel;
import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;
import java.util.ArrayList;
import java.util.List;

public class ServerManagerDialog extends JDialog {
    private final List<ServerAlias> servers;
    private List<ServerAlias> result;

    private final DefaultTableModel tableModel;
    private final JTable table;
    private final JTextField aliasField;
    private final JTextField hostField;
    private final JTextField userField;

    public ServerManagerDialog(JFrame owner, List<ServerAlias> initialServers) {
        super(owner, "Gestionar servidores (servers.properties)", true);
        this.servers = new ArrayList<ServerAlias>(initialServers);

        setSize(640, 420);
        setMinimumSize(new java.awt.Dimension(560, 360));
        setLocationRelativeTo(owner);

        JPanel root = new JPanel(new BorderLayout(0, 10));
        root.setBackground(UiTheme.BG_COLOR);
        root.setBorder(BorderFactory.createEmptyBorder(12, 12, 12, 12));

        JLabel infoLabel = new JLabel("Los alias se guardan solo localmente en servers.properties (sin contrasenas).");
        infoLabel.setForeground(UiTheme.MUTED_TEXT);
        infoLabel.setFont(UiTheme.FONT_SMALL);
        root.add(infoLabel, BorderLayout.NORTH);

        tableModel = new DefaultTableModel(new Object[] { "Alias", "Host / IP", "Usuario por defecto" }, 0) {
            @Override
            public boolean isCellEditable(int row, int column) {
                return false;
            }
        };
        table = new JTable(tableModel);
        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        table.setRowHeight(24);
        table.getColumnModel().getColumn(0).setPreferredWidth(150);
        table.getColumnModel().getColumn(1).setPreferredWidth(210);
        table.getColumnModel().getColumn(2).setPreferredWidth(180);

        JScrollPane tableScroll = new JScrollPane(table);

        // Formulario inferior
        JPanel formPanel = new JPanel(new GridBagLayout());
        formPanel.setBackground(UiTheme.CARD_BG);
        formPanel.setBorder(UiTheme.createCardBorder("Agregar / Editar servidor"));

        aliasField = new JTextField();
        hostField = new JTextField();
        userField = new JTextField();

        GridBagConstraints gbc = new GridBagConstraints();
        gbc.insets = new Insets(4, 4, 4, 8);
        gbc.anchor = GridBagConstraints.WEST;

        gbc.gridx = 0; gbc.gridy = 0; gbc.weightx = 0; gbc.fill = GridBagConstraints.NONE;
        formPanel.add(new JLabel("Alias:"), gbc);
        gbc.gridx = 1; gbc.weightx = 1.0; gbc.fill = GridBagConstraints.HORIZONTAL;
        formPanel.add(aliasField, gbc);

        gbc.gridx = 2; gbc.weightx = 0; gbc.fill = GridBagConstraints.NONE;
        formPanel.add(new JLabel("Host / IP:"), gbc);
        gbc.gridx = 3; gbc.weightx = 1.0; gbc.fill = GridBagConstraints.HORIZONTAL;
        formPanel.add(hostField, gbc);

        gbc.gridx = 0; gbc.gridy = 1; gbc.weightx = 0; gbc.fill = GridBagConstraints.NONE;
        formPanel.add(new JLabel("Usuario def.:"), gbc);
        gbc.gridx = 1; gbc.weightx = 1.0; gbc.fill = GridBagConstraints.HORIZONTAL;
        formPanel.add(userField, gbc);

        JPanel formButtons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        formButtons.setBackground(UiTheme.CARD_BG);
        JButton addBtn = new JButton("Agregar / Actualizar");
        JButton delBtn = new JButton("Eliminar");
        JButton clearBtn = new JButton("Limpiar");
        formButtons.add(addBtn);
        formButtons.add(delBtn);
        formButtons.add(clearBtn);

        gbc.gridx = 2; gbc.gridy = 1; gbc.gridwidth = 2; gbc.weightx = 1.0; gbc.fill = GridBagConstraints.HORIZONTAL;
        formPanel.add(formButtons, gbc);

        JPanel centerPanel = new JPanel(new BorderLayout(0, 10));
        centerPanel.setBackground(UiTheme.BG_COLOR);
        centerPanel.add(tableScroll, BorderLayout.CENTER);
        centerPanel.add(formPanel, BorderLayout.SOUTH);
        root.add(centerPanel, BorderLayout.CENTER);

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
                result = null;
                dispose();
            }
        });

        saveBtn.addActionListener(new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent e) {
                result = new ArrayList<ServerAlias>(servers);
                dispose();
            }
        });
    }

    public List<ServerAlias> getResult() {
        return result;
    }

    private void refreshTable() {
        tableModel.setRowCount(0);
        for (ServerAlias srv : servers) {
            tableModel.addRow(new Object[] { srv.getAlias(), srv.getHost(), srv.getDefaultUser() });
        }
    }

    private void loadSelectionIntoForm() {
        int row = table.getSelectedRow();
        if (row < 0 || row >= servers.size()) {
            return;
        }
        ServerAlias srv = servers.get(row);
        aliasField.setText(srv.getAlias());
        hostField.setText(srv.getHost());
        userField.setText(srv.getDefaultUser());
    }

    private void clearForm() {
        table.clearSelection();
        aliasField.setText("");
        hostField.setText("");
        userField.setText("");
    }

    private void saveEntry() {
        String alias = aliasField.getText().trim();
        if (alias.isEmpty()) {
            JOptionPane.showMessageDialog(this, "Ingresa un alias para el servidor.", "Dato faltante", JOptionPane.WARNING_MESSAGE);
            return;
        }
        String host;
        try {
            host = SqlValidator.validateHost(hostField.getText());
        } catch (IllegalArgumentException ex) {
            JOptionPane.showMessageDialog(this, ex.getMessage(), "Host invalido", JOptionPane.WARNING_MESSAGE);
            return;
        }
        String user = userField.getText().trim();

        int selected = table.getSelectedRow();
        if (selected >= 0 && selected < servers.size()) {
            servers.set(selected, new ServerAlias(alias, host, user));
        } else {
            int existing = -1;
            for (int i = 0; i < servers.size(); i++) {
                if (servers.get(i).getAlias().equalsIgnoreCase(alias)) {
                    existing = i;
                    break;
                }
            }
            if (existing >= 0) {
                servers.set(existing, new ServerAlias(alias, host, user));
            } else {
                servers.add(new ServerAlias(alias, host, user));
            }
        }
        refreshTable();
        clearForm();
    }

    private void deleteSelected() {
        int selected = table.getSelectedRow();
        if (selected < 0 || selected >= servers.size()) {
            return;
        }
        servers.remove(selected);
        refreshTable();
        clearForm();
    }
}
