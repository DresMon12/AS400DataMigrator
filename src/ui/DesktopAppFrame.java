package ui;

import config.AppConfig;
import db.As400ConnectionFactory;
import model.MigrationOptions;
import model.MigrationStats;
import model.PreviewResult;
import model.ServerAlias;
import model.ServerCredentials;
import service.DataMigrator;
import service.SqlValidator;
import service.UpdateChecker;
import service.XlsxExporter;

import javax.swing.AbstractAction;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JFileChooser;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.JProgressBar;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.JTabbedPane;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.JTextPane;
import javax.swing.JViewport;
import javax.swing.KeyStroke;
import javax.swing.Scrollable;
import javax.swing.SwingUtilities;
import javax.swing.SwingWorker;
import javax.swing.WindowConstants;
import javax.swing.filechooser.FileNameExtensionFilter;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;
import javax.swing.text.AttributeSet;
import javax.swing.text.BadLocationException;
import javax.swing.text.SimpleAttributeSet;
import javax.swing.text.StyleConstants;
import javax.swing.text.StyledDocument;
import javax.swing.undo.UndoManager;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Desktop;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.LayoutManager;
import java.awt.Rectangle;
import java.awt.Toolkit;
import java.awt.datatransfer.StringSelection;
import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.io.BufferedWriter;
import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.net.URI;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.SQLException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.atomic.AtomicBoolean;

public class DesktopAppFrame extends JFrame {
    private static final String MANUAL_OPTION = "Manual";

    private final Path baseDir;
    private final Path configPath;
    private final AppConfig config;
    private final String currentVersion;
    private final DataMigrator migrator = new DataMigrator();
    private final AtomicBoolean cancelFlag = new AtomicBoolean(false);
    private final SimpleDateFormat timeFormat = new SimpleDateFormat("HH:mm:ss");

    private boolean busy = false;
    private PreviewResult lastPreview;

    // Controles de servidor origen
    private JComboBox<String> srcAliasCombo;
    private JTextField srcHostField;
    private JTextField srcUserField;
    private JPasswordField srcPassField;
    private char srcEchoChar;
    private JButton srcTestBtn;
    private JLabel srcStatusLabel;

    // Controles de servidor destino
    private JComboBox<String> dstAliasCombo;
    private JTextField dstHostField;
    private JTextField dstUserField;
    private JPasswordField dstPassField;
    private char dstEchoChar;
    private JButton dstTestBtn;
    private JLabel dstStatusLabel;

    // Controles de consulta y parametros
    private JTextArea sqlArea;
    private JTextField previewLimitField;
    private JTextField targetTableField;
    private JTextField batchSizeField;
    private JTextField maxRowsField;
    private JCheckBox useTxCheck;
    private JCheckBox includeColsCheck;
    private JCheckBox trimStringsCheck;
    private JCheckBox applyNullDefaultsCheck;
    private JButton manageNullsBtn;
    private JLabel nullSummaryLabel;

    // Acciones y progreso
    private JButton previewBtn;
    private JButton migrateBtn;
    private JButton cancelBtn;
    private JProgressBar progressBar;
    private JLabel metricsLabel;
    private JLabel statusBarLabel;

    // Distribucion adaptable y pestañas inferiores
    private JSplitPane mainSplit;
    private JPanel configPanel;
    private JTabbedPane bottomTabs;
    private JTextPane logPane;
    private JTable previewTable;
    private DefaultTableModel previewModel;
    private JLabel previewInfoLabel;
    private JButton exportExcelBtn;

    private boolean suppressAliasEvent = false;

    public DesktopAppFrame(Path baseDir, AppConfig config, String configSourceDesc) {
        super("AS400 Data Migrator — Escritorio (Java 8 + JT400)");
        this.baseDir = baseDir;
        this.configPath = baseDir.resolve(AppConfig.DEFAULT_CONFIG_FILE);
        this.config = config;
        this.currentVersion = UpdateChecker.getCurrentVersion(baseDir);
        setTitle("AS400 Data Migrator v" + currentVersion + " — Escritorio (Java 8 + JT400)");

        setIconImages(UiTheme.createAppIcons());
        setDefaultCloseOperation(WindowConstants.DO_NOTHING_ON_CLOSE);
        setSize(1140, 760);
        setMinimumSize(new Dimension(920, 600));
        setLocationRelativeTo(null);

        buildUi();
        populateAliasCombos();
        applyConfigToFields();
        registerShortcuts();

        appendLog("info", "Configuracion cargada desde: " + configSourceDesc);
        logDriverStatus();
        logNullRulesStatus();
        appendLog("info", "Listo. Configura origen y destino, escribe tu SELECT/WITH y presiona 'Iniciar migracion'.");

        addWindowListener(new WindowAdapter() {
            @Override
            public void windowOpened(WindowEvent e) {
                SwingUtilities.invokeLater(new Runnable() {
                    @Override
                    public void run() {
                        adjustInitialDivider();
                    }
                });
                checkForUpdatesInBackground();
            }

            @Override
            public void windowClosing(WindowEvent e) {
                handleWindowClose();
            }
        });
    }

    private void buildUi() {
        JPanel root = new JPanel(new BorderLayout());
        root.setBackground(UiTheme.BG_COLOR);

        root.add(buildHeader(), BorderLayout.NORTH);

        configPanel = new ScrollablePanel(new BorderLayout(0, 6));
        configPanel.setBackground(UiTheme.BG_COLOR);
        configPanel.add(buildServersRow(), BorderLayout.NORTH);
        configPanel.add(buildQueryCard(), BorderLayout.CENTER);

        JScrollPane topScroll = new JScrollPane(configPanel);
        topScroll.setBorder(BorderFactory.createEmptyBorder());
        topScroll.setHorizontalScrollBarPolicy(JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        topScroll.setVerticalScrollBarPolicy(JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED);
        topScroll.getVerticalScrollBar().setUnitIncrement(16);
        topScroll.getViewport().setBackground(UiTheme.BG_COLOR);
        topScroll.setMinimumSize(new Dimension(0, 180));

        JPanel bottomPanel = new JPanel(new BorderLayout(0, 6));
        bottomPanel.setBackground(UiTheme.BG_COLOR);
        bottomPanel.add(buildActionBar(), BorderLayout.NORTH);
        bottomPanel.add(buildBottomTabs(), BorderLayout.CENTER);
        bottomPanel.setMinimumSize(new Dimension(0, 240));
        bottomPanel.setPreferredSize(new Dimension(0, 280));

        mainSplit = new JSplitPane(JSplitPane.VERTICAL_SPLIT, topScroll, bottomPanel);
        mainSplit.setBorder(BorderFactory.createEmptyBorder());
        mainSplit.setDividerSize(7);
        mainSplit.setResizeWeight(0.0); // El espacio extra al maximizar va al log/vista previa
        mainSplit.setContinuousLayout(true);
        mainSplit.setOneTouchExpandable(true);
        mainSplit.addComponentListener(new ComponentAdapter() {
            @Override
            public void componentResized(ComponentEvent e) {
                ensureBottomVisible();
            }
        });

        JPanel main = new JPanel(new BorderLayout());
        main.setBackground(UiTheme.BG_COLOR);
        main.setBorder(BorderFactory.createEmptyBorder(6, 12, 6, 12));
        main.add(mainSplit, BorderLayout.CENTER);

        root.add(main, BorderLayout.CENTER);
        root.add(buildStatusBar(), BorderLayout.SOUTH);
        setContentPane(root);
    }

    private JPanel buildHeader() {
        JPanel header = new JPanel(new BorderLayout());
        header.setBackground(UiTheme.HEADER_BG);
        header.setBorder(BorderFactory.createEmptyBorder(6, 16, 6, 14));

        JPanel titles = new JPanel();
        titles.setLayout(new BoxLayout(titles, BoxLayout.Y_AXIS));
        titles.setOpaque(false);

        JLabel title = new JLabel("AS400 Data Migrator  v" + currentVersion);
        title.setFont(UiTheme.FONT_HEADER);
        title.setForeground(Color.WHITE);

        JLabel subtitle = new JLabel("Transferencia por lotes en streaming entre servidores IBM i (DB2 for i) — Java 8 + JT400");
        subtitle.setFont(UiTheme.FONT_SMALL);
        subtitle.setForeground(UiTheme.HEADER_SUB);

        titles.add(title);
        titles.add(subtitle);
        header.add(titles, BorderLayout.WEST);

        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 2));
        buttons.setOpaque(false);
        JButton manageBtn = new JButton("Gestionar servidores");
        JButton saveBtn = new JButton("Guardar preferencias");
        manageBtn.addActionListener(new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent e) {
                openServerManager();
            }
        });
        saveBtn.addActionListener(new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent e) {
                savePreferences(false);
            }
        });
        buttons.add(manageBtn);
        buttons.add(saveBtn);
        header.add(buttons, BorderLayout.EAST);

        return header;
    }

    private JPanel buildServersRow() {
        JPanel row = new JPanel(new GridBagLayout());
        row.setBackground(UiTheme.BG_COLOR);

        srcAliasCombo = new JComboBox<String>();
        srcHostField = new JTextField();
        srcUserField = new JTextField();
        srcPassField = new JPasswordField();
        srcEchoChar = srcPassField.getEchoChar();
        srcTestBtn = new JButton("Probar conexion");
        srcStatusLabel = new JLabel("Sin probar");

        dstAliasCombo = new JComboBox<String>();
        dstHostField = new JTextField();
        dstUserField = new JTextField();
        dstPassField = new JPasswordField();
        dstEchoChar = dstPassField.getEchoChar();
        dstTestBtn = new JButton("Probar conexion");
        dstStatusLabel = new JLabel("Sin probar");

        JPanel srcCard = buildServerCard(
                "Servidor Origen (lectura SELECT)",
                srcAliasCombo, srcHostField, srcUserField, srcPassField, srcEchoChar,
                srcTestBtn, srcStatusLabel, true
        );
        JPanel dstCard = buildServerCard(
                "Servidor Destino (insercion por lotes)",
                dstAliasCombo, dstHostField, dstUserField, dstPassField, dstEchoChar,
                dstTestBtn, dstStatusLabel, false
        );

        JButton swapBtn = new JButton("<html>&#8644;</html>");
        swapBtn.setToolTipText("Intercambiar origen y destino");
        swapBtn.setMargin(new Insets(4, 8, 4, 8));
        swapBtn.addActionListener(new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent e) {
                swapServers();
            }
        });

        GridBagConstraints gbc = new GridBagConstraints();
        gbc.gridy = 0;
        gbc.fill = GridBagConstraints.BOTH;

        gbc.gridx = 0; gbc.weightx = 0.5;
        row.add(srcCard, gbc);

        gbc.gridx = 1; gbc.weightx = 0; gbc.fill = GridBagConstraints.NONE;
        gbc.insets = new Insets(0, 6, 0, 6);
        row.add(swapBtn, gbc);

        gbc.gridx = 2; gbc.weightx = 0.5; gbc.fill = GridBagConstraints.BOTH;
        gbc.insets = new Insets(0, 0, 0, 0);
        row.add(dstCard, gbc);

        return row;
    }

    private JPanel buildServerCard(
            String title,
            final JComboBox<String> aliasCombo,
            final JTextField hostField,
            final JTextField userField,
            final JPasswordField passField,
            final char defaultEcho,
            JButton testBtn,
            JLabel statusLabel,
            final boolean isSource) {

        JPanel card = new JPanel(new GridBagLayout());
        card.setBackground(UiTheme.CARD_BG);
        card.setBorder(UiTheme.createCardBorder(title));

        final JCheckBox showPassCheck = new JCheckBox("Ver");
        showPassCheck.setBackground(UiTheme.CARD_BG);
        showPassCheck.addActionListener(new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent e) {
                passField.setEchoChar(showPassCheck.isSelected() ? (char) 0 : defaultEcho);
            }
        });

        aliasCombo.addActionListener(new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent e) {
                if (!suppressAliasEvent) {
                    applySelectedAlias(aliasCombo, hostField, userField);
                }
            }
        });

        testBtn.addActionListener(new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent e) {
                startTestConnection(isSource);
            }
        });

        statusLabel.setFont(UiTheme.FONT_SMALL);
        statusLabel.setForeground(UiTheme.MUTED_TEXT);

        GridBagConstraints gbc = new GridBagConstraints();
        gbc.insets = new Insets(2, 4, 2, 4);
        gbc.anchor = GridBagConstraints.WEST;

        gbc.gridx = 0; gbc.gridy = 0; gbc.weightx = 0; gbc.fill = GridBagConstraints.NONE;
        card.add(new JLabel("Servidor:"), gbc);
        gbc.gridx = 1; gbc.gridwidth = 2; gbc.weightx = 1.0; gbc.fill = GridBagConstraints.HORIZONTAL;
        card.add(aliasCombo, gbc);

        gbc.gridx = 0; gbc.gridy = 1; gbc.gridwidth = 1; gbc.weightx = 0; gbc.fill = GridBagConstraints.NONE;
        card.add(new JLabel("Host / IP:"), gbc);
        gbc.gridx = 1; gbc.gridwidth = 2; gbc.weightx = 1.0; gbc.fill = GridBagConstraints.HORIZONTAL;
        card.add(hostField, gbc);

        gbc.gridx = 0; gbc.gridy = 2; gbc.gridwidth = 1; gbc.weightx = 0; gbc.fill = GridBagConstraints.NONE;
        card.add(new JLabel("Usuario:"), gbc);
        gbc.gridx = 1; gbc.gridwidth = 2; gbc.weightx = 1.0; gbc.fill = GridBagConstraints.HORIZONTAL;
        card.add(userField, gbc);

        gbc.gridx = 0; gbc.gridy = 3; gbc.gridwidth = 1; gbc.weightx = 0; gbc.fill = GridBagConstraints.NONE;
        card.add(new JLabel("Contrasena:"), gbc);
        gbc.gridx = 1; gbc.weightx = 1.0; gbc.fill = GridBagConstraints.HORIZONTAL;
        card.add(passField, gbc);
        gbc.gridx = 2; gbc.weightx = 0; gbc.fill = GridBagConstraints.NONE;
        card.add(showPassCheck, gbc);

        JPanel bottomRow = new JPanel(new BorderLayout());
        bottomRow.setBackground(UiTheme.CARD_BG);
        bottomRow.add(testBtn, BorderLayout.WEST);
        bottomRow.add(statusLabel, BorderLayout.EAST);

        gbc.gridx = 0; gbc.gridy = 4; gbc.gridwidth = 3; gbc.weightx = 1.0;
        gbc.fill = GridBagConstraints.HORIZONTAL;
        gbc.insets = new Insets(6, 4, 0, 4);
        card.add(bottomRow, gbc);

        return card;
    }

    private JPanel buildQueryCard() {
        JPanel card = new JPanel(new BorderLayout(0, 6));
        card.setBackground(UiTheme.CARD_BG);
        card.setBorder(UiTheme.createCardBorder("Consulta SQL y destino"));

        JPanel toolbar = new JPanel(new BorderLayout());
        toolbar.setBackground(UiTheme.CARD_BG);
        JLabel sqlLabel = new JLabel("Consulta de lectura (SELECT / WITH):");
        sqlLabel.setFont(UiTheme.FONT_BOLD);
        sqlLabel.setForeground(UiTheme.TEXT_COLOR);
        toolbar.add(sqlLabel, BorderLayout.WEST);

        JPanel rightTools = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        rightTools.setBackground(UiTheme.CARD_BG);
        rightTools.add(new JLabel("Filas preview (0 = todos):"));
        previewLimitField = new JTextField("20", 6);
        previewLimitField.setToolTipText("0 = mostrar todos los registros (puede usar bastante memoria en consultas grandes).");
        rightTools.add(previewLimitField);

        JButton loadSqlBtn = new JButton("Cargar .sql...");
        loadSqlBtn.addActionListener(new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent e) {
                loadSqlFile();
            }
        });
        JButton clearSqlBtn = new JButton("Limpiar");
        clearSqlBtn.addActionListener(new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent e) {
                sqlArea.setText("");
            }
        });
        rightTools.add(loadSqlBtn);
        rightTools.add(clearSqlBtn);
        toolbar.add(rightTools, BorderLayout.EAST);
        card.add(toolbar, BorderLayout.NORTH);

        sqlArea = new JTextArea(3, 80);
        sqlArea.setFont(UiTheme.FONT_MONO);
        sqlArea.setTabSize(4);
        attachUndoSupport(sqlArea);
        JScrollPane sqlScroll = new JScrollPane(sqlArea);
        sqlScroll.setBorder(BorderFactory.createLineBorder(UiTheme.BORDER_COLOR, 1));
        sqlScroll.setMinimumSize(new Dimension(0, 56));
        card.add(sqlScroll, BorderLayout.CENTER);

        JPanel bottom = new JPanel();
        bottom.setLayout(new BoxLayout(bottom, BoxLayout.Y_AXIS));
        bottom.setBackground(UiTheme.CARD_BG);

        JPanel paramsRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 2));
        paramsRow.setBackground(UiTheme.CARD_BG);
        paramsRow.setAlignmentX(Component.LEFT_ALIGNMENT);
        paramsRow.add(new JLabel("Tabla destino (LIBRERIA.ARCHIVO):"));
        targetTableField = new JTextField(22);
        targetTableField.setFont(UiTheme.FONT_MONO);
        paramsRow.add(targetTableField);

        paramsRow.add(Box.createHorizontalStrut(8));
        paramsRow.add(new JLabel("Lote:"));
        batchSizeField = new JTextField("100", 6);
        paramsRow.add(batchSizeField);

        paramsRow.add(Box.createHorizontalStrut(8));
        paramsRow.add(new JLabel("Max. registros (0 = todos):"));
        maxRowsField = new JTextField("0", 8);
        paramsRow.add(maxRowsField);

        JPanel optionsRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 12, 1));
        optionsRow.setBackground(UiTheme.CARD_BG);
        optionsRow.setAlignmentX(Component.LEFT_ALIGNMENT);
        useTxCheck = new JCheckBox("Transacciones atomicas (COMMIT / ROLLBACK)");
        useTxCheck.setBackground(UiTheme.CARD_BG);
        useTxCheck.setToolTipText("Desmarca esta casilla si el archivo destino no tiene journal (error SQL7008).");

        includeColsCheck = new JCheckBox("Incluir nombres de columna en INSERT");
        includeColsCheck.setBackground(UiTheme.CARD_BG);
        includeColsCheck.setToolTipText("Genera INSERT INTO LIB.ARCH (COL1, COL2...) VALUES (?, ?...).");

        trimStringsCheck = new JCheckBox("Recortar espacios en CHAR (rtrim)");
        trimStringsCheck.setBackground(UiTheme.CARD_BG);
        trimStringsCheck.setToolTipText("Elimina espacios finales en columnas de tipo CHAR/NCHAR.");

        optionsRow.add(useTxCheck);
        optionsRow.add(includeColsCheck);
        optionsRow.add(trimStringsCheck);

        JPanel nullRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 1));
        nullRow.setBackground(UiTheme.CARD_BG);
        nullRow.setAlignmentX(Component.LEFT_ALIGNMENT);
        applyNullDefaultsCheck = new JCheckBox("Reemplazar NULL por defecto (evita SQL0407)");
        applyNullDefaultsCheck.setBackground(UiTheme.CARD_BG);
        applyNullDefaultsCheck.setToolTipText(
                "Aplica las reglas migration.null.default.<COLUMNA>=<VALOR> definidas en 'Configurar reglas NULL...'."
        );
        applyNullDefaultsCheck.addActionListener(new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent e) {
                updateNullRulesSummary();
            }
        });

        manageNullsBtn = new JButton("Configurar reglas NULL...");
        manageNullsBtn.addActionListener(new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent e) {
                openNullDefaultsManager();
            }
        });

        nullSummaryLabel = new JLabel("Sin reglas configuradas");
        nullSummaryLabel.setFont(UiTheme.FONT_SMALL);
        nullSummaryLabel.setForeground(UiTheme.MUTED_TEXT);

        nullRow.add(applyNullDefaultsCheck);
        nullRow.add(manageNullsBtn);
        nullRow.add(nullSummaryLabel);

        bottom.add(paramsRow);
        bottom.add(optionsRow);
        bottom.add(nullRow);
        card.add(bottom, BorderLayout.SOUTH);

        return card;
    }

    private JPanel buildActionBar() {
        JPanel wrapper = new JPanel(new BorderLayout(0, 4));
        wrapper.setBackground(UiTheme.BG_COLOR);

        JPanel bar = new JPanel(new BorderLayout(12, 0));
        bar.setBackground(UiTheme.BG_COLOR);

        JPanel btns = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        btns.setBackground(UiTheme.BG_COLOR);

        previewBtn = new JButton("Previsualizar (F5)");
        previewBtn.setPreferredSize(new Dimension(previewBtn.getPreferredSize().width + 8, 32));
        previewBtn.addActionListener(new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent e) {
                startPreview();
            }
        });

        migrateBtn = UiTheme.createActionButton("Iniciar migracion (Ctrl+Enter)", UiTheme.PRIMARY, UiTheme.PRIMARY_HOVER);
        migrateBtn.addActionListener(new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent e) {
                startMigration();
            }
        });

        cancelBtn = UiTheme.createActionButton("Cancelar", UiTheme.DANGER, UiTheme.DANGER_HOVER);
        cancelBtn.setEnabled(false);
        cancelBtn.addActionListener(new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent e) {
                requestCancel();
            }
        });

        btns.add(previewBtn);
        btns.add(migrateBtn);
        btns.add(cancelBtn);

        progressBar = new JProgressBar(0, 100);
        progressBar.setStringPainted(true);
        progressBar.setString("Listo");
        progressBar.setPreferredSize(new Dimension(200, 22));

        bar.add(btns, BorderLayout.WEST);
        bar.add(progressBar, BorderLayout.CENTER);

        metricsLabel = new JLabel("Leidos: 0  |  Insertados: 0  |  Lotes: 0  |  Tiempo: 0.00 s  |  Velocidad: 0.0 filas/s");
        metricsLabel.setFont(UiTheme.FONT_MONO);
        metricsLabel.setForeground(UiTheme.TEXT_COLOR);
        metricsLabel.setBorder(BorderFactory.createEmptyBorder(0, 6, 0, 0));

        wrapper.add(bar, BorderLayout.NORTH);
        wrapper.add(metricsLabel, BorderLayout.SOUTH);
        return wrapper;
    }

    private JTabbedPane buildBottomTabs() {
        bottomTabs = new JTabbedPane();
        bottomTabs.setMinimumSize(new Dimension(0, 170));

        // Pestaña Log
        JPanel logTab = new JPanel(new BorderLayout(0, 4));
        logTab.setBackground(UiTheme.CARD_BG);
        logTab.setBorder(BorderFactory.createEmptyBorder(6, 6, 6, 6));

        JPanel logTools = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        logTools.setBackground(UiTheme.CARD_BG);
        JButton clearLogBtn = new JButton("Limpiar log");
        JButton saveLogBtn = new JButton("Guardar log...");
        JButton copyLogBtn = new JButton("Copiar log");

        clearLogBtn.addActionListener(new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent e) {
                logPane.setText("");
            }
        });
        saveLogBtn.addActionListener(new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent e) {
                saveLogToFile();
            }
        });
        copyLogBtn.addActionListener(new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent e) {
                copyLogToClipboard();
            }
        });

        logTools.add(clearLogBtn);
        logTools.add(saveLogBtn);
        logTools.add(copyLogBtn);
        logTab.add(logTools, BorderLayout.NORTH);

        logPane = new JTextPane();
        logPane.setEditable(false);
        logPane.setBackground(UiTheme.LOG_BG);
        logPane.setForeground(UiTheme.LOG_INFO);
        logPane.setFont(UiTheme.FONT_MONO);
        logPane.setBorder(BorderFactory.createEmptyBorder(6, 8, 6, 8));
        JScrollPane logScroll = new JScrollPane(logPane);
        logScroll.setBorder(BorderFactory.createLineBorder(UiTheme.LOG_BG));
        logScroll.setMinimumSize(new Dimension(0, 110));
        logScroll.setPreferredSize(new Dimension(0, 180));
        logTab.add(logScroll, BorderLayout.CENTER);

        // Pestaña Vista previa
        JPanel previewTab = new JPanel(new BorderLayout(0, 4));
        previewTab.setBackground(UiTheme.CARD_BG);
        previewTab.setBorder(BorderFactory.createEmptyBorder(6, 6, 6, 6));

        JPanel previewTools = new JPanel(new BorderLayout());
        previewTools.setBackground(UiTheme.CARD_BG);
        previewInfoLabel = new JLabel("Ejecuta 'Previsualizar (F5)' para inspeccionar columnas y datos.");
        previewInfoLabel.setFont(UiTheme.FONT_SMALL);
        previewInfoLabel.setForeground(UiTheme.MUTED_TEXT);

        exportExcelBtn = new JButton("Exportar Excel...");
        exportExcelBtn.setEnabled(false);
        exportExcelBtn.addActionListener(new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent e) {
                exportPreviewExcel();
            }
        });
        previewTools.add(previewInfoLabel, BorderLayout.WEST);
        previewTools.add(exportExcelBtn, BorderLayout.EAST);
        previewTab.add(previewTools, BorderLayout.NORTH);

        previewModel = new DefaultTableModel() {
            @Override
            public boolean isCellEditable(int row, int column) {
                return false;
            }
        };
        previewTable = new JTable(previewModel);
        previewTable.setAutoResizeMode(JTable.AUTO_RESIZE_OFF);
        previewTable.setRowHeight(22);
        previewTable.setDefaultRenderer(Object.class, new NullAwareCellRenderer());

        JScrollPane previewScroll = new JScrollPane(previewTable);
        previewScroll.setMinimumSize(new Dimension(0, 110));
        previewScroll.setPreferredSize(new Dimension(0, 180));
        previewTab.add(previewScroll, BorderLayout.CENTER);

        bottomTabs.addTab("  Registro (Log)  ", logTab);
        bottomTabs.addTab("  Vista previa de datos  ", previewTab);
        return bottomTabs;
    }

    private JPanel buildStatusBar() {
        JPanel bar = new JPanel(new BorderLayout());
        bar.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 0, 0, UiTheme.BORDER_COLOR),
                BorderFactory.createEmptyBorder(3, 12, 3, 12)
        ));
        bar.setBackground(UiTheme.BG_COLOR);
        statusBarLabel = new JLabel("Listo");
        statusBarLabel.setFont(UiTheme.FONT_SMALL);
        statusBarLabel.setForeground(UiTheme.TEXT_COLOR);
        bar.add(statusBarLabel, BorderLayout.WEST);
        return bar;
    }

    private void attachUndoSupport(JTextArea area) {
        final UndoManager undo = new UndoManager();
        area.getDocument().addUndoableEditListener(undo);
        int menuMask = Toolkit.getDefaultToolkit().getMenuShortcutKeyMask();
        area.getInputMap().put(KeyStroke.getKeyStroke(KeyEvent.VK_Z, menuMask), "UndoAction");
        area.getActionMap().put("UndoAction", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                if (undo.canUndo()) {
                    undo.undo();
                }
            }
        });
        area.getInputMap().put(KeyStroke.getKeyStroke(KeyEvent.VK_Y, menuMask), "RedoAction");
        area.getActionMap().put("RedoAction", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                if (undo.canRedo()) {
                    undo.redo();
                }
            }
        });
    }

    private void registerShortcuts() {
        JComponent rootPane = getRootPane();
        rootPane.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).put(
                KeyStroke.getKeyStroke(KeyEvent.VK_F5, 0), "PreviewShortcut"
        );
        rootPane.getActionMap().put("PreviewShortcut", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                if (!busy) {
                    startPreview();
                }
            }
        });
        rootPane.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).put(
                KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, InputEvent.CTRL_DOWN_MASK), "MigrateShortcut"
        );
        rootPane.getActionMap().put("MigrateShortcut", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                if (!busy) {
                    startMigration();
                }
            }
        });
    }

    private void applyConfigToFields() {
        batchSizeField.setText(String.valueOf(config.getBatchSize()));
        useTxCheck.setSelected(config.isUseTransactions());
        includeColsCheck.setSelected(config.isIncludeColumnNames());
        trimStringsCheck.setSelected(config.isTrimStrings());
        applyNullDefaultsCheck.setSelected(config.isApplyNullDefaults());
        updateNullRulesSummary();
    }

    private void updateNullRulesSummary() {
        Map<String, String> rules = config.getNullDefaults();
        if (rules.isEmpty()) {
            nullSummaryLabel.setText("Sin reglas configuradas");
            nullSummaryLabel.setForeground(UiTheme.MUTED_TEXT);
            nullSummaryLabel.setToolTipText("Usa 'Configurar reglas NULL...' para definir valores por defecto.");
            return;
        }

        StringBuilder fullTooltip = new StringBuilder("<html>Reglas configuradas:<br>");
        StringBuilder shortList = new StringBuilder();
        int idx = 0;
        for (Map.Entry<String, String> entry : rules.entrySet()) {
            String formatted = entry.getKey() + "=" + DataMigrator.formatValueForLog(entry.getValue());
            fullTooltip.append(escapeHtml(formatted)).append("<br>");
            if (idx < 3) {
                if (idx > 0) {
                    shortList.append(", ");
                }
                shortList.append(entry.getKey());
                if (rules.size() == 1) {
                    shortList.append('=').append(DataMigrator.formatValueForLog(entry.getValue()));
                }
            }
            idx++;
        }
        fullTooltip.append("</html>");
        if (rules.size() > 3) {
            shortList.append("...");
        }

        String noun = rules.size() == 1 ? "regla" : "reglas";
        if (applyNullDefaultsCheck.isSelected()) {
            nullSummaryLabel.setText(rules.size() + " " + noun + " activa" + (rules.size() == 1 ? "" : "s") + ": " + shortList.toString());
            nullSummaryLabel.setForeground(UiTheme.SUCCESS);
        } else {
            nullSummaryLabel.setText(rules.size() + " " + noun + " guardada" + (rules.size() == 1 ? "" : "s") + " (desactivado)");
            nullSummaryLabel.setForeground(UiTheme.WARN);
        }
        nullSummaryLabel.setToolTipText(fullTooltip.toString());
    }

    private String escapeHtml(String text) {
        return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    private void populateAliasCombos() {
        suppressAliasEvent = true;
        try {
            Object prevSrc = srcAliasCombo.getSelectedItem();
            Object prevDst = dstAliasCombo.getSelectedItem();

            srcAliasCombo.removeAllItems();
            dstAliasCombo.removeAllItems();
            srcAliasCombo.addItem(MANUAL_OPTION);
            dstAliasCombo.addItem(MANUAL_OPTION);

            for (ServerAlias srv : config.getServers()) {
                srcAliasCombo.addItem(srv.toLabel());
                dstAliasCombo.addItem(srv.toLabel());
            }

            restoreSelection(srcAliasCombo, prevSrc);
            restoreSelection(dstAliasCombo, prevDst);
        } finally {
            suppressAliasEvent = false;
        }
    }

    private void restoreSelection(JComboBox<String> combo, Object prev) {
        if (prev != null) {
            for (int i = 0; i < combo.getItemCount(); i++) {
                if (prev.equals(combo.getItemAt(i))) {
                    combo.setSelectedIndex(i);
                    return;
                }
            }
        }
        combo.setSelectedIndex(0);
    }

    private void applySelectedAlias(JComboBox<String> combo, JTextField hostField, JTextField userField) {
        Object selected = combo.getSelectedItem();
        if (selected == null || MANUAL_OPTION.equals(selected)) {
            return;
        }
        String label = selected.toString();
        for (ServerAlias srv : config.getServers()) {
            if (srv.toLabel().equals(label)) {
                hostField.setText(srv.getHost());
                if (!srv.getDefaultUser().isEmpty()) {
                    userField.setText(srv.getDefaultUser());
                }
                break;
            }
        }
    }

    private void logDriverStatus() {
        As400ConnectionFactory.DriverStatus status =
                As400ConnectionFactory.inspectDriver(config.getJt400Path(), baseDir);
        appendLog(status.isAvailable() ? "info" : "warn", "Driver JT400: " + status.getDescription());
    }

    private void logNullRulesStatus() {
        Map<String, String> rules = config.getNullDefaults();
        if (rules.isEmpty()) {
            return;
        }
        String state = config.isApplyNullDefaults() ? "activas" : "desactivadas";
        appendLog("info", "Reglas de reemplazo NULL cargadas (" + rules.size() + ", " + state + ").");
    }

    private void swapServers() {
        suppressAliasEvent = true;
        try {
            Object sAlias = srcAliasCombo.getSelectedItem();
            srcAliasCombo.setSelectedItem(dstAliasCombo.getSelectedItem());
            dstAliasCombo.setSelectedItem(sAlias);
        } finally {
            suppressAliasEvent = false;
        }

        String sHost = srcHostField.getText();
        srcHostField.setText(dstHostField.getText());
        dstHostField.setText(sHost);

        String sUser = srcUserField.getText();
        srcUserField.setText(dstUserField.getText());
        dstUserField.setText(sUser);

        char[] sPass = srcPassField.getPassword();
        char[] dPass = dstPassField.getPassword();
        srcPassField.setText(new String(dPass));
        dstPassField.setText(new String(sPass));
        java.util.Arrays.fill(sPass, '\0');
        java.util.Arrays.fill(dPass, '\0');

        String sStatus = srcStatusLabel.getText();
        Color sColor = srcStatusLabel.getForeground();
        srcStatusLabel.setText(dstStatusLabel.getText());
        srcStatusLabel.setForeground(dstStatusLabel.getForeground());
        dstStatusLabel.setText(sStatus);
        dstStatusLabel.setForeground(sColor);

        appendLog("info", "Servidores origen y destino intercambiados.");
    }

    private void openServerManager() {
        ServerManagerDialog dialog = new ServerManagerDialog(this, config.getServers());
        dialog.setVisible(true);
        List<ServerAlias> updated = dialog.getResult();
        if (updated != null) {
            config.setServers(updated);
            savePreferences(true);
            populateAliasCombos();
            appendLog("ok", "Alias de servidores actualizados en " + AppConfig.DEFAULT_CONFIG_FILE + ".");
        }
    }

    private void openNullDefaultsManager() {
        NullDefaultsDialog dialog = new NullDefaultsDialog(
                this,
                applyNullDefaultsCheck.isSelected(),
                config.getNullDefaults(),
                lastPreview
        );
        dialog.setVisible(true);
        if (dialog.isConfirmed()) {
            config.setApplyNullDefaults(dialog.isApplyEnabled());
            config.setNullDefaults(dialog.getResultRules());
            applyNullDefaultsCheck.setSelected(config.isApplyNullDefaults());
            updateNullRulesSummary();
            savePreferences(true);
            int count = config.getNullDefaults().size();
            String state = config.isApplyNullDefaults() ? "activas" : "desactivadas";
            appendLog("ok", "Reglas de reemplazo NULL guardadas en " + AppConfig.DEFAULT_CONFIG_FILE
                    + " (" + count + (count == 1 ? " regla, " : " reglas, ") + state + ").");
        }
    }

    private void savePreferences(boolean silent) {
        try {
            config.setBatchSize(SqlValidator.parseIntInRange(batchSizeField.getText(), "Lote", 1, 100000));
        } catch (IllegalArgumentException ignored) {
            config.setBatchSize(100);
            if (!silent) {
                appendLog("warn", "Valor de lote invalido; se guardo el valor por defecto (100).");
            }
        }
        config.setUseTransactions(useTxCheck.isSelected());
        config.setIncludeColumnNames(includeColsCheck.isSelected());
        config.setTrimStrings(trimStringsCheck.isSelected());
        config.setApplyNullDefaults(applyNullDefaultsCheck.isSelected());

        try {
            config.save(configPath);
            if (!silent) {
                appendLog("ok", "Preferencias guardadas en " + AppConfig.DEFAULT_CONFIG_FILE + " (sin contrasenas).");
            }
        } catch (IOException ex) {
            JOptionPane.showMessageDialog(
                    this,
                    "No se pudo guardar " + AppConfig.DEFAULT_CONFIG_FILE + ":\n" + ex.getMessage(),
                    "Error al guardar",
                    JOptionPane.ERROR_MESSAGE
            );
        }
    }

    private ServerCredentials buildCredentials(boolean isSource) {
        JComboBox<String> combo = isSource ? srcAliasCombo : dstAliasCombo;
        JTextField hostField = isSource ? srcHostField : dstHostField;
        JTextField userField = isSource ? srcUserField : dstUserField;
        JPasswordField passField = isSource ? srcPassField : dstPassField;

        String host = SqlValidator.validateHost(hostField.getText());
        String user = userField.getText().trim();
        if (user.isEmpty()) {
            throw new IllegalArgumentException(
                    "El usuario del servidor " + (isSource ? "origen" : "destino") + " es obligatorio."
            );
        }
        Object selected = combo.getSelectedItem();
        String alias = "";
        if (selected != null && !MANUAL_OPTION.equals(selected)) {
            String raw = selected.toString();
            int paren = raw.indexOf(" (");
            alias = paren > 0 ? raw.substring(0, paren) : raw;
        }
        return new ServerCredentials(alias, host, user, passField.getPassword());
    }

    private void setBusy(boolean isBusy, String statusText, boolean indeterminate, int maxProgress) {
        this.busy = isBusy;
        previewBtn.setEnabled(!isBusy);
        migrateBtn.setEnabled(!isBusy);
        srcTestBtn.setEnabled(!isBusy);
        dstTestBtn.setEnabled(!isBusy);
        applyNullDefaultsCheck.setEnabled(!isBusy);
        manageNullsBtn.setEnabled(!isBusy);
        exportExcelBtn.setEnabled(!isBusy && lastPreview != null && !lastPreview.getRows().isEmpty());
        cancelBtn.setEnabled(isBusy);
        statusBarLabel.setText(statusText);

        if (isBusy) {
            progressBar.setIndeterminate(indeterminate);
            if (!indeterminate) {
                progressBar.setMaximum(Math.max(1, maxProgress));
                progressBar.setValue(0);
                progressBar.setString("0%");
            } else {
                progressBar.setString(statusText);
            }
        } else {
            progressBar.setIndeterminate(false);
            progressBar.setString(statusText);
            if ("Listo".equals(statusText)) {
                progressBar.setValue(0);
            }
        }
    }

    private void startTestConnection(final boolean isSource) {
        if (busy) {
            return;
        }
        final ServerCredentials creds;
        try {
            creds = buildCredentials(isSource);
        } catch (IllegalArgumentException ex) {
            JOptionPane.showMessageDialog(this, ex.getMessage(), "Datos incompletos", JOptionPane.WARNING_MESSAGE);
            return;
        }

        final String jarPath = config.getJt400Path();
        final String extraParams = config.getExtraJdbcParams();
        final String roleName = isSource ? "Origen" : "Destino";
        final JLabel statusLbl = isSource ? srcStatusLabel : dstStatusLabel;
        statusLbl.setText("Probando...");
        statusLbl.setForeground(UiTheme.MUTED_TEXT);

        setBusy(true, "Probando conexion a " + roleName + " (" + creds.getHost() + ")...", true, 100);

        new SwingWorker<String, Void>() {
            @Override
            protected String doInBackground() throws Exception {
                try {
                    return As400ConnectionFactory.testConnection(creds, jarPath, extraParams, baseDir);
                } finally {
                    creds.clearPassword();
                }
            }

            @Override
            protected void done() {
                try {
                    String msg = get();
                    statusLbl.setText("OK");
                    statusLbl.setForeground(UiTheme.SUCCESS);
                    appendLog("ok", "[" + roleName + "] " + msg);
                    setBusy(false, "Listo", false, 100);
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                    setBusy(false, "Cancelado", false, 100);
                } catch (ExecutionException ex) {
                    Throwable cause = ex.getCause() != null ? ex.getCause() : ex;
                    statusLbl.setText("Error");
                    statusLbl.setForeground(UiTheme.ERROR);
                    appendLog("error", "[" + roleName + "] " + cause.getMessage());
                    setBusy(false, "Error de conexion", false, 100);
                    JOptionPane.showMessageDialog(
                            DesktopAppFrame.this,
                            cause.getMessage(),
                            "Error de conexion (" + roleName + ")",
                            JOptionPane.ERROR_MESSAGE
                    );
                }
            }
        }.execute();
    }

    private void startPreview() {
        if (busy) {
            return;
        }
        final ServerCredentials source;
        final String rawSql = sqlArea.getText();
        final int limit;
        try {
            source = buildCredentials(true);
            SqlValidator.normalizeAndValidateSelect(rawSql);
            limit = SqlValidator.parseIntInRange(previewLimitField.getText(), "Filas preview", 0, Integer.MAX_VALUE);
        } catch (IllegalArgumentException ex) {
            JOptionPane.showMessageDialog(this, ex.getMessage(), "Validacion", JOptionPane.WARNING_MESSAGE);
            return;
        }

        final String jarPath = config.getJt400Path();
        final String extraParams = config.getExtraJdbcParams();
        final boolean trimStrings = trimStringsCheck.isSelected();

        cancelFlag.set(false);
        String limitDesc = limit == 0 ? "todos los registros" : String.format("%,d filas", limit);
        setBusy(true, "Consultando vista previa (" + limitDesc + ")...", true, 100);

        new SwingWorker<PreviewResult, Void>() {
            @Override
            protected PreviewResult doInBackground() throws Exception {
                try {
                    return migrator.preview(source, rawSql, limit, jarPath, extraParams, trimStrings, baseDir, cancelFlag);
                } finally {
                    source.clearPassword();
                }
            }

            @Override
            protected void done() {
                try {
                    PreviewResult res = get();
                    if (cancelFlag.get()) {
                        appendLog("warn", "Vista previa cancelada por el usuario.");
                        setBusy(false, "Cancelado", false, 100);
                    } else {
                        renderPreview(res);
                        setBusy(false, "Vista previa cargada", false, 100);
                    }
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                    setBusy(false, "Cancelado", false, 100);
                } catch (ExecutionException ex) {
                    Throwable cause = ex.getCause() != null ? ex.getCause() : ex;
                    String msg = cause.getMessage();
                    if (cause instanceof SQLException) {
                        String hint = DataMigrator.getDiagnosticHint((SQLException) cause);
                        if (hint != null) {
                            msg = msg + "\n\n" + hint;
                        }
                    }
                    appendLog("error", "[Vista previa] " + cause.getMessage());
                    setBusy(false, "Error en vista previa", false, 100);
                    JOptionPane.showMessageDialog(
                            DesktopAppFrame.this, msg, "Error al consultar", JOptionPane.ERROR_MESSAGE
                    );
                }
            }
        }.execute();
    }

    private void startMigration() {
        if (busy) {
            return;
        }
        final ServerCredentials source;
        final ServerCredentials target;
        final MigrationOptions options;
        try {
            source = buildCredentials(true);
            target = buildCredentials(false);
            String query = SqlValidator.normalizeAndValidateSelect(sqlArea.getText());
            String table = SqlValidator.validateTargetTable(targetTableField.getText());
            int batchSize = SqlValidator.parseIntInRange(batchSizeField.getText(), "Lote", 1, 100000);
            int maxRows = SqlValidator.parseIntInRange(maxRowsField.getText(), "Max. registros", 0, Integer.MAX_VALUE);

            options = new MigrationOptions(
                    query,
                    table,
                    batchSize,
                    maxRows,
                    useTxCheck.isSelected(),
                    includeColsCheck.isSelected(),
                    trimStringsCheck.isSelected(),
                    config.getJt400Path(),
                    config.getExtraJdbcParams(),
                    applyNullDefaultsCheck.isSelected(),
                    config.getNullDefaults()
            );
        } catch (IllegalArgumentException ex) {
            JOptionPane.showMessageDialog(this, ex.getMessage(), "Validacion", JOptionPane.WARNING_MESSAGE);
            return;
        }

        String limitText = options.getMaxRows() == 0 ? "Todos" : String.format("%,d", options.getMaxRows());
        String txText = options.isUseTransactions() ? "ACTIVADAS (COMMIT / ROLLBACK)" : "DESACTIVADAS (autocommit)";
        String nullText;
        if (options.getNullDefaults().isEmpty()) {
            nullText = "Sin reglas configuradas";
        } else if (options.isApplyNullDefaults()) {
            nullText = "ACTIVADOS (" + options.getNullDefaults().size()
                    + (options.getNullDefaults().size() == 1 ? " regla)" : " reglas)");
        } else {
            nullText = "DESACTIVADOS (" + options.getNullDefaults().size()
                    + (options.getNullDefaults().size() == 1 ? " regla guardada)" : " reglas guardadas)");
        }

        String confirm = "Origen:  " + source.getDisplayName() + "\n"
                + "Destino: " + target.getDisplayName() + "\n"
                + "Tabla destino: " + options.getTargetTable() + "\n"
                + "Tamano de lote: " + String.format("%,d", options.getBatchSize()) + "\n"
                + "Limite de filas: " + limitText + "\n"
                + "Transacciones: " + txText + "\n"
                + "Columnas explicitas en INSERT: " + (options.isIncludeColumnNames() ? "Si" : "No") + "\n"
                + "Reemplazos NULL: " + nullText + "\n\n"
                + "Confirmas iniciar la transferencia?";

        if (JOptionPane.showConfirmDialog(this, confirm, "Confirmar migracion", JOptionPane.YES_NO_OPTION)
                != JOptionPane.YES_OPTION) {
            source.clearPassword();
            target.clearPassword();
            return;
        }

        cancelFlag.set(false);
        metricsLabel.setText("Leidos: 0  |  Insertados: 0  |  Lotes: 0  |  Tiempo: 0.00 s  |  Velocidad: 0.0 filas/s");
        bottomTabs.setSelectedIndex(0);
        setBusy(
                true,
                "Migrando " + source.getHost() + " -> " + target.getHost() + " (" + options.getTargetTable() + ")...",
                options.getMaxRows() == 0,
                options.getMaxRows()
        );

        new SwingWorker<MigrationStats, WorkerEvent>() {
            @Override
            protected MigrationStats doInBackground() throws Exception {
                try {
                    return migrator.migrate(source, target, options, baseDir, cancelFlag,
                            new DataMigrator.MigrationListener() {
                                @Override
                                public void onLog(String level, String message) {
                                    publish(WorkerEvent.log(level, message));
                                }

                                @Override
                                public void onProgress(MigrationStats stats, int maxRows) {
                                    publish(WorkerEvent.progress(stats, maxRows));
                                }
                            });
                } finally {
                    source.clearPassword();
                    target.clearPassword();
                }
            }

            @Override
            protected void process(List<WorkerEvent> chunks) {
                for (WorkerEvent event : chunks) {
                    if (event.isLog) {
                        appendLog(event.level, event.message);
                    } else {
                        MigrationStats stats = event.stats;
                        int max = event.maxRows;
                        updateMetrics(stats);
                        if (max > 0) {
                            int val = (int) Math.min(stats.getRowsInserted(), max);
                            progressBar.setValue(val);
                            int pct = (int) Math.min(100L, (stats.getRowsInserted() * 100L) / max);
                            progressBar.setString(pct + "% (" + String.format("%,d / %,d", stats.getRowsInserted(), max) + ")");
                        } else {
                            progressBar.setString(String.format("%,d insertados...", stats.getRowsInserted()));
                        }
                    }
                }
            }

            @Override
            protected void done() {
                try {
                    MigrationStats stats = get();
                    updateMetrics(stats);
                    if (stats.isCancelled()) {
                        setBusy(false, "Cancelado", false, 100);
                    } else {
                        setBusy(false, "Migracion completada", false, 100);
                        progressBar.setMaximum(100);
                        progressBar.setValue(100);
                        progressBar.setString("100% — Completado");
                        String summaryMsg = String.format(
                                "Registros leidos: %,d%nRegistros insertados: %,d%nLotes ejecutados: %,d%nTiempo total: %.2f s",
                                stats.getRowsRead(),
                                stats.getRowsInserted(),
                                stats.getBatchesExecuted(),
                                stats.getElapsedMillis() / 1000.0
                        );
                        if (stats.getNullsReplaced() > 0L) {
                            summaryMsg = summaryMsg + String.format("%nReemplazos NULL aplicados: %,d", stats.getNullsReplaced());
                        }
                        JOptionPane.showMessageDialog(
                                DesktopAppFrame.this,
                                summaryMsg,
                                "Migracion finalizada",
                                JOptionPane.INFORMATION_MESSAGE
                        );
                    }
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                    setBusy(false, "Cancelado", false, 100);
                } catch (ExecutionException ex) {
                    Throwable cause = ex.getCause() != null ? ex.getCause() : ex;
                    String displayMsg = cause.getMessage();
                    if (cause instanceof SQLException) {
                        SQLException sqlEx = (SQLException) cause;
                        appendLog("error", "Error SQL [codigo=" + sqlEx.getErrorCode()
                                + ", estado=" + sqlEx.getSQLState() + "]: " + sqlEx.getMessage());
                        String hint = DataMigrator.getDiagnosticHint(sqlEx);
                        if (hint != null) {
                            appendLog("warn", hint);
                            displayMsg = displayMsg + "\n\n" + hint;
                        }
                    } else {
                        appendLog("error", "Error durante la migracion: " + cause.getMessage());
                    }
                    setBusy(false, "Error en migracion", false, 100);
                    JOptionPane.showMessageDialog(
                            DesktopAppFrame.this, displayMsg, "Error en migracion", JOptionPane.ERROR_MESSAGE
                    );
                }
            }
        }.execute();
    }

    private void requestCancel() {
        if (!busy) {
            return;
        }
        cancelFlag.set(true);
        cancelBtn.setEnabled(false);
        statusBarLabel.setText("Cancelando al terminar el lote actual...");
        appendLog("warn", "Solicitud de cancelacion enviada. Esperando cierre del lote en curso...");
    }

    private void updateMetrics(MigrationStats stats) {
        String text = String.format(
                "Leidos: %,d  |  Insertados: %,d  |  Lotes: %,d  |  Tiempo: %.2f s  |  Velocidad: %,.1f filas/s",
                stats.getRowsRead(),
                stats.getRowsInserted(),
                stats.getBatchesExecuted(),
                stats.getElapsedMillis() / 1000.0,
                stats.getRowsPerSecond()
        );
        if (stats.getNullsReplaced() > 0L) {
            text = text + String.format("  |  NULL->Def: %,d", stats.getNullsReplaced());
        }
        metricsLabel.setText(text);
    }

    private void renderPreview(PreviewResult result) {
        lastPreview = result;
        List<String> headers = new ArrayList<String>();
        for (int i = 0; i < result.getColumns().size(); i++) {
            String col = result.getColumns().get(i);
            String type = result.getColumnTypes().get(i);
            headers.add(type != null && !type.isEmpty() && !"UNKNOWN".equals(type) ? col + " (" + type + ")" : col);
        }

        Object[][] data = result.getRows().toArray(new Object[result.getRows().size()][]);
        previewModel.setDataVector(data, headers.toArray());
        for (int i = 0; i < headers.size(); i++) {
            int width = Math.max(115, Math.min(260, headers.get(i).length() * 9));
            previewTable.getColumnModel().getColumn(i).setPreferredWidth(width);
        }

        String extra = result.isTruncated() ? " (hay mas registros)" : "";
        previewInfoLabel.setText(String.format(
                "%d filas mostradas%s  |  %d columnas  |  %.2f s",
                result.getRows().size(),
                extra,
                result.getColumns().size(),
                result.getElapsedMillis() / 1000.0
        ));
        exportExcelBtn.setEnabled(!result.getRows().isEmpty());
        bottomTabs.setSelectedIndex(1);
        appendLog("ok", String.format(
                "Vista previa cargada: %d filas, %d columnas (%.2f s).",
                result.getRows().size(),
                result.getColumns().size(),
                result.getElapsedMillis() / 1000.0
        ));
    }

    private void exportPreviewExcel() {
        if (busy || lastPreview == null || lastPreview.getRows().isEmpty()) {
            return;
        }
        JFileChooser chooser = new JFileChooser(baseDir.toFile());
        chooser.setDialogTitle("Exportar vista previa a Excel");
        chooser.setFileFilter(new FileNameExtensionFilter("Libro de Excel (*.xlsx)", "xlsx"));
        String stamp = new SimpleDateFormat("yyyyMMdd_HHmmss").format(new Date());
        chooser.setSelectedFile(new File(baseDir.toFile(), "vista_previa_as400_" + stamp + ".xlsx"));
        if (chooser.showSaveDialog(this) != JFileChooser.APPROVE_OPTION) {
            return;
        }
        File selected = chooser.getSelectedFile();
        final File targetFile = selected.getName().toLowerCase().endsWith(".xlsx")
                ? selected
                : new File(selected.getParentFile(), selected.getName() + ".xlsx");

        if (targetFile.exists()) {
            int overwrite = JOptionPane.showConfirmDialog(
                    this,
                    "El archivo ya existe:\n" + targetFile.getAbsolutePath() + "\nDeseas reemplazarlo?",
                    "Confirmar reemplazo",
                    JOptionPane.YES_NO_OPTION,
                    JOptionPane.WARNING_MESSAGE
            );
            if (overwrite != JOptionPane.YES_OPTION) {
                return;
            }
        }

        final PreviewResult snapshot = lastPreview;
        final long started = System.currentTimeMillis();
        setBusy(true, "Exportando vista previa a Excel...", true, 100);
        cancelBtn.setEnabled(false);

        new SwingWorker<Void, Void>() {
            @Override
            protected Void doInBackground() throws Exception {
                XlsxExporter.export(snapshot, targetFile.toPath(), "Vista previa");
                return null;
            }

            @Override
            protected void done() {
                try {
                    get();
                    double seconds = (System.currentTimeMillis() - started) / 1000.0;
                    appendLog("ok", String.format(
                            "Vista previa exportada a Excel (%d filas, %d columnas, %.2f s): %s",
                            snapshot.getRows().size(),
                            snapshot.getColumns().size(),
                            seconds,
                            targetFile.getAbsolutePath()
                    ));
                    setBusy(false, "Excel exportado", false, 100);
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                    setBusy(false, "Cancelado", false, 100);
                } catch (ExecutionException ex) {
                    Throwable cause = ex.getCause() != null ? ex.getCause() : ex;
                    appendLog("error", "[Exportar Excel] " + cause.getMessage());
                    setBusy(false, "Error al exportar Excel", false, 100);
                    JOptionPane.showMessageDialog(
                            DesktopAppFrame.this,
                            "Error al exportar Excel:\n" + cause.getMessage(),
                            "Error",
                            JOptionPane.ERROR_MESSAGE
                    );
                }
            }
        }.execute();
    }

    private void loadSqlFile() {
        JFileChooser chooser = new JFileChooser(baseDir.toFile());
        chooser.setDialogTitle("Cargar archivo SQL");
        chooser.setFileFilter(new FileNameExtensionFilter("Archivos SQL / Texto", "sql", "txt"));
        if (chooser.showOpenDialog(this) != JFileChooser.APPROVE_OPTION) {
            return;
        }
        File file = chooser.getSelectedFile();
        try {
            byte[] bytes = Files.readAllBytes(file.toPath());
            String text = decodeUtf8OrWindows1252(bytes);
            sqlArea.setText(text);
            sqlArea.setCaretPosition(0);
            appendLog("info", "Consulta cargada desde: " + file.getAbsolutePath());
        } catch (IOException ex) {
            JOptionPane.showMessageDialog(this, "Error al abrir el archivo:\n" + ex.getMessage(), "Error", JOptionPane.ERROR_MESSAGE);
        }
    }

    private String decodeUtf8OrWindows1252(byte[] bytes) {
        String utf8 = new String(bytes, StandardCharsets.UTF_8);
        if (utf8.indexOf('\uFFFD') >= 0) {
            return new String(bytes, Charset.forName("windows-1252"));
        }
        return utf8;
    }

    private void appendLog(String level, String message) {
        Color color;
        String prefix;
        if ("ok".equals(level)) {
            color = UiTheme.LOG_OK;
            prefix = "OK  ";
        } else if ("warn".equals(level)) {
            color = UiTheme.LOG_WARN;
            prefix = "WARN";
        } else if ("error".equals(level)) {
            color = UiTheme.LOG_ERR;
            prefix = "ERR ";
        } else {
            color = UiTheme.LOG_INFO;
            prefix = "INFO";
        }

        String line = "[" + timeFormat.format(new Date()) + "] [" + prefix + "] " + message + "\n";
        StyledDocument doc = logPane.getStyledDocument();
        SimpleAttributeSet attrs = new SimpleAttributeSet();
        StyleConstants.setForeground(attrs, color);
        try {
            doc.insertString(doc.getLength(), line, (AttributeSet) attrs);
            logPane.setCaretPosition(doc.getLength());
        } catch (BadLocationException ignored) {
            // No deberia ocurrir al insertar al final
        }
    }

    private void copyLogToClipboard() {
        String text = logPane.getText();
        Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(text), null);
        statusBarLabel.setText("Log copiado al portapapeles.");
    }

    private void saveLogToFile() {
        JFileChooser chooser = new JFileChooser(baseDir.toFile());
        chooser.setDialogTitle("Guardar log");
        chooser.setFileFilter(new FileNameExtensionFilter("Archivo Log (*.log)", "log", "txt"));
        if (chooser.showSaveDialog(this) != JFileChooser.APPROVE_OPTION) {
            return;
        }
        File file = chooser.getSelectedFile();
        if (!file.getName().toLowerCase().endsWith(".log") && !file.getName().toLowerCase().endsWith(".txt")) {
            file = new File(file.getParentFile(), file.getName() + ".log");
        }
        try (OutputStream os = Files.newOutputStream(file.toPath());
             OutputStreamWriter osw = new OutputStreamWriter(os, StandardCharsets.UTF_8);
             BufferedWriter writer = new BufferedWriter(osw)) {
            writer.write(logPane.getText());
            statusBarLabel.setText("Log guardado en " + file.getAbsolutePath());
        } catch (IOException ex) {
            JOptionPane.showMessageDialog(this, "Error al guardar log:\n" + ex.getMessage(), "Error", JOptionPane.ERROR_MESSAGE);
        }
    }

    private void handleWindowClose() {
        if (busy) {
            int choice = JOptionPane.showConfirmDialog(
                    this,
                    "Hay una operacion en ejecucion. Deseas cancelarla y cerrar la aplicacion?",
                    "Operacion en curso",
                    JOptionPane.YES_NO_OPTION,
                    JOptionPane.WARNING_MESSAGE
            );
            if (choice != JOptionPane.YES_OPTION) {
                return;
            }
            cancelFlag.set(true);
        }
        dispose();
        System.exit(0);
    }

    private void adjustInitialDivider() {
        if (mainSplit == null) {
            return;
        }
        int totalHeight = mainSplit.getHeight();
        if (totalHeight <= 0) {
            return;
        }
        int preferredTop = configPanel.getPreferredSize().height + 2;
        int minTop = 180;
        int minBottom = 250;
        int maxTop = Math.max(minTop, totalHeight - mainSplit.getDividerSize() - minBottom);
        mainSplit.setDividerLocation(Math.max(minTop, Math.min(preferredTop, maxTop)));
    }

    private void ensureBottomVisible() {
        if (mainSplit == null) {
            return;
        }
        int totalHeight = mainSplit.getHeight();
        if (totalHeight <= 0) {
            return;
        }
        int minTop = 180;
        int minBottom = 240;
        int maxTop = Math.max(minTop, totalHeight - mainSplit.getDividerSize() - minBottom);
        if (mainSplit.getDividerLocation() > maxTop) {
            mainSplit.setDividerLocation(maxTop);
        }
    }

    private void checkForUpdatesInBackground() {
        new SwingWorker<UpdateChecker.UpdateInfo, Void>() {
            @Override
            protected UpdateChecker.UpdateInfo doInBackground() throws Exception {
                return UpdateChecker.checkForUpdates(currentVersion);
            }

            @Override
            protected void done() {
                try {
                    UpdateChecker.UpdateInfo info = get();
                    if (info.isUpdateAvailable()) {
                        appendLog("warn", "Nueva version disponible: v" + info.getLatestVersion()
                                + " (actual: v" + info.getCurrentVersion() + ").");
                        showUpdateDialog(info);
                    } else {
                        appendLog("info", "Version verificada: v" + info.getCurrentVersion() + " (al dia).");
                    }
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                } catch (ExecutionException ex) {
                    Throwable cause = ex.getCause() != null ? ex.getCause() : ex;
                    appendLog("info", "No se pudo verificar actualizaciones en GitHub: " + cause.getMessage());
                }
            }
        }.execute();
    }

    private void showUpdateDialog(UpdateChecker.UpdateInfo info) {
        String message = "Hay una nueva version disponible de AS400 Data Migrator.\n\n"
                + "Version actual:  v" + info.getCurrentVersion() + "\n"
                + "Nueva version:   v" + info.getLatestVersion() + "\n\n"
                + "Deseas abrir el repositorio en GitHub para obtener la actualizacion?";

        Object[] options = { "Ir al repositorio", "Mas tarde" };
        int choice = JOptionPane.showOptionDialog(
                this,
                message,
                "Actualizacion disponible",
                JOptionPane.YES_NO_OPTION,
                JOptionPane.INFORMATION_MESSAGE,
                null,
                options,
                options[0]
        );

        if (choice == 0) {
            openUrlInBrowser(info.getRepoUrl());
        }
    }

    private void openUrlInBrowser(String url) {
        try {
            if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)) {
                Desktop.getDesktop().browse(new URI(url));
                return;
            }
        } catch (Exception ex) {
            appendLog("warn", "No se pudo abrir el navegador automaticamente: " + ex.getMessage());
        }

        // Respaldo si el entorno no permite abrir el navegador (ej. algunas sesiones Linux)
        Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(url), null);
        JOptionPane.showMessageDialog(
                this,
                "No se pudo abrir el navegador automaticamente.\nSe copio la direccion al portapapeles:\n" + url,
                "Abrir repositorio",
                JOptionPane.INFORMATION_MESSAGE
        );
    }

    private static class ScrollablePanel extends JPanel implements Scrollable {
        ScrollablePanel(LayoutManager layout) {
            super(layout);
        }

        @Override
        public Dimension getPreferredScrollableViewportSize() {
            return getPreferredSize();
        }

        @Override
        public int getScrollableUnitIncrement(Rectangle visibleRect, int orientation, int direction) {
            return 16;
        }

        @Override
        public int getScrollableBlockIncrement(Rectangle visibleRect, int orientation, int direction) {
            return Math.max(48, visibleRect.height - 24);
        }

        @Override
        public boolean getScrollableTracksViewportWidth() {
            return true;
        }

        @Override
        public boolean getScrollableTracksViewportHeight() {
            if (getParent() instanceof JViewport) {
                return getParent().getHeight() > getPreferredSize().height;
            }
            return false;
        }
    }

    private static class WorkerEvent {
        final boolean isLog;
        final String level;
        final String message;
        final MigrationStats stats;
        final int maxRows;

        private WorkerEvent(boolean isLog, String level, String message, MigrationStats stats, int maxRows) {
            this.isLog = isLog;
            this.level = level;
            this.message = message;
            this.stats = stats;
            this.maxRows = maxRows;
        }

        static WorkerEvent log(String level, String message) {
            return new WorkerEvent(true, level, message, null, 0);
        }

        static WorkerEvent progress(MigrationStats stats, int maxRows) {
            return new WorkerEvent(false, null, null, stats, maxRows);
        }
    }

    private static class NullAwareCellRenderer extends DefaultTableCellRenderer {
        private final Font italicFont = UiTheme.FONT_MONO.deriveFont(Font.ITALIC);

        @Override
        public Component getTableCellRendererComponent(
                JTable table, Object value, boolean isSelected, boolean hasFocus, int row, int column) {
            if (value == null) {
                super.getTableCellRendererComponent(table, "<NULL>", isSelected, hasFocus, row, column);
                setFont(italicFont);
                if (!isSelected) {
                    setForeground(UiTheme.MUTED_TEXT);
                }
            } else {
                super.getTableCellRendererComponent(table, value, isSelected, hasFocus, row, column);
                setFont(UiTheme.FONT_MONO);
                if (!isSelected) {
                    setForeground(UiTheme.TEXT_COLOR);
                }
            }
            return this;
        }
    }
}
