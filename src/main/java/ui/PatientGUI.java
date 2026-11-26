package ui;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.border.LineBorder;
import java.awt.*;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.net.Socket;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedList;
import java.util.List;
import java.util.Locale;
import java.util.Vector;
import hardware.BITalino;
import hardware.Frame;
import processing.SignalProcessor;
import server.ConfigLoader;

public class PatientGUI extends JFrame {

    private static final String SERVER_HOST = ConfigLoader.getServerHost();
    private static final int SERVER_PORT = ConfigLoader.getServerPort();
    private static final DateTimeFormatter DATE_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    // 10-second sliding window parameters (500 samples at 50 Hz) + 11s minimum session lock
    private static final int WINDOW_SIZE_SAMPLES = 500;
    private static final int EVALUATION_STEP_SAMPLES = 50; // Evaluate every 1 second
    private static final int MIN_RECORDING_SECONDS = 11;
    private static final int MAX_RECORDING_SECONDS = 300; // 5 minutes maximum session duration

    // Sky-Blue / Cyan Patient Palette (distinct from DoctorGUI's deep navy blue)
    private static final Color PRIMARY_TEAL = new Color(14, 116, 144);     // Rich Teal-Cyan Header (#0E7490)
    private static final Color ACCENT_SKY = new Color(2, 132, 199);        // Bright Sky Blue Buttons (#0284C7)
    private static final Color BANNER_SKY_BG = new Color(224, 242, 254);   // Soft Sky Banner (#E0F2FE)
    private static final Color BANNER_SKY_BORDER = new Color(56, 189, 248);// Vivid Sky Border (#38BDF8)
    private static final Color SUCCESS_GREEN = new Color(16, 130, 85);
    private static final Color DANGER_RED = new Color(200, 45, 50);
    private static final Color DANGER_BG = new Color(254, 226, 226);
    private static final Color WARN_AMBER = new Color(217, 119, 6);
    private static final Color WARN_BG = new Color(254, 243, 199);
    private static final Color NEUTRAL_GRAY = new Color(100, 115, 135);
    private static final Color BG_LIGHT = new Color(240, 249, 255);        // Soft Ice-Sky Background (#F0F9FF)
    private static final Color CARD_WHITE = Color.WHITE;
    private static final Color BORDER_SKY = new Color(186, 230, 253);      // Light Sky Border (#BAE6FD)

    // CardLayout for single-window navigation (Login -> Portal)
    private final CardLayout cardLayout = new CardLayout();
    private final JPanel mainContainer = new JPanel(cardLayout);
    private static final String CARD_LOGIN = "LOGIN";
    private static final String CARD_PORTAL = "PORTAL";

    // Login components
    private JTextField loginIdInput;
    private JLabel loginFeedbackLabel;

    // Cohesive In-UI Patient Notification Banner
    private JPanel portalNoticeBanner;
    private JLabel portalNoticeTextLabel;
    private Timer noticeAutoHideTimer;

    // Locked patient ID assigned after login
    private String assignedPatientId = "PATIENT_01";
    private JLabel patientTitleLabel;

    // Daily journal input fields
    private JCheckBox auraCheckBox;
    private JSpinner sleepSpinner;
    private JSlider stressSlider;
    private JTextField notesField;
    private JButton sendSymptomsButton;

    // Recording session controls
    private JRadioButton simulatedNormalRadio;
    private JRadioButton simulatedSeizureRadio;
    private JRadioButton bitalinoRadio;
    private JButton startRecordingButton;
    private JButton stopRecordingButton;
    private JButton cancelFalseAlarmButton;
    private JLabel statusLabel;
    private JLabel timerLabel;
    private LiveSignalChartPanel liveChartPanel;

    // Exit portal button
    private JButton closeAppButton;

    // Session control flags
    private volatile boolean isRecording = false;
    private volatile boolean emergencyDispatched = false;
    private volatile long alarmCooldownUntilMs = 0L;
    private String currentSessionId = null;
    private Timer recordingTimer;
    private int elapsedSeconds = 0;

    public PatientGUI() {
        super("NeuroMonitor - Patient Telemonitoring Portal");
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);

        mainContainer.add(buildLoginScreen(), CARD_LOGIN);
        mainContainer.add(buildPortalScreen(), CARD_PORTAL);
        add(mainContainer);

        cardLayout.show(mainContainer, CARD_LOGIN);

        Dimension screenSize = Toolkit.getDefaultToolkit().getScreenSize();
        int width = Math.min((int) (screenSize.width * 0.9), 700);
        int height = Math.min((int) (screenSize.height * 0.92), 860);
        setSize(width, height);
        setMinimumSize(new Dimension(620, 760));
        setLocationRelativeTo(null);

        SwingUtilities.invokeLater(() -> loginIdInput.requestFocusInWindow());
    }

    // --- PROGRAMMATIC VECTOR LOGO (ZERO EXTERNAL ASSETS / COPYRIGHT SAFE) ---

    private static Icon createNeuroMonitorLogo(int size) {
        return new Icon() {
            @Override
            public void paintIcon(Component c, Graphics g, int x, int y) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

                g2.setColor(new Color(255, 255, 255, 42));
                g2.fillRoundRect(x, y, size, size, 12, 12);
                g2.setColor(BORDER_SKY);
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

                g2.setColor(new Color(253, 224, 71));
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

    // --- SCREEN 1: INTEGRATED LOGIN VIEW ---

    private JPanel buildLoginScreen() {
        JPanel loginRoot = new JPanel(new BorderLayout());
        loginRoot.setBackground(BG_LIGHT);

        JPanel headerPanel = new JPanel(new BorderLayout());
        headerPanel.setBackground(PRIMARY_TEAL);
        headerPanel.setBorder(new EmptyBorder(14, 20, 14, 20));

        JLabel logoLabel = new JLabel(createNeuroMonitorLogo(42));
        logoLabel.setBorder(new EmptyBorder(0, 0, 0, 14));

        JLabel titleLabel = new JLabel("NeuroMonitor  |  Patient Portal");
        titleLabel.setForeground(Color.WHITE);
        titleLabel.setFont(new Font("SansSerif", Font.BOLD, 19));

        JLabel subtitleLabel = new JLabel("Secure Patient Session Authentication");
        subtitleLabel.setForeground(new Color(207, 250, 254));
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

        loginRoot.add(headerPanel, BorderLayout.NORTH);

        JPanel centerWrapper = new JPanel(new GridBagLayout());
        centerWrapper.setBackground(BG_LIGHT);

        JPanel loginCard = new JPanel();
        loginCard.setLayout(new BoxLayout(loginCard, BoxLayout.Y_AXIS));
        loginCard.setBackground(CARD_WHITE);
        loginCard.setBorder(BorderFactory.createCompoundBorder(
                new LineBorder(BORDER_SKY, 1, true),
                new EmptyBorder(28, 32, 28, 32)
        ));

        JLabel cardTitle = new JLabel("Patient Authentication");
        cardTitle.setFont(new Font("SansSerif", Font.BOLD, 17));
        cardTitle.setForeground(PRIMARY_TEAL);
        cardTitle.setAlignmentX(Component.LEFT_ALIGNMENT);

        JLabel instructionLbl = new JLabel("<html>Enter your assigned numeric Patient ID (e.g., 1 or 01)<br>"
                + "to unlock your telemonitoring portal:</html>");
        instructionLbl.setFont(new Font("SansSerif", Font.PLAIN, 13));
        instructionLbl.setForeground(new Color(71, 85, 105));
        instructionLbl.setAlignmentX(Component.LEFT_ALIGNMENT);

        loginIdInput = new JTextField("01", 15);
        loginIdInput.setFont(new Font("SansSerif", Font.PLAIN, 15));
        loginIdInput.setMaximumSize(new Dimension(Integer.MAX_VALUE, 36));
        loginIdInput.setAlignmentX(Component.LEFT_ALIGNMENT);
        loginIdInput.addActionListener(e -> handleLoginSubmit());

        loginFeedbackLabel = new JLabel(" ");
        loginFeedbackLabel.setFont(new Font("SansSerif", Font.BOLD, 12));
        loginFeedbackLabel.setForeground(DANGER_RED);
        loginFeedbackLabel.setAlignmentX(Component.LEFT_ALIGNMENT);

        JPanel buttonRow = new JPanel(new FlowLayout(FlowLayout.RIGHT, 10, 0));
        buttonRow.setOpaque(false);
        buttonRow.setAlignmentX(Component.LEFT_ALIGNMENT);

        JButton cancelBtn = createStyledButton("Cancel", NEUTRAL_GRAY);
        cancelBtn.addActionListener(e -> {
            dispose();
            System.exit(0);
        });

        JButton okBtn = createStyledButton("Access Portal", ACCENT_SKY);
        okBtn.addActionListener(e -> handleLoginSubmit());

        buttonRow.add(cancelBtn);
        buttonRow.add(okBtn);

        loginCard.add(cardTitle);
        loginCard.add(Box.createVerticalStrut(10));
        loginCard.add(instructionLbl);
        loginCard.add(Box.createVerticalStrut(16));
        loginCard.add(loginIdInput);
        loginCard.add(Box.createVerticalStrut(8));
        loginCard.add(loginFeedbackLabel);
        loginCard.add(Box.createVerticalStrut(14));
        loginCard.add(buttonRow);

        centerWrapper.add(loginCard);
        loginRoot.add(centerWrapper, BorderLayout.CENTER);

        return loginRoot;
    }

    private void handleLoginSubmit() {
        String raw = loginIdInput.getText().trim();
        if (!raw.matches("\\d+")) {
            loginFeedbackLabel.setText("Invalid ID: please enter numeric digits only (e.g., 01).");
            loginIdInput.requestFocusInWindow();
            return;
        }

        loginFeedbackLabel.setText(" ");
        int num = Integer.parseInt(raw);
        assignedPatientId = String.format("PATIENT_%02d", num);
        patientTitleLabel.setText("Active Patient Profile:  " + assignedPatientId);
        setTitle("NeuroMonitor - Patient Portal (" + assignedPatientId + ")");

        cardLayout.show(mainContainer, CARD_PORTAL);
    }

    // --- SCREEN 2: PATIENT TELEMONITORING PORTAL VIEW ---

    private JPanel buildPortalScreen() {
        JPanel rootPanel = new JPanel(new BorderLayout(0, 0));
        rootPanel.setBackground(BG_LIGHT);

        JPanel headerPanel = new JPanel(new BorderLayout());
        headerPanel.setBackground(PRIMARY_TEAL);
        headerPanel.setBorder(new EmptyBorder(14, 20, 14, 20));

        JLabel logoLabel = new JLabel(createNeuroMonitorLogo(42));
        logoLabel.setBorder(new EmptyBorder(0, 0, 0, 14));

        JLabel titleLabel = new JLabel("NeuroMonitor  |  Patient Portal");
        titleLabel.setForeground(Color.WHITE);
        titleLabel.setFont(new Font("SansSerif", Font.BOLD, 19));

        JLabel subtitleLabel = new JLabel("Daily Symptom Diary & Live Biosignal Transmission");
        subtitleLabel.setForeground(new Color(207, 250, 254));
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

        JPanel contentPanel = new JPanel();
        contentPanel.setLayout(new BoxLayout(contentPanel, BoxLayout.Y_AXIS));
        contentPanel.setBackground(BG_LIGHT);
        contentPanel.setBorder(new EmptyBorder(12, 18, 14, 18));

        // Cohesive Sky-Blue Patient Notification Banner
        portalNoticeBanner = new JPanel(new BorderLayout(10, 0));
        portalNoticeBanner.setBackground(BANNER_SKY_BG);
        portalNoticeBanner.setBorder(BorderFactory.createCompoundBorder(
                new LineBorder(BANNER_SKY_BORDER, 1, true),
                new EmptyBorder(8, 14, 8, 14)
        ));
        portalNoticeBanner.setVisible(false);

        portalNoticeTextLabel = new JLabel(" ");
        portalNoticeTextLabel.setFont(new Font("SansSerif", Font.BOLD, 12));
        portalNoticeTextLabel.setForeground(PRIMARY_TEAL);

        JButton dismissBannerBtn = new JButton("×");
        dismissBannerBtn.setFont(new Font("SansSerif", Font.BOLD, 15));
        dismissBannerBtn.setForeground(PRIMARY_TEAL);
        dismissBannerBtn.setBorderPainted(false);
        dismissBannerBtn.setContentAreaFilled(false);
        dismissBannerBtn.setFocusPainted(false);
        dismissBannerBtn.setCursor(new Cursor(Cursor.HAND_CURSOR));
        dismissBannerBtn.addActionListener(e -> portalNoticeBanner.setVisible(false));

        portalNoticeBanner.add(portalNoticeTextLabel, BorderLayout.CENTER);
        portalNoticeBanner.add(dismissBannerBtn, BorderLayout.EAST);

        JPanel patientBannerCard = new JPanel(new BorderLayout(10, 0));
        patientBannerCard.setBackground(CARD_WHITE);
        patientBannerCard.setBorder(BorderFactory.createCompoundBorder(
                new LineBorder(BORDER_SKY, 1, true),
                new EmptyBorder(10, 16, 10, 16)
        ));

        patientTitleLabel = new JLabel("Active Patient Profile:  " + assignedPatientId);
        patientTitleLabel.setFont(new Font("SansSerif", Font.BOLD, 15));
        patientTitleLabel.setForeground(PRIMARY_TEAL);

        JLabel sessionStatusBadge = new JLabel("● Authenticated Session");
        sessionStatusBadge.setFont(new Font("SansSerif", Font.BOLD, 12));
        sessionStatusBadge.setForeground(ACCENT_SKY);

        patientBannerCard.add(patientTitleLabel, BorderLayout.WEST);
        patientBannerCard.add(sessionStatusBadge, BorderLayout.EAST);

        // SECTION 1: DAILY SYMPTOM DIARY (NO FALSE ALARM BUTTON HERE)
        JPanel journalCard = createSectionCard("1. Daily Symptom Diary (Quantified Self)");

        JPanel formGrid = new JPanel(new GridBagLayout());
        formGrid.setOpaque(false);
        GridBagConstraints gbc = new GridBagConstraints();
        gbc.insets = new Insets(5, 4, 5, 8);
        gbc.anchor = GridBagConstraints.WEST;
        gbc.fill = GridBagConstraints.HORIZONTAL;

        gbc.gridx = 0; gbc.gridy = 0; gbc.weightx = 0.35;
        formGrid.add(createFieldLabel("Pre-seizure Aura:"), gbc);
        gbc.gridx = 1; gbc.weightx = 0.65;
        auraCheckBox = new JCheckBox("Felt warning signs (aura)");
        auraCheckBox.setFont(new Font("SansSerif", Font.PLAIN, 13));
        auraCheckBox.setOpaque(false);
        formGrid.add(auraCheckBox, gbc);

        gbc.gridx = 0; gbc.gridy = 1; gbc.weightx = 0.35;
        formGrid.add(createFieldLabel("Sleep Duration (hours):"), gbc);
        gbc.gridx = 1; gbc.weightx = 0.65;
        sleepSpinner = new JSpinner(new SpinnerNumberModel(7.0, 0.0, 16.0, 0.5));
        sleepSpinner.setFont(new Font("SansSerif", Font.PLAIN, 13));
        sleepSpinner.setPreferredSize(new Dimension(100, 28));
        formGrid.add(sleepSpinner, gbc);

        gbc.gridx = 0; gbc.gridy = 2; gbc.weightx = 0.35;
        formGrid.add(createFieldLabel("Stress Level (1 - 5):"), gbc);
        gbc.gridx = 1; gbc.weightx = 0.65;
        stressSlider = new JSlider(1, 5, 3);
        stressSlider.setMajorTickSpacing(1);
        stressSlider.setPaintLabels(true);
        stressSlider.setPaintTicks(true);
        stressSlider.setOpaque(false);
        stressSlider.setFont(new Font("SansSerif", Font.PLAIN, 12));
        formGrid.add(stressSlider, gbc);

        gbc.gridx = 0; gbc.gridy = 3; gbc.weightx = 0.35;
        formGrid.add(createFieldLabel("Notes / Triggers:"), gbc);
        gbc.gridx = 1; gbc.weightx = 0.65;
        notesField = new JTextField(18);
        notesField.setFont(new Font("SansSerif", Font.PLAIN, 13));
        notesField.setPreferredSize(new Dimension(180, 28));
        formGrid.add(notesField, gbc);

        journalCard.add(formGrid, BorderLayout.CENTER);

        JPanel sendBtnBar = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 2));
        sendBtnBar.setOpaque(false);
        sendSymptomsButton = createStyledButton("Send Symptoms to Hospital", ACCENT_SKY);
        sendSymptomsButton.addActionListener(e -> onSendSymptomsClicked());
        sendBtnBar.add(sendSymptomsButton);
        journalCard.add(sendBtnBar, BorderLayout.SOUTH);

        // SECTION 2: LIVE TELEMETRY + AUTO-EMERGENCY + CANCEL FALSE ALARM BUTTON
        JPanel sessionCard = createSectionCard("2. Live Biosignal Telemetry & Auto-Emergency Detection");

        JPanel sessionBody = new JPanel();
        sessionBody.setLayout(new BoxLayout(sessionBody, BoxLayout.Y_AXIS));
        sessionBody.setOpaque(false);

        JPanel modePanel = new JPanel();
        modePanel.setLayout(new BoxLayout(modePanel, BoxLayout.Y_AXIS));
        modePanel.setOpaque(false);
        modePanel.setBorder(new EmptyBorder(2, 4, 4, 4));

        JLabel sourceTitle = createFieldLabel("Acquisition Source:");
        sourceTitle.setAlignmentX(Component.LEFT_ALIGNMENT);
        modePanel.add(sourceTitle);
        modePanel.add(Box.createVerticalStrut(4));

        simulatedNormalRadio = new JRadioButton("Simulated: Normal Resting Baseline (~72 BPM)", true);
        simulatedSeizureRadio = new JRadioButton("Simulated: Tonic-Clonic Seizure Event (~135 BPM)");
        bitalinoRadio = new JRadioButton("Real BITalino Device (Bluetooth: A2=ECG, A5=ACC)");

        Font radioFont = new Font("SansSerif", Font.PLAIN, 13);
        simulatedNormalRadio.setFont(radioFont);
        simulatedSeizureRadio.setFont(radioFont);
        bitalinoRadio.setFont(radioFont);

        simulatedNormalRadio.setOpaque(false);
        simulatedSeizureRadio.setOpaque(false);
        bitalinoRadio.setOpaque(false);

        simulatedNormalRadio.setAlignmentX(Component.LEFT_ALIGNMENT);
        simulatedSeizureRadio.setAlignmentX(Component.LEFT_ALIGNMENT);
        bitalinoRadio.setAlignmentX(Component.LEFT_ALIGNMENT);

        ButtonGroup group = new ButtonGroup();
        group.add(simulatedNormalRadio);
        group.add(simulatedSeizureRadio);
        group.add(bitalinoRadio);

        modePanel.add(simulatedNormalRadio);
        modePanel.add(simulatedSeizureRadio);
        modePanel.add(bitalinoRadio);

        JPanel controlRow = new JPanel(new FlowLayout(FlowLayout.CENTER, 10, 6));
        controlRow.setOpaque(false);

        startRecordingButton = createStyledButton("Start Recording", SUCCESS_GREEN);
        stopRecordingButton = createStyledButton("Stop & Save Session", DANGER_RED);
        stopRecordingButton.setEnabled(false);

        cancelFalseAlarmButton = createStyledButton("Cancel False Alarm (I'm OK)", NEUTRAL_GRAY);
        cancelFalseAlarmButton.setEnabled(false);
        cancelFalseAlarmButton.setToolTipText("Press if an alarm triggered due to sudden movement without a seizure");

        startRecordingButton.addActionListener(e -> onStartRecordingClicked());
        stopRecordingButton.addActionListener(e -> onStopRecordingClicked());
        cancelFalseAlarmButton.addActionListener(e -> onCancelFalseAlarmClicked());

        controlRow.add(startRecordingButton);
        controlRow.add(stopRecordingButton);
        controlRow.add(cancelFalseAlarmButton);

        JPanel statusRow = new JPanel(new BorderLayout(10, 0));
        statusRow.setBackground(BG_LIGHT);
        statusRow.setBorder(BorderFactory.createCompoundBorder(
                new LineBorder(BORDER_SKY, 1, true),
                new EmptyBorder(7, 14, 7, 14)
        ));

        statusLabel = new JLabel("Status: Idle — Ready to record");
        statusLabel.setFont(new Font("SansSerif", Font.BOLD, 12));
        statusLabel.setForeground(PRIMARY_TEAL);

        timerLabel = new JLabel("00:00");
        timerLabel.setFont(new Font("Monospaced", Font.BOLD, 13));
        timerLabel.setForeground(PRIMARY_TEAL);

        statusRow.add(statusLabel, BorderLayout.WEST);
        statusRow.add(timerLabel, BorderLayout.EAST);

        liveChartPanel = new LiveSignalChartPanel();
        liveChartPanel.setPreferredSize(new Dimension(520, 150));
        liveChartPanel.setMinimumSize(new Dimension(300, 130));

        sessionBody.add(modePanel);
        sessionBody.add(Box.createVerticalStrut(4));
        sessionBody.add(controlRow);
        sessionBody.add(Box.createVerticalStrut(4));
        sessionBody.add(statusRow);
        sessionBody.add(Box.createVerticalStrut(8));
        sessionBody.add(liveChartPanel);

        sessionCard.add(sessionBody, BorderLayout.CENTER);

        JPanel footerPanel = new JPanel(new BorderLayout());
        footerPanel.setOpaque(false);
        footerPanel.setBorder(new EmptyBorder(4, 2, 0, 2));

        JLabel footerHint = new JLabel("Session Limits: Min 11s / Max 5m (10s Alert Window)  |  Server: " + SERVER_HOST + ":" + SERVER_PORT);        footerHint.setFont(new Font("SansSerif", Font.ITALIC, 11));
        footerHint.setForeground(PRIMARY_TEAL);

        closeAppButton = createStyledButton("Exit Patient Portal", PRIMARY_TEAL);
        closeAppButton.setFont(new Font("SansSerif", Font.BOLD, 12));
        closeAppButton.setBorder(new EmptyBorder(6, 14, 6, 14));
        closeAppButton.addActionListener(e -> onCloseAppClicked());

        footerPanel.add(footerHint, BorderLayout.WEST);
        footerPanel.add(closeAppButton, BorderLayout.EAST);

        contentPanel.add(portalNoticeBanner);
        contentPanel.add(Box.createVerticalStrut(8));
        contentPanel.add(patientBannerCard);
        contentPanel.add(Box.createVerticalStrut(10));
        contentPanel.add(journalCard);
        contentPanel.add(Box.createVerticalStrut(10));
        contentPanel.add(sessionCard);
        contentPanel.add(Box.createVerticalStrut(8));
        contentPanel.add(footerPanel);

        rootPanel.add(contentPanel, BorderLayout.CENTER);

        recordingTimer = new Timer(1000, e -> {
            elapsedSeconds++;
            int mins = elapsedSeconds / 60;
            int secs = elapsedSeconds % 60;
            timerLabel.setText(String.format("%02d:%02d", mins, secs));

            if (isRecording) {
                if (elapsedSeconds >= MAX_RECORDING_SECONDS) {
                    onStopRecordingClicked();
                    statusLabel.setText("Status: Auto-saved (Max duration " + MAX_RECORDING_SECONDS + "s reached)");
                    showPatientBanner(
                            "Maximum recording duration (" + (MAX_RECORDING_SECONDS / 60)
                                    + " min) reached — Session automatically stopped and saved to Hospital Server.",
                            "WARN",
                            false
                    );
                    return;
                }

                int remaining = MIN_RECORDING_SECONDS - elapsedSeconds;
                if (remaining > 0) {
                    stopRecordingButton.setEnabled(false);
                    stopRecordingButton.setText("Stop (" + remaining + "s)");
                } else if (!stopRecordingButton.isEnabled()) {
                    stopRecordingButton.setEnabled(true);
                    stopRecordingButton.setText("Stop & Save Session");
                }
            }
        });

        return rootPanel;
    }

    // --- COHESIVE SKY-BLUE PATIENT NOTIFICATION BANNER HELPER ---

    private void showPatientBanner(String message, String type, boolean autoHide) {
        if (noticeAutoHideTimer != null && noticeAutoHideTimer.isRunning()) {
            noticeAutoHideTimer.stop();
        }

        if ("ERROR".equalsIgnoreCase(type)) {
            portalNoticeBanner.setBackground(DANGER_BG);
            portalNoticeBanner.setBorder(BorderFactory.createCompoundBorder(
                    new LineBorder(DANGER_RED, 1, true),
                    new EmptyBorder(8, 14, 8, 14)
            ));
            portalNoticeTextLabel.setForeground(DANGER_RED);
        } else if ("WARN".equalsIgnoreCase(type)) {
            portalNoticeBanner.setBackground(WARN_BG);
            portalNoticeBanner.setBorder(BorderFactory.createCompoundBorder(
                    new LineBorder(WARN_AMBER, 1, true),
                    new EmptyBorder(8, 14, 8, 14)
            ));
            portalNoticeTextLabel.setForeground(WARN_AMBER);
        } else {
            portalNoticeBanner.setBackground(BANNER_SKY_BG);
            portalNoticeBanner.setBorder(BorderFactory.createCompoundBorder(
                    new LineBorder(BANNER_SKY_BORDER, 1, true),
                    new EmptyBorder(8, 14, 8, 14)
            ));
            portalNoticeTextLabel.setForeground(PRIMARY_TEAL);
        }

        portalNoticeTextLabel.setText(message);
        portalNoticeBanner.setVisible(true);
        portalNoticeBanner.revalidate();

        if (autoHide) {
            noticeAutoHideTimer = new Timer(5000, e -> portalNoticeBanner.setVisible(false));
            noticeAutoHideTimer.setRepeats(false);
            noticeAutoHideTimer.start();
        }
    }

    // --- LIVE ECG & ACCELEROMETER WAVEFORM PANEL ---

    private static class LiveSignalChartPanel extends JPanel {
        private final List<SignalProcessor.ProcessedSample> buffer = new ArrayList<>();

        public LiveSignalChartPanel() {
            setBackground(Color.WHITE);
            setBorder(new LineBorder(BORDER_SKY, 1));
        }

        public synchronized void addSample(SignalProcessor.ProcessedSample sample) {
            buffer.add(sample);
            if (buffer.size() > 350) {
                buffer.remove(0);
            }
            repaint();
        }

        public synchronized void clearData() {
            buffer.clear();
            repaint();
        }

        @Override
        protected synchronized void paintComponent(Graphics g) {
            super.paintComponent(g);
            Graphics2D g2 = (Graphics2D) g;
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

            int w = getWidth();
            int h = getHeight();

            if (buffer.size() < 2) {
                g2.setColor(PRIMARY_TEAL);
                g2.setFont(new Font("SansSerif", Font.ITALIC, 12));
                String placeholder = "Live ECG (mV) & Accelerometer SVM (g) will plot here during recording";
                FontMetrics fm = g2.getFontMetrics();
                int textX = Math.max(10, (w - fm.stringWidth(placeholder)) / 2);
                g2.drawString(placeholder, textX, h / 2);
                return;
            }

            int midY = h / 2;
            g2.setColor(BANNER_SKY_BG);
            g2.drawLine(10, midY, w - 10, midY);

            g2.setFont(new Font("SansSerif", Font.BOLD, 10));
            g2.setColor(new Color(210, 35, 45));
            g2.drawString("ECG Signal (mV)", 12, 14);

            g2.setColor(ACCENT_SKY);
            g2.drawString("Accelerometer Magnitude SVM (g)", 12, midY + 14);

            double minEcg = Double.MAX_VALUE, maxEcg = -Double.MAX_VALUE;
            double minSvm = Double.MAX_VALUE, maxSvm = -Double.MAX_VALUE;
            for (SignalProcessor.ProcessedSample s : buffer) {
                if (s.ecgMv < minEcg) minEcg = s.ecgMv;
                if (s.ecgMv > maxEcg) maxEcg = s.ecgMv;
                if (s.svm < minSvm) minSvm = s.svm;
                if (s.svm > maxSvm) maxSvm = s.svm;
            }
            if (maxEcg - minEcg < 0.01) { maxEcg += 0.5; minEcg -= 0.5; }
            if (maxSvm - minSvm < 0.01) { maxSvm += 0.5; minSvm -= 0.5; }

            int padX = 12;
            int plotW = w - 2 * padX;
            int topH = midY - 22;
            int botH = (h - midY) - 22;

            g2.setStroke(new BasicStroke(1.5f));
            for (int i = 0; i < buffer.size() - 1; i++) {
                int x1 = padX + (int) ((double) i / (buffer.size() - 1) * plotW);
                int x2 = padX + (int) ((double) (i + 1) / (buffer.size() - 1) * plotW);

                double nE1 = (buffer.get(i).ecgMv - minEcg) / (maxEcg - minEcg);
                double nE2 = (buffer.get(i + 1).ecgMv - minEcg) / (maxEcg - minEcg);
                g2.setColor(new Color(215, 40, 50));
                g2.drawLine(x1, (midY - 5) - (int) (nE1 * topH), x2, (midY - 5) - (int) (nE2 * topH));

                double nS1 = (buffer.get(i).svm - minSvm) / (maxSvm - minSvm);
                double nS2 = (buffer.get(i + 1).svm - minSvm) / (maxSvm - minSvm);
                g2.setColor(ACCENT_SKY);
                g2.drawLine(x1, (h - 5) - (int) (nS1 * botH), x2, (h - 5) - (int) (nS2 * botH));
            }
        }
    }

    // --- UI STYLING HELPERS ---

    private JPanel createSectionCard(String title) {
        JPanel card = new JPanel(new BorderLayout(8, 8));
        card.setBackground(CARD_WHITE);
        card.setBorder(BorderFactory.createCompoundBorder(
                new LineBorder(BORDER_SKY, 1, true),
                new EmptyBorder(10, 16, 10, 16)
        ));

        JLabel header = new JLabel(title);
        header.setFont(new Font("SansSerif", Font.BOLD, 14));
        header.setForeground(PRIMARY_TEAL);
        card.add(header, BorderLayout.NORTH);
        return card;
    }

    private JLabel createFieldLabel(String text) {
        JLabel label = new JLabel(text);
        label.setFont(new Font("SansSerif", Font.BOLD, 13));
        label.setForeground(new Color(15, 76, 92));
        return label;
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
        btn.setBorder(new EmptyBorder(8, 16, 8, 16));
        return btn;
    }

    private void setControlsEnabledDuringRecording(boolean enabled) {
        startRecordingButton.setEnabled(enabled);
        stopRecordingButton.setEnabled(false);
        if (enabled) {
            stopRecordingButton.setText("Stop & Save Session");
            setFalseAlarmButtonActive(false);
        } else {
            stopRecordingButton.setText("Stop (" + MIN_RECORDING_SECONDS + "s)");
        }
        simulatedNormalRadio.setEnabled(enabled);
        simulatedSeizureRadio.setEnabled(enabled);
        bitalinoRadio.setEnabled(enabled);
    }

    private void setFalseAlarmButtonActive(boolean active) {
        cancelFalseAlarmButton.setEnabled(active);
        cancelFalseAlarmButton.setBackground(active ? WARN_AMBER : NEUTRAL_GRAY);
    }

    // --- PATIENT FALSE-ALARM CANCELLATION ---

    private void onCancelFalseAlarmClicked() {
        if (!emergencyDispatched) {
            return;
        }

        JPanel confirmPanel = new JPanel(new BorderLayout(0, 6));
        JLabel title = new JLabel("Confirm False Alarm Cancellation (" + assignedPatientId + ")");
        title.setFont(new Font("SansSerif", Font.BOLD, 13));
        title.setForeground(WARN_AMBER);
        JLabel body = new JLabel("<html>Are you sure no seizure occurred and you want to cancel the emergency alarm?<br>"
                + "A self-report notice will be sent to the Hospital Server.</html>");
        confirmPanel.add(title, BorderLayout.NORTH);
        confirmPanel.add(body, BorderLayout.CENTER);

        int confirm = JOptionPane.showConfirmDialog(
                this,
                confirmPanel,
                "NeuroMonitor - Confirm False Alarm Cancellation",
                JOptionPane.YES_NO_OPTION,
                JOptionPane.WARNING_MESSAGE
        );
        if (confirm != JOptionPane.YES_OPTION) {
            return;
        }

        emergencyDispatched = false;
        // 10-second grace period so residual movement doesn't immediately re-trigger
        alarmCooldownUntilMs = System.currentTimeMillis() + 10_000L;
        setFalseAlarmButtonActive(false);

        String cancelTime = getFormattedDateTime();
        statusLabel.setText("Status: Alarm cancelled by patient — Monitoring resumed");
        statusLabel.setForeground(SUCCESS_GREEN);
        showPatientBanner(
                "False alarm cancelled at " + cancelTime + " — Hospital notified that patient is conscious and safe.",
                "WARN",
                true
        );

        if (currentSessionId != null) {
            String noteMsg = String.format(Locale.US,
                    "ADD_CLINICAL_NOTE;%s;%s;%s;[PATIENT SELF-REPORT] False alarm cancelled by patient (sudden movement/agitation - no seizure).",
                    assignedPatientId, currentSessionId, cancelTime);
            new Thread(() -> sendSingleMessageToServer(noteMsg)).start();
        }
    }

    // --- REAL-TIME SLIDING WINDOW SEIZURE DETECTION (10 SECONDS) ---

    private void evaluateSlidingWindow(LinkedList<SignalProcessor.ProcessedSample> window,
                                       String patientId, String sessionId) {
        if (emergencyDispatched || window.size() < WINDOW_SIZE_SAMPLES) {
            return;
        }
        if (System.currentTimeMillis() < alarmCooldownUntilMs) {
            return;
        }

        SignalProcessor.SeizureReport liveReport = SignalProcessor.analyzeSession(new ArrayList<>(window));
        if ("HIGH".equalsIgnoreCase(liveReport.riskLevel)) {
            triggerEmergencyAlert(patientId, sessionId, liveReport);
        }
    }

    private void triggerEmergencyAlert(String patientId, String sessionId, SignalProcessor.SeizureReport liveReport) {
        emergencyDispatched = true;
        String alertTime = getFormattedDateTime();

        String emergencyMsg = String.format(Locale.US, "EMERGENCY;%s;%s;%s;%.1f;%.3f",
                patientId, sessionId, alertTime, liveReport.estimatedBpm, liveReport.stdDevSvm);
        sendSingleMessageToServer(emergencyMsg);

        SwingUtilities.invokeLater(() -> {
            Toolkit.getDefaultToolkit().beep();
            setFalseAlarmButtonActive(true);
            statusLabel.setText("EMERGENCY SENT! Press 'Cancel False Alarm' if you are OK");
            statusLabel.setForeground(DANGER_RED);
            showPatientBanner(
                    String.format(Locale.US, "EMERGENCY ALERT DISPATCHED  |  HR: %.1f BPM, Movement StdDev: %.3f g — Press 'Cancel False Alarm (I'm OK)' if false!",
                            liveReport.estimatedBpm, liveReport.stdDevSvm),
                    "ERROR",
                    false
            );
        });
    }

    // --- NETWORK AND ACQUISITION LOGIC ---

    private static String getFormattedDateTime() {
        return LocalDateTime.now().format(DATE_FORMATTER);
    }

    private void onSendSymptomsClicked() {
        boolean aura = auraCheckBox.isSelected();
        double sleep = (Double) sleepSpinner.getValue();
        int stress = stressSlider.getValue();
        String notes = notesField.getText().trim();
        if (notes.isEmpty()) {
            notes = "None";
        }
        notes = notes.replace(";", ",");

        String formattedDate = getFormattedDateTime();
        String protocolMessage = String.format(Locale.US, "SYMPTOMS;%s;%s;%b;%.1f;%d;%s",
                assignedPatientId, formattedDate, aura, sleep, stress, notes);

        sendSingleMessageToServer(protocolMessage);
    }

    private void onStartRecordingClicked() {
        currentSessionId = "SES_" + assignedPatientId + "_" + System.currentTimeMillis();
        isRecording = true;
        emergencyDispatched = false;
        alarmCooldownUntilMs = 0L;
        elapsedSeconds = 0;
        timerLabel.setText("00:00");
        liveChartPanel.clearData();
        recordingTimer.start();

        setControlsEnabledDuringRecording(false);

        String modeLabel = bitalinoRadio.isSelected() ? "BITalino"
                : (simulatedSeizureRadio.isSelected() ? "Sim: Seizure" : "Sim: Normal");
        statusLabel.setText("Status: Recording (" + modeLabel + ")...");
        statusLabel.setForeground(simulatedSeizureRadio.isSelected() ? DANGER_RED : SUCCESS_GREEN);
        showPatientBanner("Telemetry session " + currentSessionId + " active (" + modeLabel + ") — Streaming biosignals...", "INFO", true);

        final boolean isSeizureSim = simulatedSeizureRadio.isSelected();
        final boolean isBitalino = bitalinoRadio.isSelected();

        new Thread(() -> {
            String startTime = getFormattedDateTime();
            sendSingleMessageToServer("START_SESSION;" + assignedPatientId + ";" + currentSessionId + ";" + startTime);

            if (!isBitalino) {
                runSimulatedAcquisition(assignedPatientId, currentSessionId, isSeizureSim);
            } else {
                runRealBitalinoAcquisition(assignedPatientId, currentSessionId);
            }
        }).start();
    }

    private void onStopRecordingClicked() {
        isRecording = false;
        recordingTimer.stop();

        String endTime = getFormattedDateTime();
        sendSingleMessageToServer("END_SESSION;" + assignedPatientId + ";" + currentSessionId + ";" + endTime);

        setControlsEnabledDuringRecording(true);
        statusLabel.setText("Status: Saved (" + currentSessionId + ")");
        statusLabel.setForeground(PRIMARY_TEAL);
        showPatientBanner("Telemetry session " + currentSessionId + " saved safely to Hospital Server.", "INFO", true);
    }

    private void onCloseAppClicked() {
        if (isRecording) {
            if (elapsedSeconds < MIN_RECORDING_SECONDS) {
                showPatientBanner(
                        "Please wait at least " + MIN_RECORDING_SECONDS + "s so the 10s seizure detection window can complete.",
                        "WARN",
                        true
                );
                return;
            }
            JPanel confirmPanel = new JPanel(new BorderLayout(0, 6));
            JLabel title = new JLabel("Active Telemetry Session (" + assignedPatientId + ")");
            title.setFont(new Font("SansSerif", Font.BOLD, 13));
            title.setForeground(PRIMARY_TEAL);
            JLabel body = new JLabel("Stop recording, save session data, and exit the Patient Portal?");
            confirmPanel.add(title, BorderLayout.NORTH);
            confirmPanel.add(body, BorderLayout.CENTER);

            int confirm = JOptionPane.showConfirmDialog(
                    this,
                    confirmPanel,
                    "NeuroMonitor - Exit Patient Portal",
                    JOptionPane.YES_NO_OPTION,
                    JOptionPane.PLAIN_MESSAGE
            );
            if (confirm != JOptionPane.YES_OPTION) {
                return;
            }
            onStopRecordingClicked();
        }

        sendSingleMessageToServer("LOGOUT;" + assignedPatientId);
        dispose();
        System.exit(0);
    }

    private void runSimulatedAcquisition(String patientId, String sessionId, boolean seizureMode) {
        int seq = 0;
        int sampleCounter = 0;
        long sessionStartTime = System.currentTimeMillis();
        final int sampleIntervalMs = 20; // 50 Hz

        LinkedList<SignalProcessor.ProcessedSample> slidingWindow = new LinkedList<>();

        try (Socket socket = new Socket(SERVER_HOST, SERVER_PORT);
             PrintWriter out = new PrintWriter(socket.getOutputStream(), true);
             BufferedReader in = new BufferedReader(new InputStreamReader(socket.getInputStream()))) {

            while (isRecording) {
                long elapsedMs = System.currentTimeMillis() - sessionStartTime;
                double tSec = elapsedMs / 1000.0;

                double hrHz = seizureMode ? 2.25 : 1.20;
                double beatPhase = (tSec * hrHz) % 1.0;

                int simulatedEcg = 512 + (int) (Math.random() * 8 - 4);
                if (beatPhase < 0.06) {
                    simulatedEcg += 25;
                } else if (beatPhase >= 0.12 && beatPhase < 0.15) {
                    simulatedEcg -= 35;
                } else if (beatPhase >= 0.15 && beatPhase < 0.20) {
                    simulatedEcg += 260;
                } else if (beatPhase >= 0.20 && beatPhase < 0.24) {
                    simulatedEcg -= 60;
                } else if (beatPhase >= 0.32 && beatPhase < 0.44) {
                    simulatedEcg += 45;
                }

                int simulatedAccX;
                int simulatedAccY;
                int simulatedAccZ;

                if (seizureMode) {
                    double tremorWave = Math.sin(2.0 * Math.PI * 5.0 * tSec);
                    simulatedAccX = 512 + (int) (95 * tremorWave + (Math.random() * 20 - 10));
                    simulatedAccY = 512 + (int) (85 * Math.cos(2.0 * Math.PI * 5.0 * tSec) + (Math.random() * 20 - 10));
                    simulatedAccZ = 615 + (int) (110 * tremorWave + (Math.random() * 20 - 10));
                } else {
                    simulatedAccX = 512 + (int) (Math.random() * 6 - 3);
                    simulatedAccY = 512 + (int) (Math.random() * 6 - 3);
                    simulatedAccZ = 615 + (int) (Math.random() * 6 - 3);
                }

                String dataMessage = String.format("DATA;%s;%s;%d;%d;%d;%d;%d;%d",
                        patientId, sessionId, elapsedMs, seq, simulatedAccX, simulatedAccY, simulatedAccZ, simulatedEcg);

                out.println(dataMessage);
                in.readLine();

                double ax = SignalProcessor.rawToAccG(simulatedAccX);
                double ay = SignalProcessor.rawToAccG(simulatedAccY);
                double az = SignalProcessor.rawToAccG(simulatedAccZ);
                double svm = SignalProcessor.computeSvm(ax, ay, az);
                double ecgMv = SignalProcessor.rawToEcgMv(simulatedEcg);

                SignalProcessor.ProcessedSample sample =
                        new SignalProcessor.ProcessedSample(elapsedMs, ax, ay, az, svm, ecgMv);
                slidingWindow.addLast(sample);
                liveChartPanel.addSample(sample);

                if (slidingWindow.size() > WINDOW_SIZE_SAMPLES) {
                    slidingWindow.removeFirst();
                }

                sampleCounter++;
                if (sampleCounter % EVALUATION_STEP_SAMPLES == 0) {
                    evaluateSlidingWindow(slidingWindow, patientId, sessionId);
                }

                seq = (seq + 1) % 16;
                Thread.sleep(sampleIntervalMs);
            }
        } catch (Exception ex) {
            System.err.println("[CLIENT SIMULATOR ERROR] " + ex.getMessage());
            SwingUtilities.invokeLater(() -> {
                isRecording = false;
                recordingTimer.stop();
                setControlsEnabledDuringRecording(true);
                statusLabel.setText("Status: Connection lost during simulation");
                statusLabel.setForeground(DANGER_RED);
                showPatientBanner("Connection lost to Hospital Server during telemetry stream.", "ERROR", false);
            });
        }
    }

    private void runRealBitalinoAcquisition(String patientId, String sessionId) {
        BITalino bitalino = null;
        long sessionStartTime = System.currentTimeMillis();
        int sampleCounter = 0;
        int samplingHz = ConfigLoader.getBitalinoSamplingHz();
        int windowSamples = samplingHz * 10;
        LinkedList<SignalProcessor.ProcessedSample> slidingWindow = new LinkedList<>();

        try {
            bitalino = new BITalino();
            String configuredPort = ConfigLoader.getBitalinoPort();
            String rawPort;

            if ("auto".equalsIgnoreCase(configuredPort) || configuredPort.isEmpty()) {
                Vector<String> ports = bitalino.findDevices();
                if (ports.isEmpty()) {
                    SwingUtilities.invokeLater(() -> {
                        showPatientBanner(
                                "No paired BITalino Bluetooth device found. Pair device or select Simulated Mode.",
                                "WARN",
                                false
                        );
                        onStopRecordingClicked();
                    });
                    return;
                }
                rawPort = ports.firstElement();
            } else {
                rawPort = configuredPort;
            }

            String port = rawPort.startsWith("/dev/") || rawPort.contains(":") ? rawPort : "/dev/" + rawPort;

            System.out.println("[BITALINO] Connecting to: " + port + " at " + samplingHz + " Hz");
            bitalino.open(port, samplingHz);
            Thread.sleep(1500);

            // Board Kit Hardware Mapping:
            // Channel A2 (index 1) = ECG sensor
            // Channel A5 (index 4) = On-board Accelerometer (ACC)
            bitalino.start(new int[]{1, 4});

            try (Socket socket = new Socket(SERVER_HOST, SERVER_PORT);
                 PrintWriter out = new PrintWriter(socket.getOutputStream(), true);
                 BufferedReader in = new BufferedReader(new InputStreamReader(socket.getInputStream()))) {

                while (isRecording) {
                    Frame[] frames = bitalino.read(10);
                    if (frames != null && frames.length > 0) {
                        for (Frame f : frames) {
                            long elapsedMs = System.currentTimeMillis() - sessionStartTime;

                            int ecgVal = f.analog[0];   // A2 (ECG)
                            int accXVal = 512;          // 0.0 g baseline
                            int accYVal = 512;          // 0.0 g baseline
                            int accZVal = f.analog[1];  // A5 (On-board ACC)

                            String dataMessage = String.format("DATA;%s;%s;%d;%d;%d;%d;%d;%d",
                                    patientId, sessionId, elapsedMs, f.seq, accXVal, accYVal, accZVal, ecgVal);
                            out.println(dataMessage);
                            in.readLine();

                            double ax = SignalProcessor.rawToAccG(accXVal);
                            double ay = SignalProcessor.rawToAccG(accYVal);
                            double az = SignalProcessor.rawToAccG(accZVal);
                            double svm = SignalProcessor.computeSvm(ax, ay, az);
                            double ecgMv = SignalProcessor.rawToEcgMv(ecgVal);

                            SignalProcessor.ProcessedSample sample =
                                    new SignalProcessor.ProcessedSample(elapsedMs, ax, ay, az, svm, ecgMv);
                            slidingWindow.addLast(sample);
                            liveChartPanel.addSample(sample);

                            if (slidingWindow.size() > windowSamples) {
                                slidingWindow.removeFirst();
                            }

                            sampleCounter++;
                            if (sampleCounter % samplingHz == 0 && slidingWindow.size() >= windowSamples) {
                                if (!emergencyDispatched && System.currentTimeMillis() >= alarmCooldownUntilMs) {
                                    SignalProcessor.SeizureReport liveReport = SignalProcessor.analyzeSession(new ArrayList<>(slidingWindow));
                                    if ("HIGH".equalsIgnoreCase(liveReport.riskLevel)) {
                                        triggerEmergencyAlert(patientId, sessionId, liveReport);
                                    }
                                }
                            }
                        }
                    }
                }
            }

            bitalino.stop();

        } catch (Exception ex) {
            System.err.println("[BITALINO ACQUISITION ERROR] " + ex.getMessage());
            SwingUtilities.invokeLater(() -> {
                isRecording = false;
                recordingTimer.stop();
                statusLabel.setText("Status: Error during BITalino acquisition");
                statusLabel.setForeground(DANGER_RED);
                setControlsEnabledDuringRecording(true);
                showPatientBanner("BITalino acquisition error: " + ex.getMessage(), "ERROR", false);
            });
        } finally {
            if (bitalino != null) {
                try {
                    bitalino.close();
                } catch (Exception ignored) {}
            }
        }
    }

    private void sendSingleMessageToServer(String message) {
        try (Socket socket = new Socket(SERVER_HOST, SERVER_PORT);
             PrintWriter out = new PrintWriter(socket.getOutputStream(), true);
             BufferedReader in = new BufferedReader(new InputStreamReader(socket.getInputStream()))) {

            out.println(message);
            out.flush();
            String response = in.readLine();
            System.out.println("[CLIENT] Server response: " + response);

            if (message.startsWith("SYMPTOMS")) {
                showPatientBanner(
                        "Daily symptom diary transmitted to Hospital Server (" + response + ").",
                        "INFO",
                        true
                );
            }

        } catch (Exception ex) {
            System.err.println("[CLIENT ERROR] Connection failed: " + ex.getMessage());
            if (!message.startsWith("EMERGENCY")) {
                showPatientBanner(
                        "Cannot reach Hospital Server (" + SERVER_HOST + ":" + SERVER_PORT + "). Ensure HospitalServer is running.",
                        "ERROR",
                        false
                );
            }
        }
    }

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> new PatientGUI().setVisible(true));
    }
}