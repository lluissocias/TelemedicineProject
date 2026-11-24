package ui;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.border.LineBorder;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;
import javax.swing.table.JTableHeader;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.MouseMotionAdapter;
import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.net.Socket;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import processing.SignalProcessor;
import server.ConfigLoader;

public class DoctorGUI extends JFrame {

    private static final String SERVER_HOST = ConfigLoader.getServerHost();
    private static final int SERVER_PORT = ConfigLoader.getServerPort();
    private static final DateTimeFormatter DATE_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    // Doctor Clinical Dashboard Palette (Deep Navy & Royal Blue)
    private static final Color PRIMARY_BLUE = new Color(25, 75, 145);
    private static final Color ACCENT_BLUE = new Color(37, 99, 235);
    private static final Color INFO_BLUE_BG = new Color(239, 246, 255);
    private static final Color INFO_BLUE_BORDER = new Color(147, 197, 253);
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

    // In-UI Live Emergency & Clinical Notification Banner
    private JPanel emergencyDispatchCard;
    private JLabel emergencyHeadlineLabel;
    private JLabel emergencyDetailsLabel;
    private JButton acknowledgeAlertButton;
    private boolean hasActiveEmergency = false;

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
    private JButton addAnnotationButton;
    private JButton exportReportButton;
    private SignalChartPanel chartPanel;

    private String lastAnalyzedSessionId = null;
    private String lastAnalyzedPatientId = null;
    private Timer emergencyPollingTimer;

    public DoctorGUI() {
        super("NeuroMonitor - Clinical Epilepsy Dashboard");
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);

        Dimension screenSize = Toolkit.getDefaultToolkit().getScreenSize();
        int width = Math.max(960, (int) (screenSize.width * 0.86));
        int height = Math.max(720, (int) (screenSize.height * 0.88));
        setSize(width, height);
        setMinimumSize(new Dimension(920, 680));
        setLocationRelativeTo(null);

        initComponents();
        startEmergencyMonitor();
    }

    private void initComponents() {
        JPanel rootPanel = new JPanel(new BorderLayout(0, 0));
        rootPanel.setBackground(BG_LIGHT);

        // 1. Application header with programmatic vector logo
        JPanel headerPanel = new JPanel(new BorderLayout());
        headerPanel.setBackground(PRIMARY_BLUE);
        headerPanel.setBorder(new EmptyBorder(14, 20, 14, 20));

        JLabel logoLabel = new JLabel(createNeuroMonitorLogo(42));
        logoLabel.setBorder(new EmptyBorder(0, 0, 0, 14));

        JLabel titleLabel = new JLabel("NeuroMonitor  |  Doctor Clinical Dashboard");
        titleLabel.setForeground(Color.WHITE);
        titleLabel.setFont(new Font("SansSerif", Font.BOLD, 19));

        JLabel subtitleLabel = new JLabel("Remote Epilepsy Telemonitoring & Live Emergency Dispatch Monitor (" + SERVER_HOST + ":" + SERVER_PORT + ")");
        subtitleLabel.setForeground(new Color(200, 220, 255));
        subtitleLabel.setFont(new Font("SansSerif", Font.PLAIN, 12));

        JPanel titleBox = new JPanel(new GridLayout(2, 1, 0, 2));
        titleBox.setOpaque(false);
        titleBox.add(titleLabel);
        titleBox.add(subtitleLabel);

        JPanel leftHeader = new JPanel(new BorderLayout());
        leftHeader.setOpaque(false);
        leftHeader.add(logoLabel, BorderLayout.WEST);
        leftHeader.add(titleBox, BorderLayout.CENTER);
        headerPanel.add(leftHeader, BorderLayout.WEST);

        rootPanel.add(headerPanel, BorderLayout.NORTH);

        JPanel contentPanel = new JPanel(new BorderLayout(12, 10));
        contentPanel.setBackground(BG_LIGHT);
        contentPanel.setBorder(new EmptyBorder(12, 16, 14, 16));

        // 2. Top Container: Search bar + Cohesive Doctor Theme Notification / Emergency Banner
        JPanel topStack = new JPanel(new BorderLayout(0, 8));
        topStack.setOpaque(false);

        JPanel topCard = createCardPanel(new BorderLayout(10, 0));
        topCard.setBorder(BorderFactory.createCompoundBorder(
                new LineBorder(BORDER_GRAY, 1, true),
                new EmptyBorder(10, 14, 10, 14)
        ));

        JPanel searchLeft = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 0));
        searchLeft.setOpaque(false);

        JLabel idLbl = new JLabel("Patient ID (Number):");
        idLbl.setFont(new Font("SansSerif", Font.BOLD, 13));
        idLbl.setForeground(PRIMARY_BLUE);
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

        // Cohesive Doctor Banner
        emergencyDispatchCard = new JPanel(new BorderLayout(12, 0));
        emergencyDispatchCard.setBackground(INFO_BLUE_BG);
        emergencyDispatchCard.setBorder(BorderFactory.createCompoundBorder(
                new LineBorder(INFO_BLUE_BORDER, 1, true),
                new EmptyBorder(9, 14, 9, 14)
        ));

        JPanel emergencyTextStack = new JPanel(new GridLayout(2, 1, 0, 2));
        emergencyTextStack.setOpaque(false);

        emergencyHeadlineLabel = new JLabel("CLINICAL TELEMETRY MONITOR  |  System Ready");
        emergencyHeadlineLabel.setFont(new Font("SansSerif", Font.BOLD, 13));
        emergencyHeadlineLabel.setForeground(PRIMARY_BLUE);

        emergencyDetailsLabel = new JLabel("Listening for real-time 10-second sliding window emergency dispatches from patient portals...");
        emergencyDetailsLabel.setFont(new Font("SansSerif", Font.PLAIN, 12));
        emergencyDetailsLabel.setForeground(new Color(51, 65, 85));

        emergencyTextStack.add(emergencyHeadlineLabel);
        emergencyTextStack.add(emergencyDetailsLabel);

        acknowledgeAlertButton = createStyledButton("Acknowledge Alert", RISK_HIGH_FG);
        acknowledgeAlertButton.setVisible(false);
        acknowledgeAlertButton.addActionListener(e -> clearEmergencyBanner());

        emergencyDispatchCard.add(emergencyTextStack, BorderLayout.CENTER);
        emergencyDispatchCard.add(acknowledgeAlertButton, BorderLayout.EAST);

        topStack.add(topCard, BorderLayout.NORTH);
        topStack.add(emergencyDispatchCard, BorderLayout.SOUTH);
        contentPanel.add(topStack, BorderLayout.NORTH);

        // 3. Central split
        JSplitPane mainVerticalSplit = new JSplitPane(JSplitPane.VERTICAL_SPLIT);
        mainVerticalSplit.setResizeWeight(0.42);
        mainVerticalSplit.setBorder(null);
        mainVerticalSplit.setOpaque(false);

        JSplitPane tablesSplitPane = new JSplitPane(JSplitPane.VERTICAL_SPLIT);
        tablesSplitPane.setResizeWeight(0.50);
        tablesSplitPane.setBorder(null);
        tablesSplitPane.setOpaque(false);

        JPanel journalsCard = createSectionCard("Patient Daily Symptoms & Clinical Journal");
        String[] journalCols = {"Date", "Aura", "Sleep (h)", "Stress (1-5)", "Patient Notes"};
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

        JPanel sessionsCard = createSectionCard("Recorded Telemetry Sessions (ECG + ACC)");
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
        JPanel bottomCard = createSectionCard("Clinical Analysis, Doctor Annotations & Interactive Biosignal Viewer");

        JPanel actionBar = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 2));
        actionBar.setOpaque(false);

        analyzeSessionButton = createStyledButton("Analyze Selected Session", new Color(16, 130, 85));
        analyzeSessionButton.addActionListener(e -> analyzeSelectedSession());

        addAnnotationButton = createStyledButton("Add Clinical Annotation", ACCENT_BLUE);
        addAnnotationButton.addActionListener(e -> onAddClinicalAnnotationClicked());

        exportReportButton = createStyledButton("Export Clinical Report (.pdf)", PRIMARY_BLUE);
        exportReportButton.setEnabled(false);
        exportReportButton.addActionListener(e -> exportClinicalReport());

        actionBar.add(analyzeSessionButton);
        actionBar.add(addAnnotationButton);
        actionBar.add(exportReportButton);
        bottomCard.add(actionBar, BorderLayout.NORTH);

        JSplitPane analysisSplit = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT);
        analysisSplit.setResizeWeight(0.35);
        analysisSplit.setBorder(null);
        analysisSplit.setOpaque(false);

        JPanel leftReportContainer = new JPanel(new BorderLayout(0, 6));
        leftReportContainer.setOpaque(false);

        riskBannerPanel = new JPanel(new BorderLayout(8, 0));
        riskBannerPanel.setBackground(INFO_BLUE_BG);
        riskBannerPanel.setBorder(BorderFactory.createCompoundBorder(
                new LineBorder(INFO_BLUE_BORDER, 1, true),
                new EmptyBorder(8, 12, 8, 12)
        ));

        riskStatusIconLabel = new JLabel("●");
        riskStatusIconLabel.setFont(new Font("SansSerif", Font.BOLD, 16));
        riskStatusIconLabel.setForeground(ACCENT_BLUE);

        riskStatusTextLabel = new JLabel("AWAITING SESSION ANALYSIS");
        riskStatusTextLabel.setFont(new Font("SansSerif", Font.BOLD, 12));
        riskStatusTextLabel.setForeground(PRIMARY_BLUE);

        riskBannerPanel.add(riskStatusIconLabel, BorderLayout.WEST);
        riskBannerPanel.add(riskStatusTextLabel, BorderLayout.CENTER);

        reportTextArea = new JTextArea();
        reportTextArea.setEditable(false);
        reportTextArea.setFont(new Font("Monospaced", Font.PLAIN, 12));
        reportTextArea.setBackground(new Color(250, 252, 255));
        reportTextArea.setBorder(new EmptyBorder(8, 8, 8, 8));
        reportTextArea.setText("Select a session above and click 'Analyze Selected Session'\nto inspect ECG/ACC signals, clinical annotations, and risk indicators.");

        reportScroll = new JScrollPane(reportTextArea);
        reportScroll.setBorder(new LineBorder(BORDER_GRAY, 1));

        leftReportContainer.add(riskBannerPanel, BorderLayout.NORTH);
        leftReportContainer.add(reportScroll, BorderLayout.CENTER);
        analysisSplit.setLeftComponent(leftReportContainer);

        chartPanel = new SignalChartPanel(true);
        analysisSplit.setRightComponent(chartPanel);

        bottomCard.add(analysisSplit, BorderLayout.CENTER);
        mainVerticalSplit.setBottomComponent(bottomCard);

        contentPanel.add(mainVerticalSplit, BorderLayout.CENTER);

        rootPanel.add(contentPanel, BorderLayout.CENTER);
        add(rootPanel);
    }

    // --- PROGRAMMATIC VECTOR LOGO ---

    private static Icon createNeuroMonitorLogo(int size) {
        return new Icon() {
            @Override
            public void paintIcon(Component c, Graphics g, int x, int y) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

                g2.setColor(new Color(255, 255, 255, 35));
                g2.fillRoundRect(x, y, size, size, 12, 12);
                g2.setColor(new Color(190, 220, 255));
                g2.setStroke(new BasicStroke(1.6f));
                g2.drawRoundRect(x + 1, y + 1, size - 2, size - 2, 12, 12);

                int midY = y + size / 2 + 2;
                int[] px = {
                        x + 6,
                        x + (int) (size * 0.28),
                        x + (int) (size * 0.38),
                        x + (int) (size * 0.48),
                        x + (int) (size * 0.58),
                        x + (int) (size * 0.68),
                        x + size - 6
                };
                int[] py = {
                        midY,
                        midY,
                        y + (int) (size * 0.22),
                        y + (int) (size * 0.78),
                        y + (int) (size * 0.34),
                        midY,
                        midY
                };
                g2.setColor(Color.WHITE);
                g2.setStroke(new BasicStroke(2.2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                g2.drawPolyline(px, py, px.length);

                g2.setColor(new Color(252, 165, 165));
                g2.fillOval(px[2] - 3, py[2] - 3, 6, 6);

                g2.dispose();
            }

            @Override
            public int getIconWidth() {
                return size;
            }

            @Override
            public int getIconHeight() {
                return size;
            }
        };
    }

    // --- COHESIVE IN-UI CLINICAL NOTIFICATION HELPER ---

    private void showDoctorBannerNotice(String headline, String details, boolean isWarning) {
        if (hasActiveEmergency) {
            return;
        }
        if (isWarning) {
            emergencyDispatchCard.setBackground(RISK_MOD_BG);
            emergencyDispatchCard.setBorder(BorderFactory.createCompoundBorder(
                    new LineBorder(RISK_MOD_FG, 1, true),
                    new EmptyBorder(9, 14, 9, 14)
            ));
            emergencyHeadlineLabel.setForeground(RISK_MOD_FG);
        } else {
            emergencyDispatchCard.setBackground(INFO_BLUE_BG);
            emergencyDispatchCard.setBorder(BorderFactory.createCompoundBorder(
                    new LineBorder(ACCENT_BLUE, 1, true),
                    new EmptyBorder(9, 14, 9, 14)
            ));
            emergencyHeadlineLabel.setForeground(PRIMARY_BLUE);
        }
        emergencyHeadlineLabel.setText(headline);
        emergencyDetailsLabel.setForeground(new Color(51, 65, 85));
        emergencyDetailsLabel.setText(details);
    }

    // --- TCP NETWORK COMMUNICATION HELPER ---

    private List<String> sendNetworkQuery(String command, String endMarker) throws Exception {
        List<String> lines = new ArrayList<>();
        try (Socket socket = new Socket(SERVER_HOST, SERVER_PORT);
             PrintWriter out = new PrintWriter(socket.getOutputStream(), true);
             BufferedReader in = new BufferedReader(new InputStreamReader(socket.getInputStream()))) {

            out.println(command);
            out.flush();

            if (endMarker == null) {
                String singleReply = in.readLine();
                if (singleReply != null) {
                    lines.add(singleReply);
                }
            } else {
                String line;
                while ((line = in.readLine()) != null) {
                    if (endMarker.equals(line)) {
                        break;
                    }
                    lines.add(line);
                }
            }
        }
        return lines;
    }

    // --- IN-UI LIVE EMERGENCY DISPATCH LISTENER ---

    private void startEmergencyMonitor() {
        emergencyPollingTimer = new Timer(2000, e -> checkIncomingEmergencies());
        emergencyPollingTimer.start();
    }

    private void checkIncomingEmergencies() {
        try {
            List<String> reply = sendNetworkQuery("POLL_ALERT", null);
            if (!reply.isEmpty() && reply.get(0).startsWith("ALERT_FOUND;")) {
                String[] parts = reply.get(0).split(";");
                if (parts.length >= 6) {
                    String patientId = parts[1];
                    String sessionId = parts[2];
                    String alertTime = parts[3];
                    double bpm = Double.parseDouble(parts[4].replace(",", "."));
                    double svm = Double.parseDouble(parts[5].replace(",", "."));

                    Toolkit.getDefaultToolkit().beep();
                    hasActiveEmergency = true;

                    if (patientId.startsWith("PATIENT_")) {
                        patientIdField.setText(patientId.substring("PATIENT_".length()));
                    }

                    emergencyDispatchCard.setBackground(RISK_HIGH_BG);
                    emergencyDispatchCard.setBorder(BorderFactory.createCompoundBorder(
                            new LineBorder(RISK_HIGH_FG, 2, true),
                            new EmptyBorder(9, 14, 9, 14)
                    ));
                    emergencyHeadlineLabel.setForeground(RISK_HIGH_FG);
                    emergencyHeadlineLabel.setText("CRITICAL SEIZURE DISPATCH  |  Patient: " + patientId + "  |  Time: " + alertTime);

                    emergencyDetailsLabel.setForeground(new Color(127, 29, 29));
                    emergencyDetailsLabel.setText(String.format(
                            "Session: %s   |   Heart Rate: %.1f BPM   |   Movement StdDev: %.3f g   —   Immediate clinical review required!",
                            sessionId, bpm, svm));
                    acknowledgeAlertButton.setVisible(true);

                    loadPatientData(false);
                    updateRiskBanner("HIGH");
                }
            }
        } catch (Exception ignored) {
        }
    }

    private void clearEmergencyBanner() {
        hasActiveEmergency = false;
        emergencyDispatchCard.setBackground(INFO_BLUE_BG);
        emergencyDispatchCard.setBorder(BorderFactory.createCompoundBorder(
                new LineBorder(INFO_BLUE_BORDER, 1, true),
                new EmptyBorder(9, 14, 9, 14)
        ));
        emergencyHeadlineLabel.setForeground(PRIMARY_BLUE);
        emergencyHeadlineLabel.setText("CLINICAL TELEMETRY MONITOR  |  Alert Acknowledged");
        emergencyDetailsLabel.setForeground(new Color(51, 65, 85));
        emergencyDetailsLabel.setText("Listening for real-time 10-second sliding window emergency dispatches from patient portals...");
        acknowledgeAlertButton.setVisible(false);
    }

    // --- DOCTOR CLINICAL ANNOTATION FEATURE ---

    private void onAddClinicalAnnotationClicked() {
        int selectedRow = sessionsTable.getSelectedRow();
        if (selectedRow == -1) {
            showDoctorBannerNotice(
                    "CLINICAL ACTION REQUIRED  |  No Session Selected",
                    "Please select a recorded telemetry session in the table above before adding a clinical annotation.",
                    true
            );
            return;
        }

        String patientId = getValidatedPatientId();
        if (patientId == null) {
            return;
        }
        String sessionId = (String) sessionsTableModel.getValueAt(selectedRow, 0);

        JPanel inputCard = new JPanel(new BorderLayout(0, 6));
        JLabel promptLbl = new JLabel("Clinical Observation for " + patientId + " (" + sessionId + "):");
        promptLbl.setFont(new Font("SansSerif", Font.BOLD, 12));
        promptLbl.setForeground(PRIMARY_BLUE);
        JTextField noteInput = new JTextField(28);
        inputCard.add(promptLbl, BorderLayout.NORTH);
        inputCard.add(noteInput, BorderLayout.CENTER);

        int opt = JOptionPane.showConfirmDialog(
                this,
                inputCard,
                "NeuroMonitor - Add Clinical Annotation",
                JOptionPane.OK_CANCEL_OPTION,
                JOptionPane.PLAIN_MESSAGE
        );

        String comment = (opt == JOptionPane.OK_OPTION) ? noteInput.getText() : null;
        if (comment != null && !comment.trim().isEmpty()) {
            String noteTime = LocalDateTime.now().format(DATE_FORMATTER);
            String safeComment = comment.trim().replace(";", ",");
            String message = "ADD_CLINICAL_NOTE;" + patientId + ";" + sessionId + ";" + noteTime + ";" + safeComment;

            try {
                sendNetworkQuery(message, null);
                statusLabel.setText("Clinical annotation saved for " + sessionId);
                showDoctorBannerNotice(
                        "CLINICAL ANNOTATION SAVED  |  " + patientId + " (" + sessionId + ")",
                        "Recorded at " + noteTime + ": \"" + safeComment + "\"",
                        false
                );
                analyzeSelectedSession();
            } catch (Exception e) {
                showDoctorBannerNotice(
                        "NETWORK ERROR  |  Annotation Not Saved",
                        "Unable to reach Hospital Server (" + SERVER_HOST + ":" + SERVER_PORT + "): " + e.getMessage(),
                        true
                );
            }
        }
    }

    // --- UI STYLING & VALIDATION HELPERS ---

    private String getValidatedPatientId() {
        String raw = patientIdField.getText().trim();
        if (!raw.matches("\\d+")) {
            showDoctorBannerNotice(
                    "INVALID PATIENT ID FORMAT",
                    "Please enter numeric digits only (for example, 01 for PATIENT_01).",
                    true
            );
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
        riskBannerPanel.setBackground(INFO_BLUE_BG);
        riskBannerPanel.setBorder(BorderFactory.createCompoundBorder(
                new LineBorder(INFO_BLUE_BORDER, 1, true),
                new EmptyBorder(8, 12, 8, 12)
        ));
        riskStatusIconLabel.setForeground(ACCENT_BLUE);
        riskStatusTextLabel.setForeground(PRIMARY_BLUE);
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

    // --- NETWORK DATA LOADING AND SESSION ANALYSIS ---

    private void loadPatientData(boolean showNotFoundNotice) {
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

        try {
            List<String> journalRows = sendNetworkQuery("GET_JOURNALS;" + patientId, "END_JOURNALS");
            for (String row : journalRows) {
                String[] parts = row.split(";", 6);
                if (parts.length >= 6) {
                    String date = parts[1];
                    boolean aura = "1".equals(parts[2]);
                    double sleep = Double.parseDouble(parts[3]);
                    int stress = Integer.parseInt(parts[4]);
                    String notes = parts[5];
                    journalTableModel.addRow(new Object[]{date, aura ? "YES" : "NO", sleep, stress, notes});
                }
            }

            List<String> sessionRows = sendNetworkQuery("GET_SESSIONS;" + patientId, "END_SESSIONS");
            for (String row : sessionRows) {
                String[] parts = row.split(";", 4);
                if (parts.length >= 4) {
                    sessionsTableModel.addRow(new Object[]{parts[1], parts[2], parts[3]});
                }
            }
        } catch (Exception e) {
            if (showNotFoundNotice) {
                showDoctorBannerNotice(
                        "SERVER CONNECTION ERROR  |  " + SERVER_HOST + ":" + SERVER_PORT,
                        "Ensure HospitalServer is running before querying patient records. Details: " + e.getMessage(),
                        true
                );
            }
            return;
        }

        int journalCount = journalTableModel.getRowCount();
        int sessionCount = sessionsTableModel.getRowCount();

        if (journalCount == 0 && sessionCount == 0) {
            statusLabel.setText("Patient not found: " + patientId);
            statusLabel.setForeground(new Color(185, 28, 28));
            reportTextArea.setText("Patient ID '" + patientId + "' does not exist in the hospital database.\n"
                    + "No symptom diaries or telemetry sessions have been recorded for this ID.");
            if (showNotFoundNotice) {
                showDoctorBannerNotice(
                        "PATIENT RECORD NOT FOUND  |  " + patientId,
                        "No symptom diaries or recorded telemetry sessions exist for this ID in hospital.db.",
                        true
                );
            }
        } else {
            statusLabel.setText("Loaded " + journalCount + " journals, "
                    + sessionCount + " sessions for " + patientId);
            statusLabel.setForeground(new Color(90, 105, 125));
            reportTextArea.setText("Data loaded for " + patientId + ".\nSelect a session above and click 'Analyze Selected Session'.");
            if (showNotFoundNotice) {
                showDoctorBannerNotice(
                        "PATIENT RECORDS LOADED  |  " + patientId,
                        "Retrieved " + journalCount + " symptom entries and " + sessionCount + " telemetry sessions.",
                        false
                );
            }
        }
    }

    private void analyzeSelectedSession() {
        int selectedRow = sessionsTable.getSelectedRow();
        if (selectedRow == -1) {
            showDoctorBannerNotice(
                    "CLINICAL ACTION REQUIRED  |  No Session Selected",
                    "Highlight a telemetry session in the table above, then click 'Analyze Selected Session'.",
                    true
            );
            return;
        }

        String patientId = getValidatedPatientId();
        if (patientId == null) {
            return;
        }
        String sessionId = (String) sessionsTableModel.getValueAt(selectedRow, 0);

        List<SignalProcessor.ProcessedSample> samples = new ArrayList<>();

        try {
            List<String> signalRows = sendNetworkQuery("GET_SIGNALS;" + sessionId, "END_SIGNALS");
            for (String row : signalRows) {
                String[] parts = row.split(";");
                if (parts.length >= 6) {
                    long elapsedMs = Long.parseLong(parts[1]);
                    int accXRaw = Integer.parseInt(parts[2]);
                    int accYRaw = Integer.parseInt(parts[3]);
                    int accZRaw = Integer.parseInt(parts[4]);
                    int ecgRaw = Integer.parseInt(parts[5]);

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

            List<String> noteRows = sendNetworkQuery("GET_CLINICAL_NOTES;" + sessionId, "END_CLINICAL_NOTES");
            StringBuilder notesSection = new StringBuilder("\n--- DOCTOR CLINICAL ANNOTATIONS ---\n");
            if (noteRows.isEmpty()) {
                notesSection.append("No clinical annotations recorded yet.\n");
            } else {
                for (String nRow : noteRows) {
                    String[] nParts = nRow.split(";", 3);
                    if (nParts.length >= 3) {
                        notesSection.append("[").append(nParts[1]).append("] ").append(nParts[2]).append("\n");
                    }
                }
            }

            SignalProcessor.SeizureReport report = SignalProcessor.analyzeSession(samples);
            reportTextArea.setText("Patient: " + patientId
                    + "\nSession: " + sessionId + "\n\n" + report.toString() + notesSection);
            chartPanel.setSessionContext(patientId, sessionId, samples);

            updateRiskBanner(report.riskLevel);
            lastAnalyzedSessionId = sessionId;
            lastAnalyzedPatientId = patientId;
            exportReportButton.setEnabled(true);

            showDoctorBannerNotice(
                    "SESSION ANALYSIS COMPLETE  |  " + patientId + " (" + sessionId + ")",
                    String.format(Locale.US, "Classification: %s  |  Estimated HR: %.1f BPM  |  Movement StdDev: %.3f g",
                            report.riskLevel, report.estimatedBpm, report.stdDevSvm),
                    "HIGH".equalsIgnoreCase(report.riskLevel)
            );

        } catch (Exception e) {
            showDoctorBannerNotice(
                    "SESSION ANALYSIS ERROR",
                    "Error retrieving biosignal data over network: " + e.getMessage(),
                    true
            );
        }
    }

    private void exportClinicalReport() {
        if (lastAnalyzedSessionId == null || reportTextArea.getText().isEmpty()) {
            return;
        }

        String patientId = (lastAnalyzedPatientId != null) ? lastAnalyzedPatientId : "PATIENT_01";

        JPanel authPanel = new JPanel(new BorderLayout(0, 6));
        authPanel.setBorder(new EmptyBorder(4, 4, 4, 4));
        JLabel authHeader = new JLabel("CLINICAL REPORT AUTHORIZATION (" + patientId + ")");
        authHeader.setFont(new Font("SansSerif", Font.BOLD, 13));
        authHeader.setForeground(PRIMARY_BLUE);
        JLabel authBody = new JLabel("<html>Session: <b>" + lastAnalyzedSessionId + "</b><br>"
                + "Assessment: <b>" + riskStatusTextLabel.getText() + "</b><br><br>"
                + "Authorize export of this official PDF report for Electronic Health Record (EHR) archive?</html>");
        authPanel.add(authHeader, BorderLayout.NORTH);
        authPanel.add(authBody, BorderLayout.CENTER);

        int doctorApproval = JOptionPane.showConfirmDialog(
                this,
                authPanel,
                "NeuroMonitor - Confirm PDF Clinical Report",
                JOptionPane.YES_NO_OPTION,
                JOptionPane.PLAIN_MESSAGE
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

                showDoctorBannerNotice(
                        "OFFICIAL PDF CLINICAL REPORT EXPORTED",
                        "Saved EHR report: " + fileToSave.getName(),
                        false
                );
            } catch (Exception ex) {
                showDoctorBannerNotice(
                        "PDF EXPORT ERROR",
                        "Failed to generate clinical PDF report: " + ex.getMessage(),
                        true
                );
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

    // --- INTERACTIVE ZOOMABLE, SCROLLABLE & FULL-SCREEN BIOSIGNAL VIEWER ---
    private static class SignalChartPanel extends JPanel {
        private List<SignalProcessor.ProcessedSample> samples = new ArrayList<>();
        private String patientTitle = "";
        private String sessionTitle = "";
        private int startIndex = 0;
        private int windowSize = 300;
        private int hoverX = -1;
        private int lastDragX = -1;
        private boolean updatingScrollBar = false;

        private final WaveformCanvas canvas;
        private final JScrollBar scrollBar;
        private final JLabel zoomInfoLabel;
        private final JLabel inspectorLabel;

        public SignalChartPanel(boolean allowFullScreenButton) {
            super(new BorderLayout(0, 0));
            setBackground(Color.WHITE);
            setBorder(new LineBorder(BORDER_GRAY, 1));

            // Clean two-row toolbar so zoom buttons NEVER collide with or cover text labels
            JPanel toolbar = new JPanel(new GridLayout(2, 1, 0, 3));
            toolbar.setBackground(INFO_BLUE_BG);
            toolbar.setBorder(BorderFactory.createCompoundBorder(
                    BorderFactory.createMatteBorder(0, 0, 1, 0, INFO_BLUE_BORDER),
                    new EmptyBorder(5, 8, 5, 8)
            ));

            JPanel buttonRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
            buttonRow.setOpaque(false);

            JButton zoomInBtn = createMiniButton("Zoom +");
            JButton zoomOutBtn = createMiniButton("Zoom -");
            JButton resetBtn = createMiniButton("Reset");

            zoomInBtn.addActionListener(e -> zoom(0.65));
            zoomOutBtn.addActionListener(e -> zoom(1.50));
            resetBtn.addActionListener(e -> resetView());

            zoomInfoLabel = new JLabel("Zoom: 1.0x");
            zoomInfoLabel.setFont(new Font("SansSerif", Font.BOLD, 11));
            zoomInfoLabel.setForeground(PRIMARY_BLUE);
            zoomInfoLabel.setBorder(new EmptyBorder(0, 4, 0, 8));

            buttonRow.add(zoomInBtn);
            buttonRow.add(zoomOutBtn);
            buttonRow.add(resetBtn);
            buttonRow.add(zoomInfoLabel);

            if (allowFullScreenButton) {
                JButton fullScreenBtn = createMiniButton("Full Screen Viewer");
                fullScreenBtn.setBackground(PRIMARY_BLUE);
                fullScreenBtn.setForeground(Color.WHITE);
                fullScreenBtn.setOpaque(true);
                fullScreenBtn.setBorderPainted(false);
                fullScreenBtn.addActionListener(e -> openFullScreenDialog());
                buttonRow.add(fullScreenBtn);
            }

            inspectorLabel = new JLabel("Move mouse over waveform to inspect values • Wheel/Buttons: Zoom • Drag: Pan");
            inspectorLabel.setFont(new Font("Monospaced", Font.PLAIN, 11));
            inspectorLabel.setForeground(PRIMARY_BLUE);
            inspectorLabel.setBorder(new EmptyBorder(0, 2, 0, 2));

            toolbar.add(buttonRow);
            toolbar.add(inspectorLabel);

            canvas = new WaveformCanvas();
            if (allowFullScreenButton) {
                canvas.addMouseListener(new MouseAdapter() {
                    @Override
                    public void mouseClicked(MouseEvent e) {
                        if (e.getClickCount() == 2 && !samples.isEmpty()) {
                            openFullScreenDialog();
                        }
                    }
                });
            }

            scrollBar = new JScrollBar(JScrollBar.HORIZONTAL, 0, 100, 0, 100);
            scrollBar.setEnabled(false);
            scrollBar.addAdjustmentListener(e -> {
                if (!updatingScrollBar && !samples.isEmpty()) {
                    startIndex = scrollBar.getValue();
                    canvas.repaint();
                }
            });

            add(toolbar, BorderLayout.NORTH);
            add(canvas, BorderLayout.CENTER);
            add(scrollBar, BorderLayout.SOUTH);
        }

        private void openFullScreenDialog() {
            if (samples == null || samples.isEmpty()) {
                JOptionPane.showMessageDialog(this,
                        "Select a session and click 'Analyze Selected Session' first.",
                        "No Waveform Loaded", JOptionPane.INFORMATION_MESSAGE);
                return;
            }

            Window owner = SwingUtilities.getWindowAncestor(this);
            JDialog dialog = new JDialog(owner,
                    "Full-Screen Clinical Waveform Inspector — " + patientTitle + " (" + sessionTitle + ")",
                    Dialog.ModalityType.MODELESS);
            dialog.setDefaultCloseOperation(JDialog.DISPOSE_ON_CLOSE);

            Dimension screen = Toolkit.getDefaultToolkit().getScreenSize();
            dialog.setSize((int) (screen.width * 0.94), (int) (screen.height * 0.88));
            dialog.setLocationRelativeTo(null);

            JPanel wrapper = new JPanel(new BorderLayout(0, 8));
            wrapper.setBackground(BG_LIGHT);
            wrapper.setBorder(new EmptyBorder(10, 12, 10, 12));

            JPanel topInfo = new JPanel(new BorderLayout());
            topInfo.setBackground(PRIMARY_BLUE);
            topInfo.setBorder(new EmptyBorder(10, 14, 10, 14));

            JLabel title = new JLabel("Expanded Clinical Signal Inspector  |  " + patientTitle + "  —  " + sessionTitle);
            title.setFont(new Font("SansSerif", Font.BOLD, 15));
            title.setForeground(Color.WHITE);

            JButton closeBtn = new JButton("Close Full Screen");
            closeBtn.setFont(new Font("SansSerif", Font.BOLD, 12));
            closeBtn.addActionListener(e -> dialog.dispose());

            topInfo.add(title, BorderLayout.WEST);
            topInfo.add(closeBtn, BorderLayout.EAST);

            SignalChartPanel expandedChart = new SignalChartPanel(false);
            expandedChart.setSessionContext(patientTitle, sessionTitle, new ArrayList<>(samples));

            wrapper.add(topInfo, BorderLayout.NORTH);
            wrapper.add(expandedChart, BorderLayout.CENTER);

            dialog.setContentPane(wrapper);
            dialog.setVisible(true);
        }

        private JButton createMiniButton(String text) {
            JButton b = new JButton(text);
            b.setFont(new Font("SansSerif", Font.BOLD, 11));
            b.setForeground(PRIMARY_BLUE);
            b.setMargin(new Insets(3, 8, 3, 8));
            b.setFocusPainted(false);
            b.setCursor(new Cursor(Cursor.HAND_CURSOR));
            return b;
        }

        public void setSessionContext(String patientId, String sessionId, List<SignalProcessor.ProcessedSample> samples) {
            this.patientTitle = (patientId != null) ? patientId : "";
            this.sessionTitle = (sessionId != null) ? sessionId : "";
            this.samples = (samples != null) ? samples : new ArrayList<>();
            resetView();
        }

        public void clearData() {
            this.samples = new ArrayList<>();
            this.patientTitle = "";
            this.sessionTitle = "";
            this.startIndex = 0;
            this.windowSize = 300;
            this.hoverX = -1;
            inspectorLabel.setText("Move mouse over waveform to inspect values • Wheel/Buttons: Zoom • Drag: Pan");
            zoomInfoLabel.setText("Zoom: 1.0x");
            scrollBar.setEnabled(false);
            canvas.repaint();
        }

        private void resetView() {
            if (samples.isEmpty()) {
                clearData();
                return;
            }
            windowSize = samples.size();
            startIndex = 0;
            syncScrollBar();
            canvas.repaint();
        }

        private void zoom(double factor) {
            if (samples.size() < 2) {
                return;
            }
            int centerIndex = startIndex + windowSize / 2;
            int minWindow = Math.min(40, samples.size());
            int newWindow = (int) Math.round(windowSize * factor);
            newWindow = Math.max(minWindow, Math.min(samples.size(), newWindow));

            windowSize = newWindow;
            startIndex = Math.max(0, Math.min(samples.size() - windowSize, centerIndex - windowSize / 2));
            syncScrollBar();
            canvas.repaint();
        }

        private void syncScrollBar() {
            if (samples.isEmpty()) {
                return;
            }
            updatingScrollBar = true;
            int total = samples.size();
            windowSize = Math.max(1, Math.min(total, windowSize));
            startIndex = Math.max(0, Math.min(total - windowSize, startIndex));

            scrollBar.setEnabled(windowSize < total);
            scrollBar.setValues(startIndex, windowSize, 0, total);
            scrollBar.setBlockIncrement(Math.max(1, windowSize / 2));
            scrollBar.setUnitIncrement(Math.max(1, windowSize / 15));

            double zoomFactor = (double) total / windowSize;
            zoomInfoLabel.setText(String.format(Locale.US, "Zoom: %.1fx", zoomFactor));
            updatingScrollBar = false;
        }

        private class WaveformCanvas extends JPanel {
            public WaveformCanvas() {
                setBackground(Color.WHITE);
                setCursor(new Cursor(Cursor.CROSSHAIR_CURSOR));

                addMouseWheelListener(e -> {
                    if (samples.size() < 2) return;
                    if (e.getWheelRotation() < 0) {
                        zoom(0.80);
                    } else {
                        zoom(1.25);
                    }
                });

                addMouseListener(new MouseAdapter() {
                    @Override
                    public void mousePressed(MouseEvent e) {
                        lastDragX = e.getX();
                    }

                    @Override
                    public void mouseExited(MouseEvent e) {
                        hoverX = -1;
                        if (!samples.isEmpty()) {
                            inspectorLabel.setText("Move mouse over waveform to inspect values • Wheel/Buttons: Zoom • Drag: Pan");
                        }
                        repaint();
                    }
                });

                addMouseMotionListener(new MouseMotionAdapter() {
                    @Override
                    public void mouseMoved(MouseEvent e) {
                        hoverX = e.getX();
                        repaint();
                    }

                    @Override
                    public void mouseDragged(MouseEvent e) {
                        if (samples.size() < 2 || windowSize >= samples.size()) {
                            return;
                        }
                        int dx = e.getX() - lastDragX;
                        lastDragX = e.getX();
                        int plotW = Math.max(1, getWidth() - 28);
                        int deltaSamples = (int) Math.round((-dx / (double) plotW) * windowSize);
                        if (deltaSamples != 0) {
                            startIndex = Math.max(0, Math.min(samples.size() - windowSize, startIndex + deltaSamples));
                            syncScrollBar();
                            hoverX = e.getX();
                            repaint();
                        }
                    }
                });
            }

            @Override
            protected void paintComponent(Graphics g) {
                super.paintComponent(g);
                Graphics2D g2 = (Graphics2D) g.create();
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
                    g2.dispose();
                    return;
                }

                int endIdx = Math.min(samples.size(), startIndex + windowSize);
                List<SignalProcessor.ProcessedSample> visible = samples.subList(startIndex, endIdx);
                if (visible.size() < 2) {
                    g2.dispose();
                    return;
                }

                int midY = h / 2;
                int padX = 14;
                int plotW = w - 2 * padX;

                // Divider line & vertical grid
                g2.setColor(new Color(225, 230, 238));
                g2.drawLine(10, midY, w - 10, midY);

                g2.setColor(new Color(241, 245, 249));
                for (int grid = 1; grid < 5; grid++) {
                    int gx = padX + (plotW * grid) / 5;
                    g2.drawLine(gx, 24, gx, h - 10);
                }

                double startSec = visible.get(0).elapsedMs / 1000.0;
                double endSec = visible.get(visible.size() - 1).elapsedMs / 1000.0;

                // Top header labels (protected from waveform overlap)
                g2.setFont(new Font("SansSerif", Font.BOLD, 11));
                g2.setColor(new Color(210, 35, 45));
                g2.drawString("ECG Signal (mV)", 14, 17);

                g2.setColor(PRIMARY_BLUE);
                g2.drawString("Accelerometer Magnitude SVM (g)", 14, midY + 17);

                g2.setFont(new Font("Monospaced", Font.PLAIN, 10));
                g2.setColor(new Color(100, 116, 139));
                String rangeStr = String.format(Locale.US, "Window: %.2fs - %.2fs (%d samples)",
                        startSec, endSec, visible.size());
                FontMetrics fm = g2.getFontMetrics();
                g2.drawString(rangeStr, Math.max(14, w - fm.stringWidth(rangeStr) - 14), 17);

                double minEcg = Double.MAX_VALUE, maxEcg = -Double.MAX_VALUE;
                double minSvm = Double.MAX_VALUE, maxSvm = -Double.MAX_VALUE;

                for (SignalProcessor.ProcessedSample s : visible) {
                    if (s.ecgMv < minEcg) minEcg = s.ecgMv;
                    if (s.ecgMv > maxEcg) maxEcg = s.ecgMv;
                    if (s.svm < minSvm) minSvm = s.svm;
                    if (s.svm > maxSvm) maxSvm = s.svm;
                }
                if (maxEcg - minEcg < 0.01) { maxEcg += 0.5; minEcg -= 0.5; }
                if (maxSvm - minSvm < 0.01) { maxSvm += 0.5; minSvm -= 0.5; }

                int ecgTop = 24;
                int ecgBot = midY - 8;
                int topH = Math.max(10, ecgBot - ecgTop);

                int svmTop = midY + 24;
                int svmBot = h - 8;
                int botH = Math.max(10, svmBot - svmTop);

                g2.setStroke(new BasicStroke(1.6f));

                // Clip ECG drawing strictly to its region
                Shape oldClip = g2.getClip();
                g2.setClip(padX, ecgTop, plotW, topH);
                g2.setColor(new Color(215, 40, 50));
                for (int i = 0; i < visible.size() - 1; i++) {
                    int x1 = padX + (int) ((double) i / (visible.size() - 1) * plotW);
                    int x2 = padX + (int) ((double) (i + 1) / (visible.size() - 1) * plotW);
                    double normEcg1 = (visible.get(i).ecgMv - minEcg) / (maxEcg - minEcg);
                    double normEcg2 = (visible.get(i + 1).ecgMv - minEcg) / (maxEcg - minEcg);
                    int yEcg1 = ecgBot - (int) (normEcg1 * topH);
                    int yEcg2 = ecgBot - (int) (normEcg2 * topH);
                    g2.drawLine(x1, yEcg1, x2, yEcg2);
                }

                // Clip SVM drawing strictly to its region
                g2.setClip(padX, svmTop, plotW, botH);
                g2.setColor(ACCENT_BLUE);
                for (int i = 0; i < visible.size() - 1; i++) {
                    int x1 = padX + (int) ((double) i / (visible.size() - 1) * plotW);
                    int x2 = padX + (int) ((double) (i + 1) / (visible.size() - 1) * plotW);
                    double normSvm1 = (visible.get(i).svm - minSvm) / (maxSvm - minSvm);
                    double normSvm2 = (visible.get(i + 1).svm - minSvm) / (maxSvm - minSvm);
                    int ySvm1 = svmBot - (int) (normSvm1 * botH);
                    int ySvm2 = svmBot - (int) (normSvm2 * botH);
                    g2.drawLine(x1, ySvm1, x2, ySvm2);
                }
                g2.setClip(oldClip);

                // Mouse crosshair cursor inspector
                if (hoverX >= padX && hoverX <= padX + plotW) {
                    double ratio = (double) (hoverX - padX) / plotW;
                    int idx = Math.max(0, Math.min(visible.size() - 1, (int) Math.round(ratio * (visible.size() - 1))));
                    SignalProcessor.ProcessedSample hovered = visible.get(idx);

                    int cx = padX + (int) ((double) idx / (visible.size() - 1) * plotW);
                    g2.setColor(new Color(25, 75, 145, 160));
                    g2.setStroke(new BasicStroke(1.0f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_BEVEL, 0, new float[]{4}, 0));
                    g2.drawLine(cx, 22, cx, h - 6);

                    double normEcg = (hovered.ecgMv - minEcg) / (maxEcg - minEcg);
                    int cyEcg = ecgBot - (int) (normEcg * topH);
                    g2.setColor(new Color(215, 40, 50));
                    g2.fillOval(cx - 4, cyEcg - 4, 8, 8);

                    double normSvm = (hovered.svm - minSvm) / (maxSvm - minSvm);
                    int cySvm = svmBot - (int) (normSvm * botH);
                    g2.setColor(ACCENT_BLUE);
                    g2.fillOval(cx - 4, cySvm - 4, 8, 8);

                    inspectorLabel.setText(String.format(Locale.US,
                            "Cursor: t = %.2fs  |  ECG = %+.2f mV  |  Accelerometer SVM = %.2f g",
                            hovered.elapsedMs / 1000.0, hovered.ecgMv, hovered.svm));
                }
                g2.dispose();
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