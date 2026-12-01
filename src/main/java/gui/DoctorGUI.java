package gui;

import logic.DoctorLogic;
import processing.SignalProcessor;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.border.LineBorder;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;
/**
 * Swing-based clinical dashboard for attending physicians on the NeuroMonitor
 * epilepsy telemedicine platform.
 * <p>
 * Displays patient symptom journals and recorded telemetry sessions, polls the
 * hospital server for real-time seizure emergency alerts, renders ECG and
 * accelerometer (SVM) waveforms, and supports clinical annotations and PDF export.
 */
public class DoctorGUI extends JFrame {

    // -------------------- LÓGICA --------------------

    private final DoctorLogic logic = new DoctorLogic();

    private String lastAnalyzedSessionId;
    private String lastAnalyzedPatientId;
    private String lastReportText = "";

    // -------------------- COLORES --------------------

    private static final Color PRIMARY_BLUE = new Color(25, 75, 145);
    private static final Color ACCENT_BLUE = new Color(37, 99, 235);
    private static final Color BG_LIGHT = new Color(243, 246, 251);
    private static final Color BORDER_GRAY = new Color(215, 222, 232);

    private static final Color INFO_BLUE_BG = new Color(239, 246, 255);
    private static final Color INFO_BLUE_BORDER = new Color(147, 197, 253);

    private static final Color RISK_LOW_BG = new Color(220, 252, 231);
    private static final Color RISK_LOW_FG = new Color(21, 128, 61);

    private static final Color RISK_MOD_BG = new Color(254, 243, 199);
    private static final Color RISK_MOD_FG = new Color(180, 83, 9);

    private static final Color RISK_HIGH_BG = new Color(254, 226, 226);
    private static final Color RISK_HIGH_FG = new Color(185, 28, 28);

    // -------------------- COMPONENTES --------------------

    private JTextField patientIdField;
    private JLabel statusLabel;

    private JPanel emergencyDispatchCard;
    private JLabel emergencyHeadlineLabel;
    private JLabel emergencyDetailsLabel;
    private JButton acknowledgeAlertButton;

    private boolean hasActiveEmergency = false;
    private final AtomicBoolean pollingInProgress = new AtomicBoolean(false);
    private Timer emergencyPollingTimer;

    private DefaultTableModel journalTableModel;
    private JTable journalTable;

    private DefaultTableModel sessionsTableModel;
    private JTable sessionsTable;

    private JPanel riskBannerPanel;
    private JLabel riskStatusIconLabel;
    private JLabel riskStatusTextLabel;

    private JTextArea reportTextArea;
    private JScrollPane reportScroll;

    private JButton analyzeSessionButton;
    private JButton addAnnotationButton;
    private JButton exportReportButton;

    private SignalChartPanel chartPanel;

    // -------------------- CONSTRUCTOR --------------------
    /**
     * Initializes the doctor clinical dashboard window, builds all Swing UI
     * components, and starts the background emergency alert polling timer.
     */
    public DoctorGUI() {
        super("NeuroMonitor - Clinical Epilepsy Dashboard");

        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        setSize(1250, 850);
        setMinimumSize(new Dimension(920, 680));
        setLocationRelativeTo(null);

        initComponents();
        startEmergencyMonitor();
    }

    // -------------------- CONSTRUCCIÓN DE LA INTERFAZ --------------------

    private void initComponents() {

        JPanel rootPanel = new JPanel(new BorderLayout());
        rootPanel.setBackground(BG_LIGHT);

        // HEADER

        JPanel headerPanel = new JPanel(new BorderLayout());
        headerPanel.setBackground(PRIMARY_BLUE);
        headerPanel.setBorder(new EmptyBorder(18, 20, 18, 20));

        JLabel titleLabel = new JLabel(
                "NeuroMonitor | Doctor Clinical Dashboard");

        titleLabel.setForeground(Color.WHITE);
        titleLabel.setFont(new Font("SansSerif", Font.BOLD, 20));

        JLabel subtitleLabel = new JLabel(
                "Remote Epilepsy Telemonitoring & Live Emergency Dispatch Monitor");

        subtitleLabel.setForeground(new Color(200, 220, 255));
        subtitleLabel.setFont(new Font("SansSerif", Font.PLAIN, 12));

        JPanel titleBox = new JPanel(new GridLayout(2, 1, 0, 3));
        titleBox.setOpaque(false);
        titleBox.add(titleLabel);
        titleBox.add(subtitleLabel);

        headerPanel.add(titleBox, BorderLayout.WEST);
        rootPanel.add(headerPanel, BorderLayout.NORTH);

        // CONTENIDO PRINCIPAL

        JPanel contentPanel = new JPanel(new BorderLayout(10, 10));
        contentPanel.setBackground(BG_LIGHT);
        contentPanel.setBorder(new EmptyBorder(12, 16, 14, 16));

        JPanel topStack = new JPanel(new BorderLayout(0, 8));
        topStack.setOpaque(false);

        // BÚSQUEDA DE PACIENTE

        JPanel topCard = createCardPanel(new BorderLayout(10, 0));
        topCard.setBorder(new EmptyBorder(10, 14, 10, 14));

        JPanel searchPanel = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 0));
        searchPanel.setOpaque(false);

        JLabel idLabel = new JLabel("Patient ID (Number):");
        idLabel.setFont(new Font("SansSerif", Font.BOLD, 13));
        idLabel.setForeground(PRIMARY_BLUE);

        patientIdField = new JTextField("01", 8);
        patientIdField.setPreferredSize(new Dimension(110, 32));

        JButton loadButton = createStyledButton(
                "Load Patient Records", ACCENT_BLUE);

        loadButton.addActionListener(e -> loadPatientData(true));

        searchPanel.add(idLabel);
        searchPanel.add(patientIdField);
        searchPanel.add(loadButton);

        statusLabel = new JLabel("Ready");
        statusLabel.setFont(new Font("SansSerif", Font.ITALIC, 12));

        topCard.add(searchPanel, BorderLayout.WEST);
        topCard.add(statusLabel, BorderLayout.EAST);

        // ALERTAS

        emergencyDispatchCard = new JPanel(new BorderLayout(12, 0));
        emergencyDispatchCard.setBackground(INFO_BLUE_BG);
        emergencyDispatchCard.setBorder(new LineBorder(INFO_BLUE_BORDER, 1, true));

        JPanel emergencyText = new JPanel(new GridLayout(2, 1, 0, 3));
        emergencyText.setOpaque(false);

        emergencyHeadlineLabel = new JLabel(
                "CLINICAL TELEMETRY MONITOR | System Ready");

        emergencyHeadlineLabel.setFont(
                new Font("SansSerif", Font.BOLD, 13));
        emergencyHeadlineLabel.setForeground(PRIMARY_BLUE);

        emergencyDetailsLabel = new JLabel(
                "Listening for real-time emergency dispatches...");

        emergencyDetailsLabel.setFont(
                new Font("SansSerif", Font.PLAIN, 12));

        emergencyText.add(emergencyHeadlineLabel);
        emergencyText.add(emergencyDetailsLabel);

        acknowledgeAlertButton = createStyledButton(
                "Acknowledge Alert", RISK_HIGH_FG);

        acknowledgeAlertButton.setVisible(false);
        acknowledgeAlertButton.addActionListener(
                e -> clearEmergencyBanner());

        emergencyDispatchCard.add(emergencyText, BorderLayout.CENTER);
        emergencyDispatchCard.add(
                acknowledgeAlertButton, BorderLayout.EAST);

        topStack.add(topCard, BorderLayout.NORTH);
        topStack.add(emergencyDispatchCard, BorderLayout.SOUTH);

        contentPanel.add(topStack, BorderLayout.NORTH);

        // TABLAS Y ANÁLISIS

        JSplitPane mainSplit = new JSplitPane(
                JSplitPane.VERTICAL_SPLIT);

        mainSplit.setResizeWeight(0.42);

        JSplitPane tablesSplit = new JSplitPane(
                JSplitPane.VERTICAL_SPLIT);

        tablesSplit.setResizeWeight(0.50);

        // TABLA DE DIARIOS

        JPanel journalsCard = createSectionCard(
                "Patient Daily Symptoms & Clinical Journal");

        String[] journalColumns = {
                "Date", "Aura", "Sleep (h)", "Stress (1-5)", "Patient Notes"
        };

        journalTableModel = new DefaultTableModel(journalColumns, 0) {
            @Override
            public boolean isCellEditable(int row, int column) {
                return false;
            }
        };

        journalTable = new JTable(journalTableModel);
        styleTable(journalTable, true);

        journalsCard.add(
                new JScrollPane(journalTable), BorderLayout.CENTER);

        tablesSplit.setTopComponent(journalsCard);

        // TABLA DE SESIONES

        JPanel sessionsCard = createSectionCard(
                "Recorded Telemetry Sessions (ECG + ACC)");

        String[] sessionColumns = {
                "Session ID", "Start Time", "End Time"
        };

        sessionsTableModel = new DefaultTableModel(sessionColumns, 0) {
            @Override
            public boolean isCellEditable(int row, int column) {
                return false;
            }
        };

        sessionsTable = new JTable(sessionsTableModel);
        styleTable(sessionsTable, false);

        sessionsCard.add(
                new JScrollPane(sessionsTable), BorderLayout.CENTER);

        tablesSplit.setBottomComponent(sessionsCard);

        mainSplit.setTopComponent(tablesSplit);

        // PANEL DE ANÁLISIS

        JPanel bottomCard = createSectionCard(
                "Clinical Analysis, Doctor Annotations & Biosignal Viewer");

        JPanel actionBar = new JPanel(
                new FlowLayout(FlowLayout.LEFT, 10, 2));

        actionBar.setOpaque(false);

        analyzeSessionButton = createStyledButton(
                "Analyze Selected Session", new Color(16, 130, 85));

        analyzeSessionButton.addActionListener(
                e -> analyzeSelectedSession());

        addAnnotationButton = createStyledButton(
                "Add Clinical Annotation", ACCENT_BLUE);

        addAnnotationButton.addActionListener(
                e -> onAddClinicalAnnotationClicked());

        exportReportButton = createStyledButton(
                "Export Clinical Report (.pdf)", PRIMARY_BLUE);

        exportReportButton.setEnabled(false);
        exportReportButton.addActionListener(
                e -> exportClinicalReport());

        actionBar.add(analyzeSessionButton);
        actionBar.add(addAnnotationButton);
        actionBar.add(exportReportButton);

        bottomCard.add(actionBar, BorderLayout.NORTH);

        JSplitPane analysisSplit = new JSplitPane(
                JSplitPane.HORIZONTAL_SPLIT);

        analysisSplit.setResizeWeight(0.38);

        JPanel reportContainer = new JPanel(new BorderLayout(0, 6));
        reportContainer.setOpaque(false);

        riskBannerPanel = new JPanel(new BorderLayout(8, 0));
        riskBannerPanel.setBackground(INFO_BLUE_BG);
        riskBannerPanel.setBorder(
                new LineBorder(INFO_BLUE_BORDER, 1, true));

        riskStatusIconLabel = new JLabel("●");
        riskStatusIconLabel.setFont(
                new Font("SansSerif", Font.BOLD, 16));
        riskStatusIconLabel.setForeground(ACCENT_BLUE);

        riskStatusTextLabel = new JLabel(
                "AWAITING SESSION ANALYSIS");

        riskStatusTextLabel.setFont(
                new Font("SansSerif", Font.BOLD, 12));
        riskStatusTextLabel.setForeground(PRIMARY_BLUE);

        riskBannerPanel.add(
                riskStatusIconLabel, BorderLayout.WEST);
        riskBannerPanel.add(
                riskStatusTextLabel, BorderLayout.CENTER);

        reportTextArea = new JTextArea();
        reportTextArea.setEditable(false);
        reportTextArea.setFont(
                new Font("Monospaced", Font.PLAIN, 12));

        reportTextArea.setText(
                "Select a session and click 'Analyze Selected Session'.");

        reportScroll = new JScrollPane(reportTextArea);
        reportScroll.setBorder(new LineBorder(BORDER_GRAY));

        reportContainer.add(riskBannerPanel, BorderLayout.NORTH);
        reportContainer.add(reportScroll, BorderLayout.CENTER);

        analysisSplit.setLeftComponent(reportContainer);

        chartPanel = new SignalChartPanel();
        analysisSplit.setRightComponent(chartPanel);

        bottomCard.add(analysisSplit, BorderLayout.CENTER);

        mainSplit.setBottomComponent(bottomCard);

        contentPanel.add(mainSplit, BorderLayout.CENTER);

        rootPanel.add(contentPanel, BorderLayout.CENTER);

        setContentPane(rootPanel);
    }

    // -------------------- CARGA DE PACIENTES --------------------

    private void loadPatientData(boolean showNotice) {
        final String patientId;
        try {
            patientId = logic.validatePatientId(patientIdField.getText());
        } catch (IllegalArgumentException ex) {
            showNotice("INVALID PATIENT ID", ex.getMessage(), true);
            return;
        }

        journalTableModel.setRowCount(0);
        sessionsTableModel.setRowCount(0);
        chartPanel.clearData();
        resetRiskBanner();
        exportReportButton.setEnabled(false);
        lastAnalyzedSessionId = null;
        lastAnalyzedPatientId = null;
        lastReportText = "";
        statusLabel.setText("Loading " + patientId + "...");

        new SwingWorker<DoctorLogic.PatientData, Void>() {
            @Override
            protected DoctorLogic.PatientData doInBackground() throws Exception {
                return logic.loadPatientData(patientId);
            }

            @Override
            protected void done() {
                try {
                    DoctorLogic.PatientData data = get();
                    for (String[] row : data.journals) {
                        journalTableModel.addRow(row);
                    }
                    for (String[] row : data.sessions) {
                        sessionsTableModel.addRow(row);
                    }

                    int journalCount = data.journals.size();
                    int sessionCount = data.sessions.size();

                    if (journalCount == 0 && sessionCount == 0) {
                        statusLabel.setText("Patient not found: " + patientId);
                        reportTextArea.setText("Patient ID '" + patientId + "' does not exist in the hospital database.");
                        if (showNotice) {
                            showNotice("PATIENT RECORD NOT FOUND", "No journals or telemetry sessions were found.", true);
                        }
                    } else {
                        statusLabel.setText("Loaded " + journalCount + " journals, " + sessionCount + " sessions for " + patientId);
                        reportTextArea.setText("Data loaded for " + patientId + ". Select a session to analyze.");
                        if (showNotice) {
                            showNotice("PATIENT RECORDS LOADED",
                                    "Retrieved " + journalCount + " journals and " + sessionCount + " sessions.", false);
                        }
                    }
                } catch (Exception ex) {
                    statusLabel.setText("Connection error");
                    if (showNotice) {
                        Throwable cause = (ex.getCause() != null) ? ex.getCause() : ex;
                        showNotice("SERVER CONNECTION ERROR", "Unable to retrieve patient records: " + cause.getMessage(), true);
                    }
                }
            }
        }.execute();
    }

    // -------------------- ANÁLISIS DE SESIONES --------------------

    private void analyzeSelectedSession() {
        int selectedRow = sessionsTable.getSelectedRow();
        if (selectedRow == -1) {
            showNotice("NO SESSION SELECTED", "Select a telemetry session before analyzing.", true);
            return;
        }

        final String patientId;
        try {
            patientId = logic.validatePatientId(patientIdField.getText());
        } catch (IllegalArgumentException ex) {
            showNotice("INVALID PATIENT ID", ex.getMessage(), true);
            return;
        }

        final String sessionId = (String) sessionsTableModel.getValueAt(selectedRow, 0);
        analyzeSessionButton.setEnabled(false);
        statusLabel.setText("Analyzing " + sessionId + "...");

        new SwingWorker<DoctorLogic.SessionAnalysis, Void>() {
            @Override
            protected DoctorLogic.SessionAnalysis doInBackground() throws Exception {
                return logic.analyzeSession(patientId, sessionId);
            }

            @Override
            protected void done() {
                analyzeSessionButton.setEnabled(true);
                try {
                    DoctorLogic.SessionAnalysis analysis = get();
                    if (analysis == null) {
                        chartPanel.clearData();
                        resetRiskBanner();
                        exportReportButton.setEnabled(false);
                        lastAnalyzedSessionId = null;
                        lastAnalyzedPatientId = null;
                        reportTextArea.setText("Session ID: " + sessionId + "\nNo biosignal records found.");
                        return;
                    }

                    lastReportText = analysis.getReportText();
                    reportTextArea.setText(lastReportText);
                    chartPanel.setSessionContext(patientId, sessionId, analysis.samples);
                    updateRiskBanner(analysis.report.riskLevel);
                    lastAnalyzedSessionId = sessionId;
                    lastAnalyzedPatientId = patientId;
                    exportReportButton.setEnabled(true);
                    statusLabel.setText("Analyzed " + sessionId);

                    showNotice("SESSION ANALYSIS COMPLETE",
                            String.format(Locale.US, "Classification: %s | Estimated HR: %.1f BPM | Movement StdDev: %.3f g",
                                    analysis.report.riskLevel, analysis.report.estimatedBpm, analysis.report.stdDevSvm),
                            "HIGH".equalsIgnoreCase(analysis.report.riskLevel));
                } catch (Exception ex) {
                    Throwable cause = (ex.getCause() != null) ? ex.getCause() : ex;
                    showNotice("SESSION ANALYSIS ERROR", "Unable to analyze session: " + cause.getMessage(), true);
                }
            }
        }.execute();
    }

    // -------------------- ANOTACIONES CLÍNICAS --------------------

    private void onAddClinicalAnnotationClicked() {
        int selectedRow = sessionsTable.getSelectedRow();
        if (selectedRow == -1) {
            showNotice(
                    "NO SESSION SELECTED",
                    "Select a telemetry session before adding an annotation.",
                    true);
            return;
        }

        final String patientId;
        try {
            patientId = logic.validatePatientId(patientIdField.getText());
        } catch (IllegalArgumentException ex) {
            showNotice("INVALID PATIENT ID", ex.getMessage(), true);
            return;
        }

        final String sessionId = (String) sessionsTableModel.getValueAt(selectedRow, 0);

        JTextField noteInput = new JTextField(28);

        JPanel inputPanel = new JPanel(new BorderLayout(0, 6));
        inputPanel.add(
                new JLabel("Clinical Observation for "
                        + patientId + " (" + sessionId + "):"),
                BorderLayout.NORTH);
        inputPanel.add(noteInput, BorderLayout.CENTER);

        int option = JOptionPane.showConfirmDialog(
                this,
                inputPanel,
                "NeuroMonitor - Add Clinical Annotation",
                JOptionPane.OK_CANCEL_OPTION,
                JOptionPane.PLAIN_MESSAGE);

        if (option != JOptionPane.OK_OPTION) {
            return;
        }

        final String comment = noteInput.getText().trim();
        if (comment.isEmpty()) {
            return;
        }

        addAnnotationButton.setEnabled(false);
        new SwingWorker<Void, Void>() {
            @Override
            protected Void doInBackground() throws Exception {
                logic.addClinicalAnnotation(patientId, sessionId, comment);
                return null;
            }

            @Override
            protected void done() {
                addAnnotationButton.setEnabled(true);
                try {
                    get();
                    statusLabel.setText("Clinical annotation saved for " + sessionId);
                    showNotice("CLINICAL ANNOTATION SAVED", "The observation was recorded successfully.", false);
                    analyzeSelectedSession();
                } catch (Exception ex) {
                    Throwable cause = (ex.getCause() != null) ? ex.getCause() : ex;
                    showNotice("ANNOTATION NOT SAVED", "Unable to save annotation: " + cause.getMessage(), true);
                }
            }
        }.execute();
    }

    // -------------------- EXPORTACIÓN PDF --------------------

    private void exportClinicalReport() {

        if (lastAnalyzedSessionId == null
                || lastReportText.isEmpty()) {
            return;
        }

        String patientId = lastAnalyzedPatientId;

        int approval = JOptionPane.showConfirmDialog(
                this,
                "Authorize export of the clinical report for "
                        + patientId + "?\nSession: "
                        + lastAnalyzedSessionId,
                "Confirm Clinical Report",
                JOptionPane.YES_NO_OPTION);

        if (approval != JOptionPane.YES_OPTION) {
            return;
        }

        JFileChooser chooser = new JFileChooser();

        chooser.setDialogTitle("Save Official Clinical Report");

        chooser.setSelectedFile(new File(
                "ClinicalReport_" + patientId + "_"
                        + lastAnalyzedSessionId + ".pdf"));

        if (chooser.showSaveDialog(this)
                != JFileChooser.APPROVE_OPTION) {
            return;
        }

        try {
            logic.exportClinicalReport(
                    chooser.getSelectedFile(),
                    patientId,
                    riskStatusTextLabel.getText(),
                    lastReportText);

            showNotice(
                    "CLINICAL REPORT EXPORTED",
                    "The PDF report was saved successfully.",
                    false);

        } catch (Exception ex) {
            showNotice(
                    "PDF EXPORT ERROR",
                    "Unable to generate report: " + ex.getMessage(),
                    true);
        }
    }

    // -------------------- MONITORIZACIÓN DE EMERGENCIAS --------------------

    private void startEmergencyMonitor() {

        emergencyPollingTimer = new Timer(
                2000, e -> checkIncomingEmergencies());

        emergencyPollingTimer.start();
    }

    private void checkIncomingEmergencies() {
        if (hasActiveEmergency || !pollingInProgress.compareAndSet(false, true)) {
            return;
        }

        new SwingWorker<DoctorLogic.EmergencyAlert, Void>() {
            @Override
            protected DoctorLogic.EmergencyAlert doInBackground() throws Exception {
                return logic.pollEmergency();
            }

            @Override
            protected void done() {
                try {
                    DoctorLogic.EmergencyAlert alert = get();
                    if (alert == null) {
                        return;
                    }
                    hasActiveEmergency = true;
                    Toolkit.getDefaultToolkit().beep();

                    if (alert.patientId.startsWith("PATIENT_")) {
                        patientIdField.setText(alert.patientId.substring("PATIENT_".length()));
                    }

                    emergencyDispatchCard.setBackground(RISK_HIGH_BG);
                    emergencyDispatchCard.setBorder(new LineBorder(RISK_HIGH_FG, 2, true));
                    emergencyHeadlineLabel.setForeground(RISK_HIGH_FG);
                    emergencyHeadlineLabel.setText(
                            "CRITICAL SEIZURE DISPATCH | Patient: " + alert.patientId + " | Time: " + alert.alertTime);
                    emergencyDetailsLabel.setText(String.format(
                            Locale.US,
                            "Session: %s | Heart Rate: %.1f BPM | Movement StdDev: %.3f g — Immediate clinical review required!",
                            alert.sessionId, alert.bpm, alert.svm));
                    acknowledgeAlertButton.setVisible(true);

                    loadPatientData(false);
                    updateRiskBanner("HIGH");
                } catch (Exception ignored) {
                    // Servidor no disponible aún: seguimos monitorizando sin congelar la GUI
                } finally {
                    pollingInProgress.set(false);
                }
            }
        }.execute();
    }

    private void clearEmergencyBanner() {

        hasActiveEmergency = false;

        emergencyDispatchCard.setBackground(INFO_BLUE_BG);
        emergencyDispatchCard.setBorder(
                new LineBorder(INFO_BLUE_BORDER, 1, true));

        emergencyHeadlineLabel.setForeground(PRIMARY_BLUE);

        emergencyHeadlineLabel.setText(
                "CLINICAL TELEMETRY MONITOR | Alert Acknowledged");

        emergencyDetailsLabel.setText(
                "Listening for real-time emergency dispatches...");

        acknowledgeAlertButton.setVisible(false);
    }

    // -------------------- NOTIFICACIONES --------------------

    private void showNotice(String headline,
                            String details,
                            boolean warning) {

        if (hasActiveEmergency) {
            return;
        }

        if (warning) {
            emergencyDispatchCard.setBackground(RISK_MOD_BG);
            emergencyDispatchCard.setBorder(
                    new LineBorder(RISK_MOD_FG, 1, true));

            emergencyHeadlineLabel.setForeground(RISK_MOD_FG);

        } else {
            emergencyDispatchCard.setBackground(INFO_BLUE_BG);
            emergencyDispatchCard.setBorder(
                    new LineBorder(ACCENT_BLUE, 1, true));

            emergencyHeadlineLabel.setForeground(PRIMARY_BLUE);
        }

        emergencyHeadlineLabel.setText(headline);
        emergencyDetailsLabel.setText(details);
    }

    // -------------------- INDICADOR DE RIESGO --------------------

    private void resetRiskBanner() {

        riskBannerPanel.setBackground(INFO_BLUE_BG);
        riskBannerPanel.setBorder(
                new LineBorder(INFO_BLUE_BORDER, 1, true));

        riskStatusIconLabel.setForeground(ACCENT_BLUE);
        riskStatusTextLabel.setForeground(PRIMARY_BLUE);

        riskStatusTextLabel.setText("AWAITING SESSION ANALYSIS");

        reportScroll.setBorder(new LineBorder(BORDER_GRAY));
    }

    private void updateRiskBanner(String riskLevel) {

        if ("HIGH".equalsIgnoreCase(riskLevel)) {

            riskBannerPanel.setBackground(RISK_HIGH_BG);
            riskBannerPanel.setBorder(
                    new LineBorder(RISK_HIGH_FG, 2, true));

            riskStatusIconLabel.setForeground(RISK_HIGH_FG);
            riskStatusTextLabel.setForeground(RISK_HIGH_FG);

            riskStatusTextLabel.setText(
                    "HIGH RISK - CRITICAL SEIZURE ALERT");

            reportScroll.setBorder(
                    new LineBorder(RISK_HIGH_FG, 2));

        } else if ("MODERATE".equalsIgnoreCase(riskLevel)) {

            riskBannerPanel.setBackground(RISK_MOD_BG);
            riskBannerPanel.setBorder(
                    new LineBorder(RISK_MOD_FG, 2, true));

            riskStatusIconLabel.setForeground(RISK_MOD_FG);
            riskStatusTextLabel.setForeground(RISK_MOD_FG);

            riskStatusTextLabel.setText(
                    "MODERATE RISK - ABNORMAL ACTIVITY DETECTED");

            reportScroll.setBorder(
                    new LineBorder(RISK_MOD_FG, 1));

        } else {

            riskBannerPanel.setBackground(RISK_LOW_BG);
            riskBannerPanel.setBorder(
                    new LineBorder(RISK_LOW_FG, 2, true));

            riskStatusIconLabel.setForeground(RISK_LOW_FG);
            riskStatusTextLabel.setForeground(RISK_LOW_FG);

            riskStatusTextLabel.setText(
                    "LOW RISK - NORMAL PHYSIOLOGICAL BASELINE");

            reportScroll.setBorder(
                    new LineBorder(RISK_LOW_FG, 1));
        }
    }

    // -------------------- COMPONENTES AUXILIARES --------------------

    private JPanel createCardPanel(LayoutManager layout) {
        JPanel panel = new JPanel(layout);
        panel.setBackground(Color.WHITE);
        return panel;
    }

    private JPanel createSectionCard(String title) {

        JPanel card = new JPanel(new BorderLayout(6, 6));
        card.setBackground(Color.WHITE);

        card.setBorder(BorderFactory.createCompoundBorder(
                new LineBorder(BORDER_GRAY, 1, true),
                new EmptyBorder(8, 12, 8, 12)));

        JLabel header = new JLabel(title);
        header.setFont(new Font("SansSerif", Font.BOLD, 13));
        header.setForeground(PRIMARY_BLUE);

        card.add(header, BorderLayout.NORTH);

        return card;
    }

    private JButton createStyledButton(String text, Color bgColor) {

        JButton button = new JButton(text);

        button.setFont(new Font("SansSerif", Font.BOLD, 13));
        button.setForeground(Color.WHITE);
        button.setBackground(bgColor);

        button.setOpaque(true);
        button.setBorderPainted(false);
        button.setFocusPainted(false);

        button.setCursor(new Cursor(Cursor.HAND_CURSOR));
        button.setBorder(new EmptyBorder(7, 18, 7, 18));

        return button;
    }

    private void styleTable(JTable table, boolean highlightAura) {

        table.setRowHeight(26);
        table.setFont(new Font("SansSerif", Font.PLAIN, 13));

        table.setSelectionBackground(new Color(219, 234, 254));
        table.setSelectionForeground(Color.BLACK);

        table.setGridColor(new Color(230, 235, 242));
        table.setShowVerticalLines(false);
        table.setFillsViewportHeight(true);

        table.getTableHeader().setFont(
                new Font("SansSerif", Font.BOLD, 12));

        table.getTableHeader().setBackground(
                new Color(235, 241, 250));

        table.getTableHeader().setForeground(PRIMARY_BLUE);

        table.setDefaultRenderer(Object.class,
                new DefaultTableCellRenderer() {

                    @Override
                    public Component getTableCellRendererComponent(
                            JTable tbl, Object value, boolean selected,
                            boolean hasFocus, int row, int column) {

                        Component component =
                                super.getTableCellRendererComponent(
                                        tbl, value, selected, hasFocus, row, column);

                        if (!selected) {
                            component.setBackground(
                                    row % 2 == 0
                                            ? Color.WHITE
                                            : new Color(248, 250, 252));

                            component.setForeground(Color.DARK_GRAY);
                        }

                        if (highlightAura && column == 1
                                && "YES".equals(value)) {

                            component.setForeground(RISK_HIGH_FG);
                            component.setFont(
                                    component.getFont().deriveFont(Font.BOLD));
                        }

                        setBorder(new EmptyBorder(0, 8, 0, 8));

                        return component;
                    }
                });
    }

    // -------------------- VISUALIZADOR DE SEÑALES --------------------
    /**
     * Custom Swing panel that renders synchronized ECG (mV) and accelerometer
     * Signal Vector Magnitude (SVM, in g) waveforms for an analyzed telemetry session.
     */
    private static class SignalChartPanel extends JPanel {

        private List<SignalProcessor.ProcessedSample> samples =
                new ArrayList<>();

        private String patientTitle = "";
        private String sessionTitle = "";

        public SignalChartPanel() {
            setBackground(Color.WHITE);
            setBorder(new LineBorder(BORDER_GRAY));
        }

        public void setSessionContext(
                String patientId,
                String sessionId,
                List<SignalProcessor.ProcessedSample> samples) {

            this.patientTitle = patientId;
            this.sessionTitle = sessionId;

            this.samples = new ArrayList<>(samples);

            repaint();
        }

        public void clearData() {
            samples.clear();
            patientTitle = "";
            sessionTitle = "";
            repaint();
        }

        @Override
        protected void paintComponent(Graphics g) {

            super.paintComponent(g);

            Graphics2D g2 = (Graphics2D) g.create();

            g2.setRenderingHint(
                    RenderingHints.KEY_ANTIALIASING,
                    RenderingHints.VALUE_ANTIALIAS_ON);

            int width = getWidth();
            int height = getHeight();

            if (samples.size() < 2) {
                g2.setColor(Color.GRAY);

                String message =
                        "Select a session and click Analyze to plot ECG & Movement";

                FontMetrics metrics = g2.getFontMetrics();

                g2.drawString(
                        message,
                        Math.max(10, (width - metrics.stringWidth(message)) / 2),
                        height / 2);

                g2.dispose();
                return;
            }

            int middle = height / 2;
            int padding = 30;
            int plotWidth = width - 2 * padding;

            g2.setColor(PRIMARY_BLUE);
            g2.setFont(new Font("SansSerif", Font.BOLD, 12));

            g2.drawString(
                    patientTitle + " | " + sessionTitle,
                    padding, 18);

            g2.setColor(Color.RED);
            g2.drawString("ECG Signal (mV)", padding, 38);

            g2.setColor(PRIMARY_BLUE);
            g2.drawString(
                    "Accelerometer Magnitude SVM (g)",
                    padding, middle + 20);

            drawSignal(
                    g2, true,
                    padding, 48,
                    plotWidth, middle - 60,
                    Color.RED);

            drawSignal(
                    g2, false,
                    padding, middle + 30,
                    plotWidth, height - middle - 45,
                    ACCENT_BLUE);

            g2.dispose();
        }

        private void drawSignal(
                Graphics2D g2,
                boolean ecg,
                int x,
                int y,
                int plotWidth,
                int plotHeight,
                Color color) {

            if (samples.size() < 2 || plotWidth <= 0 || plotHeight <= 0) {
                return;
            }

            double min = Double.MAX_VALUE;
            double max = -Double.MAX_VALUE;

            for (SignalProcessor.ProcessedSample sample : samples) {
                double value = ecg ? sample.ecgMv : sample.svm;

                min = Math.min(min, value);
                max = Math.max(max, value);
            }

            if (max - min < 0.0001) {
                max += 0.5;
                min -= 0.5;
            }

            g2.setColor(color);
            g2.setStroke(new BasicStroke(1.5f));

            for (int i = 0; i < samples.size() - 1; i++) {

                double value1 = ecg
                        ? samples.get(i).ecgMv
                        : samples.get(i).svm;

                double value2 = ecg
                        ? samples.get(i + 1).ecgMv
                        : samples.get(i + 1).svm;

                int x1 = x + (int) (
                        (double) i / (samples.size() - 1) * plotWidth);

                int x2 = x + (int) (
                        (double) (i + 1) / (samples.size() - 1) * plotWidth);

                int y1 = y + plotHeight - (int) (
                        (value1 - min) / (max - min) * plotHeight);

                int y2 = y + plotHeight - (int) (
                        (value2 - min) / (max - min) * plotHeight);

                g2.drawLine(x1, y1, x2, y2);
            }
        }
    }

    // -------------------- MAIN --------------------
    /**
     * Launches the Doctor Clinical Dashboard on the Swing Event Dispatch Thread
     * and loads the default patient's records.
     *
     * @param args command-line arguments (not used)
     */
    public static void main(String[] args) {

        SwingUtilities.invokeLater(() -> {

            DoctorGUI doctorGUI = new DoctorGUI();

            doctorGUI.setVisible(true);
            doctorGUI.loadPatientData(false);
        });
    }
}