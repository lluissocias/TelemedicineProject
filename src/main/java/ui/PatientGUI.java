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
import java.util.Locale;
import java.util.Vector;
import hardware.BITalino;
import hardware.Frame;
import processing.SignalProcessor;

public class PatientGUI extends JFrame {

    private static final String SERVER_HOST = "localhost";
    private static final int SERVER_PORT = 9000;
    private static final DateTimeFormatter DATE_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    // 10-second sliding window parameters (500 samples at 50 Hz) + 11s minimum session lock
    private static final int WINDOW_SIZE_SAMPLES = 500;
    private static final int EVALUATION_STEP_SAMPLES = 50; // Evaluate every 1 second
    private static final int MIN_RECORDING_SECONDS = 11;

    // Medical application color palette (matching DoctorGUI)
    private static final Color PRIMARY_BLUE = new Color(25, 75, 145);
    private static final Color ACCENT_BLUE = new Color(37, 99, 235);
    private static final Color SUCCESS_GREEN = new Color(16, 130, 85);
    private static final Color DANGER_RED = new Color(200, 45, 50);
    private static final Color NEUTRAL_GRAY = new Color(100, 115, 135);
    private static final Color BG_LIGHT = new Color(243, 246, 251);
    private static final Color CARD_WHITE = Color.WHITE;
    private static final Color BORDER_GRAY = new Color(215, 222, 232);

    // CardLayout for single-window navigation (Login -> Portal)
    private final CardLayout cardLayout = new CardLayout();
    private final JPanel mainContainer = new JPanel(cardLayout);
    private static final String CARD_LOGIN = "LOGIN";
    private static final String CARD_PORTAL = "PORTAL";

    // Login components
    private JTextField loginIdInput;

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
    private JLabel statusLabel;
    private JLabel timerLabel;

    // Exit portal button
    private JButton closeAppButton;

    // Session control flags
    private volatile boolean isRecording = false;
    private volatile boolean emergencyDispatched = false;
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
        int width = Math.min((int) (screenSize.width * 0.9), 620);
        int height = Math.min((int) (screenSize.height * 0.9), 650);
        setSize(width, height);
        setMinimumSize(new Dimension(560, 590));
        setLocationRelativeTo(null);

        // Focus on the ID input field when the window opens
        SwingUtilities.invokeLater(() -> loginIdInput.requestFocusInWindow());
    }

    // --- SCREEN 1: INTEGRATED LOGIN VIEW ---

    private JPanel buildLoginScreen() {
        JPanel loginRoot = new JPanel(new BorderLayout());
        loginRoot.setBackground(BG_LIGHT);

        JPanel headerPanel = new JPanel(new BorderLayout());
        headerPanel.setBackground(PRIMARY_BLUE);
        headerPanel.setBorder(new EmptyBorder(14, 20, 14, 20));

        JLabel titleLabel = new JLabel("NeuroMonitor  |  Patient Portal");
        titleLabel.setForeground(Color.WHITE);
        titleLabel.setFont(new Font("SansSerif", Font.BOLD, 19));

        JLabel subtitleLabel = new JLabel("Secure Patient Session Authentication");
        subtitleLabel.setForeground(new Color(200, 220, 255));
        subtitleLabel.setFont(new Font("SansSerif", Font.PLAIN, 12));

        JPanel titleBox = new JPanel(new GridLayout(2, 1, 0, 2));
        titleBox.setOpaque(false);
        titleBox.add(titleLabel);
        titleBox.add(subtitleLabel);
        headerPanel.add(titleBox, BorderLayout.WEST);

        loginRoot.add(headerPanel, BorderLayout.NORTH);

        JPanel centerWrapper = new JPanel(new GridBagLayout());
        centerWrapper.setBackground(BG_LIGHT);

        JPanel loginCard = new JPanel();
        loginCard.setLayout(new BoxLayout(loginCard, BoxLayout.Y_AXIS));
        loginCard.setBackground(CARD_WHITE);
        loginCard.setBorder(BorderFactory.createCompoundBorder(
                new LineBorder(BORDER_GRAY, 1, true),
                new EmptyBorder(28, 32, 28, 32)
        ));

        JLabel cardTitle = new JLabel("Patient Authentication");
        cardTitle.setFont(new Font("SansSerif", Font.BOLD, 17));
        cardTitle.setForeground(PRIMARY_BLUE);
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

        JPanel buttonRow = new JPanel(new FlowLayout(FlowLayout.RIGHT, 10, 0));
        buttonRow.setOpaque(false);
        buttonRow.setAlignmentX(Component.LEFT_ALIGNMENT);

        JButton cancelBtn = createStyledButton("Cancel", NEUTRAL_GRAY);
        cancelBtn.addActionListener(e -> {
            dispose();
            System.exit(0);
        });

        JButton okBtn = createStyledButton("Access Portal", ACCENT_BLUE);
        okBtn.addActionListener(e -> handleLoginSubmit());

        buttonRow.add(cancelBtn);
        buttonRow.add(okBtn);

        loginCard.add(cardTitle);
        loginCard.add(Box.createVerticalStrut(10));
        loginCard.add(instructionLbl);
        loginCard.add(Box.createVerticalStrut(16));
        loginCard.add(loginIdInput);
        loginCard.add(Box.createVerticalStrut(20));
        loginCard.add(buttonRow);

        centerWrapper.add(loginCard);
        loginRoot.add(centerWrapper, BorderLayout.CENTER);

        return loginRoot;
    }

    private void handleLoginSubmit() {
        String raw = loginIdInput.getText().trim();
        if (!raw.matches("\\d+")) {
            JOptionPane.showMessageDialog(
                    this,
                    "Invalid Patient ID. Please enter numeric digits only (e.g., 01).",
                    "Authentication Error",
                    JOptionPane.WARNING_MESSAGE
            );
            loginIdInput.requestFocusInWindow();
            return;
        }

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

        // 1. Application header
        JPanel headerPanel = new JPanel(new BorderLayout());
        headerPanel.setBackground(PRIMARY_BLUE);
        headerPanel.setBorder(new EmptyBorder(14, 20, 14, 20));

        JLabel titleLabel = new JLabel("NeuroMonitor  |  Patient Portal");
        titleLabel.setForeground(Color.WHITE);
        titleLabel.setFont(new Font("SansSerif", Font.BOLD, 19));

        JLabel subtitleLabel = new JLabel("Daily Symptom Diary & Live Biosignal Transmission");
        subtitleLabel.setForeground(new Color(200, 220, 255));
        subtitleLabel.setFont(new Font("SansSerif", Font.PLAIN, 12));

        JPanel titleBox = new JPanel(new GridLayout(2, 1, 0, 2));
        titleBox.setOpaque(false);
        titleBox.add(titleLabel);
        titleBox.add(subtitleLabel);

        headerPanel.add(titleBox, BorderLayout.WEST);
        rootPanel.add(headerPanel, BorderLayout.NORTH);

        // Central content container
        JPanel contentPanel = new JPanel();
        contentPanel.setLayout(new BoxLayout(contentPanel, BoxLayout.Y_AXIS));
        contentPanel.setBackground(BG_LIGHT);
        contentPanel.setBorder(new EmptyBorder(14, 18, 16, 18));

        // 2. Active Patient Identity Title Banner
        JPanel patientBannerCard = new JPanel(new BorderLayout(10, 0));
        patientBannerCard.setBackground(CARD_WHITE);
        patientBannerCard.setBorder(BorderFactory.createCompoundBorder(
                new LineBorder(BORDER_GRAY, 1, true),
                new EmptyBorder(10, 16, 10, 16)
        ));

        patientTitleLabel = new JLabel("Active Patient Profile:  " + assignedPatientId);
        patientTitleLabel.setFont(new Font("SansSerif", Font.BOLD, 15));
        patientTitleLabel.setForeground(PRIMARY_BLUE);

        JLabel sessionStatusBadge = new JLabel("● Authenticated Session");
        sessionStatusBadge.setFont(new Font("SansSerif", Font.BOLD, 12));
        sessionStatusBadge.setForeground(SUCCESS_GREEN);

        patientBannerCard.add(patientTitleLabel, BorderLayout.WEST);
        patientBannerCard.add(sessionStatusBadge, BorderLayout.EAST);

        // 3. Patient Daily Journal Card
        JPanel journalCard = createSectionCard("1. Daily Symptom Diary (Quantified Self)");

        JPanel formGrid = new JPanel(new GridBagLayout());
        formGrid.setOpaque(false);
        GridBagConstraints gbc = new GridBagConstraints();
        gbc.insets = new Insets(6, 4, 6, 8);
        gbc.anchor = GridBagConstraints.WEST;
        gbc.fill = GridBagConstraints.HORIZONTAL;

        // Row 0: Pre-seizure Aura
        gbc.gridx = 0; gbc.gridy = 0; gbc.weightx = 0.35;
        formGrid.add(createFieldLabel("Pre-seizure Aura:"), gbc);
        gbc.gridx = 1; gbc.weightx = 0.65;
        auraCheckBox = new JCheckBox("Felt warning signs (aura)");
        auraCheckBox.setFont(new Font("SansSerif", Font.PLAIN, 13));
        auraCheckBox.setOpaque(false);
        formGrid.add(auraCheckBox, gbc);

        // Row 1: Sleep Duration
        gbc.gridx = 0; gbc.gridy = 1; gbc.weightx = 0.35;
        formGrid.add(createFieldLabel("Sleep Duration (hours):"), gbc);
        gbc.gridx = 1; gbc.weightx = 0.65;
        sleepSpinner = new JSpinner(new SpinnerNumberModel(7.0, 0.0, 16.0, 0.5));
        sleepSpinner.setFont(new Font("SansSerif", Font.PLAIN, 13));
        sleepSpinner.setPreferredSize(new Dimension(100, 30));
        formGrid.add(sleepSpinner, gbc);

        // Row 2: Stress Level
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

        // Row 3: Clinical Notes
        gbc.gridx = 0; gbc.gridy = 3; gbc.weightx = 0.35;
        formGrid.add(createFieldLabel("Notes / Triggers:"), gbc);
        gbc.gridx = 1; gbc.weightx = 0.65;
        notesField = new JTextField(18);
        notesField.setFont(new Font("SansSerif", Font.PLAIN, 13));
        notesField.setPreferredSize(new Dimension(180, 30));
        formGrid.add(notesField, gbc);

        journalCard.add(formGrid, BorderLayout.CENTER);

        JPanel sendBtnBar = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 4));
        sendBtnBar.setOpaque(false);
        sendSymptomsButton = createStyledButton("Send Symptoms to Hospital", ACCENT_BLUE);
        sendSymptomsButton.addActionListener(e -> onSendSymptomsClicked());
        sendBtnBar.add(sendSymptomsButton);
        journalCard.add(sendBtnBar, BorderLayout.SOUTH);

        // 4. Biosignal Telemetry Acquisition Card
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
        bitalinoRadio = new JRadioButton("Real BITalino Device (Bluetooth)");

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

        JPanel controlRow = new JPanel(new FlowLayout(FlowLayout.CENTER, 14, 8));
        controlRow.setOpaque(false);

        startRecordingButton = createStyledButton("Start Recording", SUCCESS_GREEN);
        stopRecordingButton = createStyledButton("Stop & Save Session", DANGER_RED);
        stopRecordingButton.setEnabled(false);

        startRecordingButton.addActionListener(e -> onStartRecordingClicked());
        stopRecordingButton.addActionListener(e -> onStopRecordingClicked());

        controlRow.add(startRecordingButton);
        controlRow.add(stopRecordingButton);

        JPanel statusRow = new JPanel(new BorderLayout(10, 0));
        statusRow.setBackground(new Color(248, 250, 252));
        statusRow.setBorder(BorderFactory.createCompoundBorder(
                new LineBorder(BORDER_GRAY, 1, true),
                new EmptyBorder(7, 14, 7, 14)
        ));

        statusLabel = new JLabel("Status: Idle — Ready to record");
        statusLabel.setFont(new Font("SansSerif", Font.BOLD, 12));
        statusLabel.setForeground(NEUTRAL_GRAY);

        timerLabel = new JLabel("00:00");
        timerLabel.setFont(new Font("Monospaced", Font.BOLD, 13));
        timerLabel.setForeground(PRIMARY_BLUE);

        statusRow.add(statusLabel, BorderLayout.WEST);
        statusRow.add(timerLabel, BorderLayout.EAST);

        sessionBody.add(modePanel);
        sessionBody.add(Box.createVerticalStrut(4));
        sessionBody.add(controlRow);
        sessionBody.add(Box.createVerticalStrut(4));
        sessionBody.add(statusRow);

        sessionCard.add(sessionBody, BorderLayout.CENTER);

        // 5. Footer
        JPanel footerPanel = new JPanel(new BorderLayout());
        footerPanel.setOpaque(false);
        footerPanel.setBorder(new EmptyBorder(4, 2, 0, 2));

        JLabel footerHint = new JLabel("Min Session: 11s (10s Alert Window)  |  Server: " + SERVER_HOST + ":" + SERVER_PORT);
        footerHint.setFont(new Font("SansSerif", Font.ITALIC, 11));
        footerHint.setForeground(NEUTRAL_GRAY);

        closeAppButton = createStyledButton("Exit Patient Portal", NEUTRAL_GRAY);
        closeAppButton.setFont(new Font("SansSerif", Font.BOLD, 12));
        closeAppButton.setBorder(new EmptyBorder(6, 14, 6, 14));
        closeAppButton.addActionListener(e -> onCloseAppClicked());

        footerPanel.add(footerHint, BorderLayout.WEST);
        footerPanel.add(closeAppButton, BorderLayout.EAST);

        contentPanel.add(patientBannerCard);
        contentPanel.add(Box.createVerticalStrut(10));
        contentPanel.add(journalCard);
        contentPanel.add(Box.createVerticalStrut(12));
        contentPanel.add(sessionCard);
        contentPanel.add(Box.createVerticalStrut(10));
        contentPanel.add(footerPanel);

        rootPanel.add(contentPanel, BorderLayout.CENTER);

        recordingTimer = new Timer(1000, e -> {
            elapsedSeconds++;
            int mins = elapsedSeconds / 60;
            int secs = elapsedSeconds % 60;
            timerLabel.setText(String.format("%02d:%02d", mins, secs));

            // Unlock Stop button only after MIN_RECORDING_SECONDS (11s)
            if (isRecording) {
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

    // --- UI STYLING HELPERS ---

    private JPanel createSectionCard(String title) {
        JPanel card = new JPanel(new BorderLayout(8, 8));
        card.setBackground(CARD_WHITE);
        card.setBorder(BorderFactory.createCompoundBorder(
                new LineBorder(BORDER_GRAY, 1, true),
                new EmptyBorder(12, 16, 12, 16)
        ));

        JLabel header = new JLabel(title);
        header.setFont(new Font("SansSerif", Font.BOLD, 14));
        header.setForeground(PRIMARY_BLUE);
        card.add(header, BorderLayout.NORTH);
        return card;
    }

    private JLabel createFieldLabel(String text) {
        JLabel label = new JLabel(text);
        label.setFont(new Font("SansSerif", Font.BOLD, 13));
        label.setForeground(new Color(45, 55, 72));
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
        btn.setBorder(new EmptyBorder(8, 18, 8, 18));
        return btn;
    }

    private void setControlsEnabledDuringRecording(boolean enabled) {
        startRecordingButton.setEnabled(enabled);
        // When recording starts, Stop button remains locked for the first 11 seconds
        stopRecordingButton.setEnabled(false);
        if (enabled) {
            stopRecordingButton.setText("Stop & Save Session");
        } else {
            stopRecordingButton.setText("Stop (" + MIN_RECORDING_SECONDS + "s)");
        }
        simulatedNormalRadio.setEnabled(enabled);
        simulatedSeizureRadio.setEnabled(enabled);
        bitalinoRadio.setEnabled(enabled);
    }

    // --- REAL-TIME SLIDING WINDOW SEIZURE DETECTION (10 SECONDS) ---

    private void evaluateSlidingWindow(LinkedList<SignalProcessor.ProcessedSample> window,
                                       String patientId, String sessionId) {
        if (emergencyDispatched || window.size() < WINDOW_SIZE_SAMPLES) {
            return;
        }

        SignalProcessor.SeizureReport liveReport = SignalProcessor.analyzeSession(new ArrayList<>(window));
        if ("HIGH".equalsIgnoreCase(liveReport.riskLevel)) {
            emergencyDispatched = true;
            String alertTime = getFormattedDateTime();

            String emergencyMsg = String.format(Locale.US, "EMERGENCY;%s;%s;%s;%.1f;%.3f",
                    patientId, sessionId, alertTime, liveReport.estimatedBpm, liveReport.stdDevSvm);
            sendSingleMessageToServer(emergencyMsg);

            SwingUtilities.invokeLater(() -> {
                Toolkit.getDefaultToolkit().beep();
                statusLabel.setText("EMERGENCY SENT! Seizure detected — Hospital & Caregiver alerted!");
                statusLabel.setForeground(DANGER_RED);
            });
        }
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
        currentSessionId = "SES_" + System.currentTimeMillis();
        isRecording = true;
        emergencyDispatched = false;
        elapsedSeconds = 0;
        timerLabel.setText("00:00");
        recordingTimer.start();

        setControlsEnabledDuringRecording(false);

        String modeLabel = bitalinoRadio.isSelected() ? "BITalino"
                : (simulatedSeizureRadio.isSelected() ? "Sim: Seizure" : "Sim: Normal");
        statusLabel.setText("Status: Recording (" + modeLabel + ")...");
        statusLabel.setForeground(simulatedSeizureRadio.isSelected() ? DANGER_RED : SUCCESS_GREEN);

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
        statusLabel.setForeground(NEUTRAL_GRAY);
    }

    private void onCloseAppClicked() {
        if (isRecording) {
            if (elapsedSeconds < MIN_RECORDING_SECONDS) {
                JOptionPane.showMessageDialog(
                        this,
                        "Please wait at least " + MIN_RECORDING_SECONDS + " seconds so the 10-second\n"
                                + "clinical detection window can complete before exiting.",
                        "Minimum Window Active",
                        JOptionPane.INFORMATION_MESSAGE
                );
                return;
            }
            int confirm = JOptionPane.showConfirmDialog(
                    this,
                    "A telemetry recording session is currently active.\n"
                            + "Stop recording, save data, and close the portal?",
                    "Confirm Exit",
                    JOptionPane.YES_NO_OPTION,
                    JOptionPane.WARNING_MESSAGE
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

                slidingWindow.addLast(new SignalProcessor.ProcessedSample(elapsedMs, ax, ay, az, svm, ecgMv));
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
            });
        }
    }

    private void runRealBitalinoAcquisition(String patientId, String sessionId) {
        BITalino bitalino = null;
        long sessionStartTime = System.currentTimeMillis();
        int sampleCounter = 0;
        LinkedList<SignalProcessor.ProcessedSample> slidingWindow = new LinkedList<>();

        try {
            bitalino = new BITalino();
            Vector<String> ports = bitalino.findDevices();
            if (ports.isEmpty()) {
                SwingUtilities.invokeLater(() -> {
                    JOptionPane.showMessageDialog(this,
                            "No paired BITalino device found. Switch to Simulated Mode or pair via Bluetooth.",
                            "Device Error",
                            JOptionPane.WARNING_MESSAGE);
                    onStopRecordingClicked();
                });
                return;
            }

            String rawPort = ports.firstElement();
            String port = rawPort.startsWith("/dev/") ? rawPort : "/dev/" + rawPort;

            System.out.println("[BITALINO] Connecting to: " + port);
            bitalino.open(port, 100);
            Thread.sleep(1500);
            bitalino.start(new int[]{0, 3, 4, 5});

            try (Socket socket = new Socket(SERVER_HOST, SERVER_PORT);
                 PrintWriter out = new PrintWriter(socket.getOutputStream(), true);
                 BufferedReader in = new BufferedReader(new InputStreamReader(socket.getInputStream()))) {

                while (isRecording) {
                    Frame[] frames = bitalino.read(10);
                    if (frames != null && frames.length > 0) {
                        for (Frame f : frames) {
                            long elapsedMs = System.currentTimeMillis() - sessionStartTime;

                            int ecgVal = f.analog[0];
                            int accXVal = f.analog[1];
                            int accYVal = f.analog[2];
                            int accZVal = f.analog[3];

                            String dataMessage = String.format("DATA;%s;%s;%d;%d;%d;%d;%d;%d",
                                    patientId, sessionId, elapsedMs, f.seq, accXVal, accYVal, accZVal, ecgVal);
                            out.println(dataMessage);
                            in.readLine();

                            double ax = SignalProcessor.rawToAccG(accXVal);
                            double ay = SignalProcessor.rawToAccG(accYVal);
                            double az = SignalProcessor.rawToAccG(accZVal);
                            double svm = SignalProcessor.computeSvm(ax, ay, az);
                            double ecgMv = SignalProcessor.rawToEcgMv(ecgVal);

                            slidingWindow.addLast(new SignalProcessor.ProcessedSample(elapsedMs, ax, ay, az, svm, ecgMv));
                            if (slidingWindow.size() > 1000) { // 10s at 100 Hz
                                slidingWindow.removeFirst();
                            }

                            sampleCounter++;
                            if (sampleCounter % 100 == 0 && slidingWindow.size() >= 1000) {
                                if (!emergencyDispatched) {
                                    SignalProcessor.SeizureReport liveReport = SignalProcessor.analyzeSession(new ArrayList<>(slidingWindow));
                                    if ("HIGH".equalsIgnoreCase(liveReport.riskLevel)) {
                                        emergencyDispatched = true;
                                        String emergencyMsg = String.format(Locale.US, "EMERGENCY;%s;%s;%s;%.1f;%.3f",
                                                patientId, sessionId, getFormattedDateTime(), liveReport.estimatedBpm, liveReport.stdDevSvm);
                                        sendSingleMessageToServer(emergencyMsg);
                                        SwingUtilities.invokeLater(() -> {
                                            Toolkit.getDefaultToolkit().beep();
                                            statusLabel.setText("EMERGENCY SENT! Seizure detected — Hospital alerted!");
                                            statusLabel.setForeground(DANGER_RED);
                                        });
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
                JOptionPane.showMessageDialog(this,
                        "Symptoms transmitted successfully!\nServer response: " + response,
                        "Transmission Success",
                        JOptionPane.INFORMATION_MESSAGE);
            }

        } catch (Exception ex) {
            System.err.println("[CLIENT ERROR] Connection failed: " + ex.getMessage());
            if (!message.startsWith("EMERGENCY")) {
                JOptionPane.showMessageDialog(this,
                        "Failed to connect to Hospital Server.\nMake sure the server is running on port " + SERVER_PORT,
                        "Connection Error",
                        JOptionPane.ERROR_MESSAGE);
            }
        }
    }

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> new PatientGUI().setVisible(true));
    }
}