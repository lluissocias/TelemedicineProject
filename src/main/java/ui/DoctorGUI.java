package ui;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.border.LineBorder;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;
import javax.swing.table.JTableHeader;
import java.awt.*;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import processing.SignalProcessor;
import server.DatabaseManager;

public class DoctorGUI extends JFrame {

    private static final Color PRIMARY_BLUE = new Color(25, 75, 145);
    private static final Color ACCENT_BLUE = new Color(37, 99, 235);
    private static final Color BG_LIGHT = new Color(243, 246, 251);
    private static final Color CARD_WHITE = Color.WHITE;
    private static final Color BORDER_GRAY = new Color(215, 222, 232);
    private static final Color ROW_ALT = new Color(248, 250, 252);

    private static final Color RISK_LOW_BG = new Color(220, 252, 231);
    private static final Color RISK_LOW_FG = new Color(21, 128, 61);
    private static final Color RISK_MOD_BG = new Color(254, 243, 199);
    private static final Color RISK_MOD_FG = new Color(180, 83, 9);
    private static final Color RISK_HIGH_BG = new Color(254, 226, 226);
    private static final Color RISK_HIGH_FG = new Color(185, 28, 28);

    private JTextField patientIdField;
    private JButton loadDataButton;
    private JLabel statusLabel;

    private DefaultTableModel journalTableModel;
    private JTable journalTable;

    private DefaultTableModel sessionsTableModel;
    private JTable sessionsTable;

    private JPanel riskBannerPanel;
    private JLabel riskStatusIconLabel;
    private JLabel riskStatusTextLabel;
    private JScrollPane reportScroll;
    private JTextArea reportTextArea;
    private JButton analyzeSessionButton;
    private JButton exportReportButton;
    private SignalChartPanel chartPanel;

    private String lastAnalyzedSessionId = null;
    private String lastAnalyzedPatientId = null;
    private Timer emergencyPollingTimer;

    public DoctorGUI() {
        super("NeuroMonitor - Clinical Epilepsy Dashboard");
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);

        Dimension screenSize = Toolkit.getDefaultToolkit().getScreenSize();
        int width = Math.max(920, (int) (screenSize.width * 0.85));
        int height = Math.max(670, (int) (screenSize.height * 0.85));
        setSize(width, height);
        setMinimumSize(new Dimension(900, 640));
        setLocationRelativeTo(null);

        initComponents();
        startEmergencyMonitor();
    }

    private void initComponents() {
        JPanel rootPanel = new JPanel(new BorderLayout(0, 0));
        rootPanel.setBackground(BG_LIGHT);

        // 1. Application header
        JPanel headerPanel = new JPanel(new BorderLayout());
        headerPanel.setBackground(PRIMARY_BLUE);
        headerPanel.setBorder(new EmptyBorder(14, 20, 14, 20));

        JLabel titleLabel = new JLabel("NeuroMonitor  |  Doctor Clinical Dashboard");
        titleLabel.setForeground(Color.WHITE);
        titleLabel.setFont(new Font("SansSerif", Font.BOLD, 19));

        JLabel subtitleLabel = new JLabel("Remote Epilepsy Telemonitoring & Live Emergency Dispatch Monitor");
        subtitleLabel.setForeground(new Color(200, 220, 255));
        subtitleLabel.setFont(new Font("SansSerif", Font.PLAIN, 12));

        JPanel titleBox = new JPanel(new GridLayout(2, 1, 0, 2));
        titleBox.setOpaque(false);
        titleBox.add(titleLabel);
        titleBox.add(subtitleLabel);
        headerPanel.add(titleBox, BorderLayout.WEST);

        rootPanel.add(headerPanel, BorderLayout.NORTH);

        JPanel contentPanel = new JPanel(new BorderLayout(12, 12));
        contentPanel.setBackground(BG_LIGHT);
        contentPanel.setBorder(new EmptyBorder(12, 16, 14, 16));

        // 2. Patient search bar card
        JPanel topCard = createCardPanel(new BorderLayout(10, 0));
        topCard.setBorder(BorderFactory.createCompoundBorder(
                new LineBorder(BORDER_GRAY, 1, true),
                new EmptyBorder(10, 14, 10, 14)
        ));

        JPanel searchLeft = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 0));
        searchLeft.setOpaque(false);

        JLabel idLbl = new JLabel("Patient ID (Number):");
        idLbl.setFont(new Font("SansSerif", Font.BOLD, 13));
        searchLeft.add(idLbl);

        patientIdField = new JTextField("01", 8);
        patientIdField.setFont(new Font("SansSerif", Font.PLAIN, 13));
        patientIdField.setPreferredSize(new Dimension(110, 32));
        searchLeft.add(patientIdField);

        loadDataButton = createStyledButton("Load Patient Records", ACCENT_BLUE);
        loadDataButton.addActionListener(e -> loadPatientData(true));
        searchLeft.add(loadDataButton);

        statusLabel = new JLabel("Ready (Live Emergency Monitor Active)");
        statusLabel.setFont(new Font("SansSerif", Font.ITALIC, 12));
        statusLabel.setForeground(new Color(90, 105, 125));

        topCard.add(searchLeft, BorderLayout.WEST);
        topCard.add(statusLabel, BorderLayout.EAST);
        contentPanel.add(topCard, BorderLayout.NORTH);

        // 3. Central split
        JSplitPane mainVerticalSplit = new JSplitPane(JSplitPane.VERTICAL_SPLIT);
        mainVerticalSplit.setResizeWeight(0.55);
        mainVerticalSplit.setBorder(null);
        mainVerticalSplit.setOpaque(false);

        JSplitPane tablesSplitPane = new JSplitPane(JSplitPane.VERTICAL_SPLIT);
        tablesSplitPane.setResizeWeight(0.50);
        tablesSplitPane.setBorder(null);
        tablesSplitPane.setOpaque(false);

        JPanel journalsCard = createSectionCard("Patient Daily Symptoms & Clinical Journal");
        String[] journalCols = {"Date", "Aura", "Sleep (h)", "Stress (1-5)", "Clinical Notes"};
        journalTableModel = new DefaultTableModel(journalCols, 0) {
            @Override
            public boolean isCellEditable(int row, int column) {
                return false;
            }
        };
        journalTable = new JTable(journalTableModel);
        styleTable(journalTable, true);
        journalsCard.add(new JScrollPane(journalTable), BorderLayout.CENTER);
        tablesSplitPane.setTopComponent(journalsCard);

        JPanel sessionsCard = createSectionCard("Recorded Telemetry Sessions (ECG + Triaxial ACC)");
        String[] sessionCols = {"Session ID", "Start Time", "End Time"};
        sessionsTableModel = new DefaultTableModel(sessionCols, 0) {
            @Override
            public boolean isCellEditable(int row, int column) {
                return false;
            }
        };
        sessionsTable = new JTable(sessionsTableModel);
        styleTable(sessionsTable, false);
        sessionsCard.add(new JScrollPane(sessionsTable), BorderLayout.CENTER);
        tablesSplitPane.setBottomComponent(sessionsCard);

        mainVerticalSplit.setTopComponent(tablesSplitPane);

        // 4. Bottom panel
        JPanel bottomCard = createSectionCard("Clinical Analysis & Biosignal Viewer");

        JPanel actionBar = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 2));
        actionBar.setOpaque(false);

        analyzeSessionButton = createStyledButton("Analyze Selected Session", new Color(16, 130, 85));
        analyzeSessionButton.addActionListener(e -> analyzeSelectedSession());

        exportReportButton = createStyledButton("Export Clinical Report (.pdf)", new Color(71, 85, 105));
        exportReportButton.setEnabled(false);
        exportReportButton.addActionListener(e -> exportClinicalReport());

        actionBar.add(analyzeSessionButton);
        actionBar.add(exportReportButton);
        bottomCard.add(actionBar, BorderLayout.NORTH);

        JSplitPane analysisSplit = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT);
        analysisSplit.setResizeWeight(0.42);
        analysisSplit.setBorder(null);
        analysisSplit.setOpaque(false);

        JPanel leftReportContainer = new JPanel(new BorderLayout(0, 6));
        leftReportContainer.setOpaque(false);

        riskBannerPanel = new JPanel(new BorderLayout(8, 0));
        riskBannerPanel.setBackground(new Color(241, 245, 249));
        riskBannerPanel.setBorder(BorderFactory.createCompoundBorder(
                new LineBorder(BORDER_GRAY, 1, true),
                new EmptyBorder(8, 12, 8, 12)
        ));

        riskStatusIconLabel = new JLabel("●");
        riskStatusIconLabel.setFont(new Font("SansSerif", Font.BOLD, 16));
        riskStatusIconLabel.setForeground(new Color(148, 163, 184));

        riskStatusTextLabel = new JLabel("AWAITING SESSION ANALYSIS");
        riskStatusTextLabel.setFont(new Font("SansSerif", Font.BOLD, 12));
        riskStatusTextLabel.setForeground(new Color(71, 85, 105));

        riskBannerPanel.add(riskStatusIconLabel, BorderLayout.WEST);
        riskBannerPanel.add(riskStatusTextLabel, BorderLayout.CENTER);

        reportTextArea = new JTextArea();
        reportTextArea.setEditable(false);
        reportTextArea.setFont(new Font("Monospaced", Font.PLAIN, 12));
        reportTextArea.setBackground(new Color(250, 252, 255));
        reportTextArea.setBorder(new EmptyBorder(8, 8, 8, 8));
        reportTextArea.setText("Select a session above and click 'Analyze Selected Session'\nto inspect ECG/ACC signals and seizure risk indicators.");

        reportScroll = new JScrollPane(reportTextArea);
        reportScroll.setBorder(new LineBorder(BORDER_GRAY, 1));

        leftReportContainer.add(riskBannerPanel, BorderLayout.NORTH);
        leftReportContainer.add(reportScroll, BorderLayout.CENTER);
        analysisSplit.setLeftComponent(leftReportContainer);

        chartPanel = new SignalChartPanel();
        analysisSplit.setRightComponent(chartPanel);

        bottomCard.add(analysisSplit, BorderLayout.CENTER);
        mainVerticalSplit.setBottomComponent(bottomCard);

        contentPanel.add(mainVerticalSplit, BorderLayout.CENTER);

        rootPanel.add(contentPanel, BorderLayout.CENTER);
        add(rootPanel);
    }

    // --- LIVE EMERGENCY DISPATCH LISTENER (POLLS EVERY 2 SECONDS) ---

    private void startEmergencyMonitor() {
        emergencyPollingTimer = new Timer(2000, e -> checkIncomingEmergencies());
        emergencyPollingTimer.start();
    }

    private void checkIncomingEmergencies() {
        String selectSql = "SELECT id, patient_id, session_id, alert_time, bpm, std_dev_svm "
                + "FROM alerts WHERE acknowledged = 0 ORDER BY id ASC LIMIT 1";

        try (Connection conn = DatabaseManager.connect();
             PreparedStatement pstmt = conn.prepareStatement(selectSql);
             ResultSet rs = pstmt.executeQuery()) {

            if (rs.next()) {
                int alertId = rs.getInt("id");
                String patientId = rs.getString("patient_id");
                String sessionId = rs.getString("session_id");
                String alertTime = rs.getString("alert_time");
                double bpm = rs.getDouble("bpm");
                double svm = rs.getDouble("std_dev_svm");

                try (PreparedStatement updateStmt = conn.prepareStatement(
                        "UPDATE alerts SET acknowledged = 1 WHERE id = ?")) {
                    updateStmt.setInt(1, alertId);
                    updateStmt.executeUpdate();
                }

                Toolkit.getDefaultToolkit().beep();
                updateRiskBanner("HIGH");
                loadPatientData(false);

                JOptionPane.showMessageDialog(this,
                        "INCOMING EMERGENCY SEIZURE DISPATCH!\n\n"
                                + "Automatic 10-second sliding window detected an ongoing seizure.\n"
                                + "Patient ID:  " + patientId + "\n"
                                + "Session ID:  " + sessionId + "\n"
                                + "Timestamp:   " + alertTime + "\n"
                                + String.format("Heart Rate:  %.1f BPM  |  Movement StdDev: %.2f g\n\n", bpm, svm)
                                + "Emergency medical response & caregiver notification triggered.",
                        "LIVE EMERGENCY DISPATCH - HIGH RISK",
                        JOptionPane.ERROR_MESSAGE);
            }
        } catch (Exception ignored) {
            // Database may not be initialized yet before server starts
        }
    }

    // --- UI STYLING & VALIDATION HELPERS ---

    private String getValidatedPatientId() {
        String raw = patientIdField.getText().trim();
        if (!raw.matches("\\d+")) {
            JOptionPane.showMessageDialog(this,
                    "Please enter a valid numeric Patient ID (digits only, e.g., 01).",
                    "Input Error",
                    JOptionPane.WARNING_MESSAGE);
            return null;
        }
        int num = Integer.parseInt(raw);
        return String.format("PATIENT_%02d", num);
    }

    private JPanel createCardPanel(LayoutManager layout) {
        JPanel panel = new JPanel(layout);
        panel.setBackground(CARD_WHITE);
        return panel;
    }

    private JPanel createSectionCard(String title) {
        JPanel card = new JPanel(new BorderLayout(6, 6));
        card.setBackground(CARD_WHITE);
        card.setBorder(BorderFactory.createCompoundBorder(
                new LineBorder(BORDER_GRAY, 1, true),
                new EmptyBorder(8, 12, 8, 12)
        ));

        JLabel header = new JLabel(title);
        header.setFont(new Font("SansSerif", Font.BOLD, 13));
        header.setForeground(PRIMARY_BLUE);
        card.add(header, BorderLayout.NORTH);
        return card;
    }

    private JButton createStyledButton(String text, Color bgColor) {
        JButton btn = new JButton(text);
        btn.setFont(new Font("SansSerif", Font.BOLD, 13));
        btn.setForeground(Color.WHITE);
        btn.setBackground(bgColor);
        btn.setOpaque(true);
        btn.setBorderPainted(false);
        btn.setFocusPainted(false);
        btn.setCursor(new Cursor(Cursor.HAND_CURSOR));
        btn.setBorder(new EmptyBorder(7, 18, 7, 18));
        return btn;
    }

    private void resetRiskBanner() {
        riskBannerPanel.setBackground(new Color(241, 245, 249));
        riskBannerPanel.setBorder(BorderFactory.createCompoundBorder(
                new LineBorder(BORDER_GRAY, 1, true),
                new EmptyBorder(8, 12, 8, 12)
        ));
        riskStatusIconLabel.setForeground(new Color(148, 163, 184));
        riskStatusTextLabel.setForeground(new Color(71, 85, 105));
        riskStatusTextLabel.setText("AWAITING SESSION ANALYSIS");
        reportScroll.setBorder(new LineBorder(BORDER_GRAY, 1));
    }

    private void updateRiskBanner(String riskLevel) {
        if ("HIGH".equalsIgnoreCase(riskLevel)) {
            riskBannerPanel.setBackground(RISK_HIGH_BG);
            riskBannerPanel.setBorder(BorderFactory.createCompoundBorder(
                    new LineBorder(RISK_HIGH_FG, 2, true),
                    new EmptyBorder(8, 12, 8, 12)
            ));
            riskStatusIconLabel.setForeground(RISK_HIGH_FG);
            riskStatusTextLabel.setForeground(RISK_HIGH_FG);
            riskStatusTextLabel.setText("HIGH RISK  -  CRITICAL SEIZURE ALERT");
            reportScroll.setBorder(new LineBorder(RISK_HIGH_FG, 2));
        } else if ("MODERATE".equalsIgnoreCase(riskLevel)) {
            riskBannerPanel.setBackground(RISK_MOD_BG);
            riskBannerPanel.setBorder(BorderFactory.createCompoundBorder(
                    new LineBorder(RISK_MOD_FG, 2, true),
                    new EmptyBorder(8, 12, 8, 12)
            ));
            riskStatusIconLabel.setForeground(RISK_MOD_FG);
            riskStatusTextLabel.setForeground(RISK_MOD_FG);
            riskStatusTextLabel.setText("MODERATE RISK  -  ABNORMAL ACTIVITY DETECTED");
            reportScroll.setBorder(new LineBorder(RISK_MOD_FG, 1));
        } else {
            riskBannerPanel.setBackground(RISK_LOW_BG);
            riskBannerPanel.setBorder(BorderFactory.createCompoundBorder(
                    new LineBorder(RISK_LOW_FG, 2, true),
                    new EmptyBorder(8, 12, 8, 12)
            ));
            riskStatusIconLabel.setForeground(RISK_LOW_FG);
            riskStatusTextLabel.setForeground(RISK_LOW_FG);
            riskStatusTextLabel.setText("LOW RISK  -  NORMAL PHYSIOLOGICAL BASELINE");
            reportScroll.setBorder(new LineBorder(RISK_LOW_FG, 1));
        }
    }

    private void styleTable(JTable table, boolean highlightAura) {
        table.setRowHeight(26);
        table.setFont(new Font("SansSerif", Font.PLAIN, 13));
        table.setSelectionBackground(new Color(219, 234, 254));
        table.setSelectionForeground(Color.BLACK);
        table.setGridColor(new Color(230, 235, 242));
        table.setShowVerticalLines(false);
        table.setFillsViewportHeight(true);

        JTableHeader header = table.getTableHeader();
        header.setFont(new Font("SansSerif", Font.BOLD, 12));
        header.setBackground(new Color(235, 241, 250));
        header.setForeground(PRIMARY_BLUE);
        header.setPreferredSize(new Dimension(0, 28));

        table.setDefaultRenderer(Object.class, new DefaultTableCellRenderer() {
            @Override
            public Component getTableCellRendererComponent(JTable tbl, Object val, boolean isSelected,
                                                           boolean hasFocus, int row, int col) {
                Component c = super.getTableCellRendererComponent(tbl, val, isSelected, hasFocus, row, col);
                if (!isSelected) {
                    c.setBackground(row % 2 == 0 ? Color.WHITE : ROW_ALT);
                    c.setForeground(Color.DARK_GRAY);
                }
                if (highlightAura && col == 1 && "YES".equals(val)) {
                    c.setForeground(new Color(185, 28, 28));
                    c.setFont(c.getFont().deriveFont(Font.BOLD));
                }
                setBorder(new EmptyBorder(0, 8, 0, 8));
                return c;
            }
        });
    }

    // --- DATABASE AND ANALYSIS LOGIC ---

    private void loadPatientData(boolean showNotFoundPopup) {
        String patientId = getValidatedPatientId();
        if (patientId == null) {
            return;
        }

        journalTableModel.setRowCount(0);
        sessionsTableModel.setRowCount(0);
        chartPanel.clearData();
        resetRiskBanner();
        exportReportButton.setEnabled(false);
        lastAnalyzedSessionId = null;
        lastAnalyzedPatientId = null;

        String journalQuery = "SELECT entry_date, aura, sleep_hours, stress_level, notes "
                + "FROM journals WHERE patient_id = ? ORDER BY id DESC";

        try (Connection conn = DatabaseManager.connect();
             PreparedStatement pstmt = conn.prepareStatement(journalQuery)) {

            pstmt.setString(1, patientId);
            try (ResultSet rs = pstmt.executeQuery()) {
                while (rs.next()) {
                    String date = rs.getString("entry_date");
                    boolean aura = rs.getInt("aura") == 1;
                    double sleep = rs.getDouble("sleep_hours");
                    int stress = rs.getInt("stress_level");
                    String notes = rs.getString("notes");

                    journalTableModel.addRow(new Object[]{date, aura ? "YES" : "NO", sleep, stress, notes});
                }
            }
        } catch (Exception e) {
            JOptionPane.showMessageDialog(this, "Failed to load journals: " + e.getMessage(), "Database Error", JOptionPane.ERROR_MESSAGE);
            return;
        }

        String sessionQuery = "SELECT session_id, start_time, end_time "
                + "FROM sessions WHERE patient_id = ? ORDER BY start_time DESC";

        try (Connection conn = DatabaseManager.connect();
             PreparedStatement pstmt = conn.prepareStatement(sessionQuery)) {

            pstmt.setString(1, patientId);
            try (ResultSet rs = pstmt.executeQuery()) {
                while (rs.next()) {
                    String sessionId = rs.getString("session_id");
                    String start = rs.getString("start_time");
                    String end = rs.getString("end_time");
                    if (end == null || end.isEmpty()) {
                        end = "In Progress / Interrupted";
                    }
                    sessionsTableModel.addRow(new Object[]{sessionId, start, end});
                }
            }
        } catch (Exception e) {
            JOptionPane.showMessageDialog(this, "Failed to load sessions: " + e.getMessage(), "Database Error", JOptionPane.ERROR_MESSAGE);
            return;
        }

        int journalCount = journalTableModel.getRowCount();
        int sessionCount = sessionsTableModel.getRowCount();

        if (journalCount == 0 && sessionCount == 0) {
            statusLabel.setText("Patient not found: " + patientId);
            statusLabel.setForeground(new Color(185, 28, 28));
            reportTextArea.setText("Patient ID '" + patientId + "' does not exist in the hospital database.\n"
                    + "No symptom diaries or telemetry sessions have been recorded for this ID.");
            if (showNotFoundPopup) {
                JOptionPane.showMessageDialog(this,
                        "Patient '" + patientId + "' does not exist in the database.\n"
                                + "Please check the numeric Patient ID and try again.",
                        "Patient Not Found",
                        JOptionPane.WARNING_MESSAGE);
            }
        } else {
            statusLabel.setText("Loaded " + journalCount + " journals, "
                    + sessionCount + " sessions for " + patientId);
            statusLabel.setForeground(new Color(90, 105, 125));
            reportTextArea.setText("Data loaded for " + patientId + ".\nSelect a session above and click 'Analyze Selected Session'.");
        }
    }

    private void analyzeSelectedSession() {
        int selectedRow = sessionsTable.getSelectedRow();
        if (selectedRow == -1) {
            JOptionPane.showMessageDialog(this, "Please highlight a session in the table first.", "Selection Needed", JOptionPane.INFORMATION_MESSAGE);
            return;
        }

        String patientId = getValidatedPatientId();
        if (patientId == null) {
            return;
        }
        String sessionId = (String) sessionsTableModel.getValueAt(selectedRow, 0);

        String query = "SELECT elapsed_ms, acc_x, acc_y, acc_z, ecg_raw "
                + "FROM biosignals WHERE session_id = ? ORDER BY id ASC";

        List<SignalProcessor.ProcessedSample> samples = new ArrayList<>();

        try (Connection conn = DatabaseManager.connect();
             PreparedStatement pstmt = conn.prepareStatement(query)) {

            pstmt.setString(1, sessionId);

            try (ResultSet rs = pstmt.executeQuery()) {
                while (rs.next()) {
                    long elapsedMs = rs.getLong("elapsed_ms");
                    int accXRaw = rs.getInt("acc_x");
                    int accYRaw = rs.getInt("acc_y");
                    int accZRaw = rs.getInt("acc_z");
                    int ecgRaw = rs.getInt("ecg_raw");

                    double ax = SignalProcessor.rawToAccG(accXRaw);
                    double ay = SignalProcessor.rawToAccG(accYRaw);
                    double az = SignalProcessor.rawToAccG(accZRaw);
                    double svm = SignalProcessor.computeSvm(ax, ay, az);
                    double ecgMv = SignalProcessor.rawToEcgMv(ecgRaw);

                    samples.add(new SignalProcessor.ProcessedSample(elapsedMs, ax, ay, az, svm, ecgMv));
                }
            }

            if (samples.isEmpty()) {
                chartPanel.clearData();
                resetRiskBanner();
                exportReportButton.setEnabled(false);
                lastAnalyzedSessionId = null;
                lastAnalyzedPatientId = null;
                reportTextArea.setText("Session ID: " + sessionId + "\nNo biosignal records found for this session.");
                return;
            }

            SignalProcessor.SeizureReport report = SignalProcessor.analyzeSession(samples);
            reportTextArea.setText("Patient: " + patientId
                    + "\nSession: " + sessionId + "\n\n" + report.toString());
            chartPanel.setSamples(samples);

            updateRiskBanner(report.riskLevel);
            lastAnalyzedSessionId = sessionId;
            lastAnalyzedPatientId = patientId;
            exportReportButton.setEnabled(true);

            if ("HIGH".equalsIgnoreCase(report.riskLevel)) {
                JOptionPane.showMessageDialog(this,
                        "CRITICAL CLINICAL ALERT\n\n"
                                + "Suspected Tonic-Clonic Seizure detected for " + patientId + ".\n"
                                + String.format("Heart Rate: %.1f BPM  |  Movement Dispersion (StdDev): %.2f g\n\n",
                                report.estimatedBpm, report.stdDevSvm)
                                + "Immediate neurological review is recommended.",
                        "Seizure Risk Alert - HIGH",
                        JOptionPane.WARNING_MESSAGE);
            }

        } catch (Exception e) {
            JOptionPane.showMessageDialog(this, "Error analyzing session data: " + e.getMessage(), "Analysis Error", JOptionPane.ERROR_MESSAGE);
        }
    }

    private void exportClinicalReport() {
        if (lastAnalyzedSessionId == null || reportTextArea.getText().isEmpty()) {
            return;
        }

        String patientId = (lastAnalyzedPatientId != null) ? lastAnalyzedPatientId : "PATIENT_01";

        int doctorApproval = JOptionPane.showConfirmDialog(
                this,
                "CLINICAL REPORT AUTHORIZATION\n\n"
                        + "Patient ID: " + patientId + "\n"
                        + "Session ID: " + lastAnalyzedSessionId + "\n"
                        + "Assessment: " + riskStatusTextLabel.getText() + "\n\n"
                        + "Do you confirm and authorize the export of this official PDF report\n"
                        + "for inclusion in the patient's medical record?",
                "Confirm PDF Clinical Report",
                JOptionPane.YES_NO_OPTION,
                JOptionPane.QUESTION_MESSAGE
        );

        if (doctorApproval != JOptionPane.YES_OPTION) {
            return;
        }

        JFileChooser fileChooser = new JFileChooser();
        fileChooser.setDialogTitle("Save Official Clinical Report (PDF)");
        String defaultFileName = "ClinicalReport_" + patientId + "_" + lastAnalyzedSessionId + ".pdf";
        fileChooser.setSelectedFile(new File(defaultFileName));

        int userSelection = fileChooser.showSaveDialog(this);
        if (userSelection == JFileChooser.APPROVE_OPTION) {
            File fileToSave = fileChooser.getSelectedFile();
            if (!fileToSave.getName().toLowerCase().endsWith(".pdf")) {
                fileToSave = new File(fileToSave.getAbsolutePath() + ".pdf");
            }

            try {
                List<String> lines = new ArrayList<>();
                lines.add("NEUROMONITOR - CLINICAL EPILEPSY TELEMETRY REPORT");
                lines.add("===============================================================");
                lines.add("Report Date:    " + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")));
                lines.add("Classification: " + riskStatusTextLabel.getText());
                lines.add("---------------------------------------------------------------");
                for (String line : reportTextArea.getText().split("\n")) {
                    lines.add(line);
                }
                lines.add("---------------------------------------------------------------");
                lines.add("Authorized by Attending Neurologist: __________________________");
                lines.add("Status: Approved for Electronic Health Record (EHR) archive.");

                writeSimplePdf(fileToSave, lines);

                JOptionPane.showMessageDialog(this,
                        "Official PDF clinical report saved successfully:\n" + fileToSave.getAbsolutePath(),
                        "PDF Export Complete",
                        JOptionPane.INFORMATION_MESSAGE);
            } catch (Exception ex) {
                JOptionPane.showMessageDialog(this,
                        "Failed to generate PDF report: " + ex.getMessage(),
                        "PDF Export Error",
                        JOptionPane.ERROR_MESSAGE);
            }
        }
    }

    private void writeSimplePdf(File file, List<String> lines) throws Exception {
        StringBuilder contentStream = new StringBuilder();
        contentStream.append("BT\n");
        contentStream.append("/F1 11 Tf\n");
        contentStream.append("50 780 Td\n");
        contentStream.append("16 TL\n");

        for (int i = 0; i < lines.size(); i++) {
            String safeLine = lines.get(i)
                    .replace("\\", "\\\\")
                    .replace("(", "\\(")
                    .replace(")", "\\)");
            if (i == 0) {
                contentStream.append("/F2 13 Tf\n");
                contentStream.append("(").append(safeLine).append(") Tj\n");
                contentStream.append("/F1 10 Tf\n");
            } else {
                contentStream.append("T* (").append(safeLine).append(") Tj\n");
            }
        }
        contentStream.append("ET\n");

        byte[] streamBytes = contentStream.toString().getBytes("ISO-8859-1");

        try (FileOutputStream out = new FileOutputStream(file)) {
            List<Integer> offsets = new ArrayList<>();
            ByteArrayOutputStream buffer = new ByteArrayOutputStream();

            Consumer<String> writeStr = s -> {
                try {
                    buffer.write(s.getBytes("ISO-8859-1"));
                } catch (Exception ignored) {}
            };

            writeStr.accept("%PDF-1.4\n");

            offsets.add(buffer.size());
            writeStr.accept("1 0 obj\n<< /Type /Catalog /Pages 2 0 R >>\nendobj\n");

            offsets.add(buffer.size());
            writeStr.accept("2 0 obj\n<< /Type /Pages /Kids [3 0 R] /Count 1 >>\nendobj\n");

            offsets.add(buffer.size());
            writeStr.accept("3 0 obj\n<< /Type /Page /Parent 2 0 R /MediaBox [0 0 595 842] "
                    + "/Resources << /Font << /F1 4 0 R /F2 5 0 R >> >> /Contents 6 0 R >>\nendobj\n");

            offsets.add(buffer.size());
            writeStr.accept("4 0 obj\n<< /Type /Font /Subtype /Type1 /BaseFont /Courier >>\nendobj\n");

            offsets.add(buffer.size());
            writeStr.accept("5 0 obj\n<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica-Bold >>\nendobj\n");

            offsets.add(buffer.size());
            writeStr.accept("6 0 obj\n<< /Length " + streamBytes.length + " >>\nstream\n");
            buffer.write(streamBytes);
            writeStr.accept("endstream\nendobj\n");

            int xrefOffset = buffer.size();
            writeStr.accept("xref\n0 " + (offsets.size() + 1) + "\n");
            writeStr.accept("0000000000 65535 f \n");
            for (int off : offsets) {
                writeStr.accept(String.format("%010d 00000 n \n", off));
            }

            writeStr.accept("trailer\n<< /Size " + (offsets.size() + 1) + " /Root 1 0 R >>\n");
            writeStr.accept("startxref\n" + xrefOffset + "\n%%EOF");

            out.write(buffer.toByteArray());
        }
    }

    // --- CUSTOM CHART PANEL FOR ECG AND ACCELEROMETER WAVEFORMS ---
    private static class SignalChartPanel extends JPanel {
        private List<SignalProcessor.ProcessedSample> samples = new ArrayList<>();

        public SignalChartPanel() {
            setBackground(Color.WHITE);
            setBorder(new LineBorder(BORDER_GRAY, 1));
        }

        public void setSamples(List<SignalProcessor.ProcessedSample> samples) {
            this.samples = samples;
            repaint();
        }

        public void clearData() {
            this.samples = new ArrayList<>();
            repaint();
        }

        @Override
        protected void paintComponent(Graphics g) {
            super.paintComponent(g);
            Graphics2D g2 = (Graphics2D) g;
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

            int w = getWidth();
            int h = getHeight();

            if (samples == null || samples.size() < 2) {
                g2.setColor(Color.GRAY);
                g2.setFont(new Font("SansSerif", Font.ITALIC, 12));
                String placeholder = "Select a session and click Analyze to plot ECG & Movement";
                FontMetrics fm = g2.getFontMetrics();
                int textX = Math.max(12, (w - fm.stringWidth(placeholder)) / 2);
                g2.drawString(placeholder, textX, h / 2);
                return;
            }

            int midY = h / 2;
            g2.setColor(new Color(225, 230, 238));
            g2.drawLine(10, midY, w - 10, midY);

            g2.setFont(new Font("SansSerif", Font.BOLD, 11));
            g2.setColor(new Color(210, 35, 45));
            g2.drawString("ECG Signal (mV)", 14, 18);

            g2.setColor(new Color(30, 90, 200));
            g2.drawString("Accelerometer Magnitude SVM (g)", 14, midY + 18);

            double minEcg = Double.MAX_VALUE, maxEcg = -Double.MAX_VALUE;
            double minSvm = Double.MAX_VALUE, maxSvm = -Double.MAX_VALUE;

            int startIdx = Math.max(0, samples.size() - 600);
            List<SignalProcessor.ProcessedSample> visible = samples.subList(startIdx, samples.size());

            for (SignalProcessor.ProcessedSample s : visible) {
                if (s.ecgMv < minEcg) minEcg = s.ecgMv;
                if (s.ecgMv > maxEcg) maxEcg = s.ecgMv;
                if (s.svm < minSvm) minSvm = s.svm;
                if (s.svm > maxSvm) maxSvm = s.svm;
            }
            if (maxEcg - minEcg < 0.01) { maxEcg += 0.5; minEcg -= 0.5; }
            if (maxSvm - minSvm < 0.01) { maxSvm += 0.5; minSvm -= 0.5; }

            int padX = 14;
            int plotW = w - 2 * padX;
            int topH = midY - 30;
            int botH = (h - midY) - 30;

            g2.setStroke(new BasicStroke(1.6f));

            for (int i = 0; i < visible.size() - 1; i++) {
                int x1 = padX + (int) ((double) i / (visible.size() - 1) * plotW);
                int x2 = padX + (int) ((double) (i + 1) / (visible.size() - 1) * plotW);

                double normEcg1 = (visible.get(i).ecgMv - minEcg) / (maxEcg - minEcg);
                double normEcg2 = (visible.get(i + 1).ecgMv - minEcg) / (maxEcg - minEcg);
                int yEcg1 = (midY - 8) - (int) (normEcg1 * topH);
                int yEcg2 = (midY - 8) - (int) (normEcg2 * topH);
                g2.setColor(new Color(215, 40, 50));
                g2.drawLine(x1, yEcg1, x2, yEcg2);

                double normSvm1 = (visible.get(i).svm - minSvm) / (maxSvm - minSvm);
                double normSvm2 = (visible.get(i + 1).svm - minSvm) / (maxSvm - minSvm);
                int ySvm1 = (h - 8) - (int) (normSvm1 * botH);
                int ySvm2 = (h - 8) - (int) (normSvm2 * botH);
                g2.setColor(new Color(37, 99, 235));
                g2.drawLine(x1, ySvm1, x2, ySvm2);
            }
        }
    }

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> {
            DoctorGUI doctorGUI = new DoctorGUI();
            doctorGUI.setVisible(true);
            doctorGUI.loadPatientData(false);
        });
    }
}