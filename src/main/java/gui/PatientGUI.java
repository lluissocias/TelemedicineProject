package gui;

import logic.PatientLogic;
import processing.SignalProcessor;
import server.ConfigLoader;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.border.LineBorder;
import java.awt.*;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
/**
 * Swing-based patient portal for the NeuroMonitor epilepsy telemonitoring platform.
 * <p>
 * Provides numeric patient authentication, a daily symptom diary form, live ECG
 * and accelerometer (SVM) waveform plotting, BITalino/simulated acquisition controls,
 * and real-time emergency alert and false-alarm cancellation workflows.
 */
public class PatientGUI extends JFrame {

    // ---------------- COLORS ----------------

    private static final Color PRIMARY_TEAL = new Color(14, 116, 144);
    private static final Color ACCENT_SKY = new Color(2, 132, 199);
    private static final Color BANNER_SKY_BG = new Color(224, 242, 254);
    private static final Color BANNER_SKY_BORDER = new Color(56, 189, 248);
    private static final Color SUCCESS_GREEN = new Color(16, 130, 85);
    private static final Color DANGER_RED = new Color(200, 45, 50);
    private static final Color DANGER_BG = new Color(254, 226, 226);
    private static final Color WARN_AMBER = new Color(217, 119, 6);
    private static final Color WARN_BG = new Color(254, 243, 199);
    private static final Color NEUTRAL_GRAY = new Color(100, 115, 135);
    private static final Color BG_LIGHT = new Color(240, 249, 255);
    private static final Color CARD_WHITE = Color.WHITE;
    private static final Color BORDER_SKY = new Color(186, 230, 253);

    // ---------------- NAVIGATION ----------------

    private final CardLayout cardLayout = new CardLayout();
    private final JPanel mainContainer = new JPanel(cardLayout);

    private static final String CARD_LOGIN = "LOGIN";
    private static final String CARD_PORTAL = "PORTAL";

    // ---------------- LOGIC & STATE ----------------

    private final PatientLogic logic;
    private boolean isLoggedIn = false;
    private boolean isClosing = false;

    // ---------------- LOGIN COMPONENTS ----------------

    private JTextField loginIdInput;
    private JLabel loginFeedbackLabel;

    // ---------------- PORTAL COMPONENTS ----------------

    private JLabel patientTitleLabel;

    private JPanel portalNoticeBanner;
    private JLabel portalNoticeTextLabel;

    private JCheckBox auraCheckBox;
    private JSpinner sleepSpinner;
    private JSlider stressSlider;
    private JTextField notesField;

    private JRadioButton simulatedNormalRadio;
    private JRadioButton simulatedSeizureRadio;
    private JRadioButton bitalinoRadio;

    private JButton startRecordingButton;
    private JButton stopRecordingButton;
    private JButton cancelFalseAlarmButton;
    private JButton switchPatientButton;
    private JButton closeAppButton;

    private JLabel statusLabel;
    private JLabel timerLabel;

    private LiveSignalChartPanel liveChartPanel;

    private Timer recordingTimer;
    private int elapsedSeconds = 0;

    // ---------------- CONSTRUCTOR ----------------
    /**
     * Initializes the patient portal window, binds it to a {@link PatientLogic}
     * controller, builds the login and portal cards, and displays the authentication screen.
     */
    public PatientGUI() {

        super("NeuroMonitor - Patient Telemonitoring Portal");

        logic = new PatientLogic(this);

        setDefaultCloseOperation(JFrame.DO_NOTHING_ON_CLOSE);
        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                handleCloseApp();
            }
        });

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

        SwingUtilities.invokeLater(
                () -> loginIdInput.requestFocusInWindow()
        );
    }

    // ---------------- LOGO ----------------

    private static Icon createNeuroMonitorLogo(int size) {

        return new Icon() {

            @Override
            public void paintIcon(Component c, Graphics g, int x, int y) {

                Graphics2D g2 = (Graphics2D) g.create();

                g2.setRenderingHint(
                        RenderingHints.KEY_ANTIALIASING,
                        RenderingHints.VALUE_ANTIALIAS_ON
                );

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

                g2.setStroke(new BasicStroke(
                        2.2f,
                        BasicStroke.CAP_ROUND,
                        BasicStroke.JOIN_ROUND
                ));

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

    // ---------------- HEADER ----------------

    private JPanel createHeader(String subtitle) {

        JPanel headerPanel = new JPanel(new BorderLayout());

        headerPanel.setBackground(PRIMARY_TEAL);
        headerPanel.setBorder(new EmptyBorder(14, 20, 14, 20));

        JLabel logoLabel = new JLabel(createNeuroMonitorLogo(42));
        logoLabel.setBorder(new EmptyBorder(0, 0, 0, 14));

        JLabel titleLabel = new JLabel(
                "NeuroMonitor  |  Patient Portal"
        );

        titleLabel.setForeground(Color.WHITE);
        titleLabel.setFont(new Font("SansSerif", Font.BOLD, 19));

        JLabel subtitleLabel = new JLabel(subtitle);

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

        return headerPanel;
    }

    // ---------------- LOGIN SCREEN ----------------

    private JPanel buildLoginScreen() {

        JPanel loginRoot = new JPanel(new BorderLayout());
        loginRoot.setBackground(BG_LIGHT);

        loginRoot.add(
                createHeader("Secure Patient Session Authentication"),
                BorderLayout.NORTH
        );

        JPanel centerWrapper = new JPanel(new GridBagLayout());
        centerWrapper.setBackground(BG_LIGHT);

        JPanel loginCard = new JPanel();

        loginCard.setLayout(new BoxLayout(loginCard, BoxLayout.Y_AXIS));
        loginCard.setBackground(CARD_WHITE);

        loginCard.setBorder(
                BorderFactory.createCompoundBorder(
                        new LineBorder(BORDER_SKY, 1, true),
                        new EmptyBorder(28, 32, 28, 32)
                )
        );

        JLabel cardTitle = new JLabel("Patient Authentication");

        cardTitle.setFont(new Font("SansSerif", Font.BOLD, 17));
        cardTitle.setForeground(PRIMARY_TEAL);
        cardTitle.setAlignmentX(Component.LEFT_ALIGNMENT);

        JLabel instructionLbl = new JLabel(
                "<html>Enter your assigned numeric Patient ID (e.g., 1 or 01)<br>" +
                        "to unlock your telemonitoring portal:</html>"
        );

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

        JPanel buttonRow = new JPanel(
                new FlowLayout(FlowLayout.RIGHT, 10, 0)
        );

        buttonRow.setOpaque(false);
        buttonRow.setAlignmentX(Component.LEFT_ALIGNMENT);

        JButton cancelBtn = createStyledButton("Cancel", NEUTRAL_GRAY);

        cancelBtn.addActionListener(e -> handleCloseApp());

        JButton okBtn = createStyledButton(
                "Access Portal",
                ACCENT_SKY
        );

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

        if (!logic.login(raw)) {

            loginFeedbackLabel.setText(
                    "Invalid ID: please enter numeric digits only (e.g., 01)."
            );

            loginIdInput.requestFocusInWindow();

            return;
        }

        isLoggedIn = true;
        loginFeedbackLabel.setText(" ");

        String patientId = logic.getAssignedPatientId();

        patientTitleLabel.setText(
                "Active Patient Profile:  " + patientId
        );

        setTitle("NeuroMonitor - Patient Portal (" + patientId + ")");

        cardLayout.show(mainContainer, CARD_PORTAL);
    }

    // ---------------- PORTAL SCREEN ----------------

    private JPanel buildPortalScreen() {

        JPanel rootPanel = new JPanel(new BorderLayout());
        rootPanel.setBackground(BG_LIGHT);

        rootPanel.add(
                createHeader("Daily Symptom Diary & Live Biosignal Transmission"),
                BorderLayout.NORTH
        );

        JPanel contentPanel = new JPanel();

        contentPanel.setLayout(
                new BoxLayout(contentPanel, BoxLayout.Y_AXIS)
        );

        contentPanel.setBackground(BG_LIGHT);
        contentPanel.setBorder(new EmptyBorder(12, 18, 14, 18));

        // Notification banner

        portalNoticeBanner = new JPanel(new BorderLayout(10, 0));

        portalNoticeBanner.setBackground(BANNER_SKY_BG);

        portalNoticeBanner.setBorder(
                BorderFactory.createCompoundBorder(
                        new LineBorder(BANNER_SKY_BORDER, 1, true),
                        new EmptyBorder(8, 14, 8, 14)
                )
        );

        portalNoticeBanner.setVisible(false);

        portalNoticeTextLabel = new JLabel(" ");

        portalNoticeTextLabel.setFont(
                new Font("SansSerif", Font.BOLD, 12)
        );

        portalNoticeTextLabel.setForeground(PRIMARY_TEAL);

        JButton dismissBannerBtn = new JButton("×");

        dismissBannerBtn.setFont(new Font("SansSerif", Font.BOLD, 15));
        dismissBannerBtn.setForeground(PRIMARY_TEAL);
        dismissBannerBtn.setBorderPainted(false);
        dismissBannerBtn.setContentAreaFilled(false);
        dismissBannerBtn.setFocusPainted(false);
        dismissBannerBtn.setCursor(
                new Cursor(Cursor.HAND_CURSOR)
        );

        dismissBannerBtn.addActionListener(
                e -> portalNoticeBanner.setVisible(false)
        );

        portalNoticeBanner.add(
                portalNoticeTextLabel,
                BorderLayout.CENTER
        );

        portalNoticeBanner.add(
                dismissBannerBtn,
                BorderLayout.EAST
        );

        // Patient information card

        JPanel patientBannerCard = new JPanel(new BorderLayout(10, 0));

        patientBannerCard.setBackground(CARD_WHITE);

        patientBannerCard.setBorder(
                BorderFactory.createCompoundBorder(
                        new LineBorder(BORDER_SKY, 1, true),
                        new EmptyBorder(10, 16, 10, 16)
                )
        );

        patientTitleLabel = new JLabel(
                "Active Patient Profile:  " +
                        logic.getAssignedPatientId()
        );

        patientTitleLabel.setFont(
                new Font("SansSerif", Font.BOLD, 15)
        );

        patientTitleLabel.setForeground(PRIMARY_TEAL);

        JLabel sessionStatusBadge = new JLabel(
                "● Authenticated Session"
        );

        sessionStatusBadge.setFont(
                new Font("SansSerif", Font.BOLD, 12)
        );

        sessionStatusBadge.setForeground(ACCENT_SKY);

        patientBannerCard.add(
                patientTitleLabel,
                BorderLayout.WEST
        );

        patientBannerCard.add(
                sessionStatusBadge,
                BorderLayout.EAST
        );

        // Section 1: symptom diary

        JPanel journalCard = createSectionCard(
                "1. Daily Symptom Diary (Quantified Self)"
        );

        JPanel formGrid = new JPanel(new GridBagLayout());
        formGrid.setOpaque(false);

        GridBagConstraints gbc = new GridBagConstraints();

        gbc.insets = new Insets(5, 4, 5, 8);
        gbc.anchor = GridBagConstraints.WEST;
        gbc.fill = GridBagConstraints.HORIZONTAL;

        gbc.gridx = 0;
        gbc.gridy = 0;
        gbc.weightx = 0.35;

        formGrid.add(
                createFieldLabel("Pre-seizure Aura:"),
                gbc
        );

        gbc.gridx = 1;
        gbc.weightx = 0.65;

        auraCheckBox = new JCheckBox(
                "Felt warning signs (aura)"
        );

        auraCheckBox.setFont(
                new Font("SansSerif", Font.PLAIN, 13)
        );

        auraCheckBox.setOpaque(false);

        formGrid.add(auraCheckBox, gbc);

        gbc.gridx = 0;
        gbc.gridy = 1;
        gbc.weightx = 0.35;

        formGrid.add(
                createFieldLabel("Sleep Duration (hours):"),
                gbc
        );

        gbc.gridx = 1;
        gbc.weightx = 0.65;

        sleepSpinner = new JSpinner(
                new SpinnerNumberModel(7.0, 0.0, 16.0, 0.5)
        );

        sleepSpinner.setFont(
                new Font("SansSerif", Font.PLAIN, 13)
        );

        sleepSpinner.setPreferredSize(new Dimension(100, 28));

        formGrid.add(sleepSpinner, gbc);

        gbc.gridx = 0;
        gbc.gridy = 2;
        gbc.weightx = 0.35;

        formGrid.add(
                createFieldLabel("Stress Level (1 - 5):"),
                gbc
        );

        gbc.gridx = 1;
        gbc.weightx = 0.65;

        stressSlider = new JSlider(1, 5, 3);

        stressSlider.setMajorTickSpacing(1);
        stressSlider.setPaintLabels(true);
        stressSlider.setPaintTicks(true);
        stressSlider.setOpaque(false);

        stressSlider.setFont(
                new Font("SansSerif", Font.PLAIN, 12)
        );

        formGrid.add(stressSlider, gbc);

        gbc.gridx = 0;
        gbc.gridy = 3;
        gbc.weightx = 0.35;

        formGrid.add(
                createFieldLabel("Notes / Triggers:"),
                gbc
        );

        gbc.gridx = 1;
        gbc.weightx = 0.65;

        notesField = new JTextField(18);

        notesField.setFont(
                new Font("SansSerif", Font.PLAIN, 13)
        );

        notesField.setPreferredSize(new Dimension(180, 28));

        formGrid.add(notesField, gbc);

        journalCard.add(formGrid, BorderLayout.CENTER);

        JPanel sendBtnBar = new JPanel(
                new FlowLayout(FlowLayout.RIGHT, 0, 2)
        );

        sendBtnBar.setOpaque(false);

        JButton sendSymptomsButton = createStyledButton(
                "Send Symptoms to Hospital",
                ACCENT_SKY
        );

        sendSymptomsButton.addActionListener(e ->
                logic.sendSymptoms(
                        auraCheckBox.isSelected(),
                        (Double) sleepSpinner.getValue(),
                        stressSlider.getValue(),
                        notesField.getText()
                )
        );

        sendBtnBar.add(sendSymptomsButton);

        journalCard.add(sendBtnBar, BorderLayout.SOUTH);

        // Section 2: telemetry

        JPanel sessionCard = createSectionCard(
                "2. Live Biosignal Telemetry & Auto-Emergency Detection"
        );

        JPanel sessionBody = new JPanel();

        sessionBody.setLayout(
                new BoxLayout(sessionBody, BoxLayout.Y_AXIS)
        );

        sessionBody.setOpaque(false);

        JPanel modePanel = new JPanel();

        modePanel.setLayout(
                new BoxLayout(modePanel, BoxLayout.Y_AXIS)
        );

        modePanel.setOpaque(false);

        modePanel.setBorder(
                new EmptyBorder(2, 4, 4, 4)
        );

        JLabel sourceTitle = createFieldLabel(
                "Acquisition Source:"
        );

        sourceTitle.setAlignmentX(Component.LEFT_ALIGNMENT);

        modePanel.add(sourceTitle);
        modePanel.add(Box.createVerticalStrut(4));

        simulatedNormalRadio = new JRadioButton(
                "Simulated: Normal Resting Baseline (~72 BPM)",
                true
        );

        simulatedSeizureRadio = new JRadioButton(
                "Simulated: Tonic-Clonic Seizure Event (~135 BPM)"
        );

        bitalinoRadio = new JRadioButton(
                "Real BITalino Device (Bluetooth: A2=ECG, A5=ACC)"
        );

        Font radioFont = new Font(
                "SansSerif",
                Font.PLAIN,
                13
        );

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

        // Recording buttons

        JPanel controlRow = new JPanel(
                new FlowLayout(FlowLayout.CENTER, 10, 6)
        );

        controlRow.setOpaque(false);

        startRecordingButton = createStyledButton(
                "Start Recording",
                SUCCESS_GREEN
        );

        stopRecordingButton = createStyledButton(
                "Stop & Save Session",
                DANGER_RED
        );

        stopRecordingButton.setEnabled(false);

        cancelFalseAlarmButton = createStyledButton(
                "Cancel False Alarm (I'm OK)",
                NEUTRAL_GRAY
        );

        cancelFalseAlarmButton.setEnabled(false);

        cancelFalseAlarmButton.setToolTipText(
                "Press if an alarm triggered due to sudden movement without a seizure"
        );

        startRecordingButton.addActionListener(e ->
                logic.startRecording(
                        simulatedSeizureRadio.isSelected(),
                        bitalinoRadio.isSelected()
                )
        );

        stopRecordingButton.addActionListener(e ->
                handleStopRecording()
        );

        cancelFalseAlarmButton.addActionListener(e ->
                handleCancelFalseAlarm()
        );

        controlRow.add(startRecordingButton);
        controlRow.add(stopRecordingButton);
        controlRow.add(cancelFalseAlarmButton);

        // Status and timer

        JPanel statusRow = new JPanel(
                new BorderLayout(10, 0)
        );

        statusRow.setBackground(BG_LIGHT);

        statusRow.setBorder(
                BorderFactory.createCompoundBorder(
                        new LineBorder(BORDER_SKY, 1, true),
                        new EmptyBorder(7, 14, 7, 14)
                )
        );

        statusLabel = new JLabel(
                "Status: Idle — Ready to record"
        );

        statusLabel.setFont(
                new Font("SansSerif", Font.BOLD, 12)
        );

        statusLabel.setForeground(PRIMARY_TEAL);

        timerLabel = new JLabel("00:00");

        timerLabel.setFont(
                new Font("Monospaced", Font.BOLD, 13)
        );

        timerLabel.setForeground(PRIMARY_TEAL);

        statusRow.add(statusLabel, BorderLayout.WEST);
        statusRow.add(timerLabel, BorderLayout.EAST);

        // Live chart

        liveChartPanel = new LiveSignalChartPanel();

        liveChartPanel.setPreferredSize(
                new Dimension(520, 150)
        );

        liveChartPanel.setMinimumSize(
                new Dimension(300, 130)
        );

        sessionBody.add(modePanel);
        sessionBody.add(Box.createVerticalStrut(4));
        sessionBody.add(controlRow);
        sessionBody.add(Box.createVerticalStrut(4));
        sessionBody.add(statusRow);
        sessionBody.add(Box.createVerticalStrut(8));
        sessionBody.add(liveChartPanel);

        sessionCard.add(sessionBody, BorderLayout.CENTER);

        // Footer

        JPanel footerPanel = new JPanel(new BorderLayout(8, 0));

        footerPanel.setOpaque(false);

        footerPanel.setBorder(
                new EmptyBorder(4, 2, 0, 2)
        );

        JLabel footerHint = new JLabel(
                "Limits: 11s–5m | Server: " +
                        ConfigLoader.getServerHost() + ":" +
                        ConfigLoader.getServerPort()
        );

        footerHint.setFont(
                new Font("SansSerif", Font.ITALIC, 11)
        );

        footerHint.setForeground(PRIMARY_TEAL);

        switchPatientButton = createStyledButton(
                "Switch Patient",
                ACCENT_SKY
        );

        switchPatientButton.setFont(
                new Font("SansSerif", Font.BOLD, 12)
        );

        switchPatientButton.setBorder(
                new EmptyBorder(6, 12, 6, 12)
        );

        switchPatientButton.setToolTipText(
                "Switch patient profile while keeping the BITalino Bluetooth link open"
        );

        switchPatientButton.addActionListener(e ->
                handleSwitchPatient()
        );

        closeAppButton = createStyledButton(
                "Exit Patient Portal",
                PRIMARY_TEAL
        );

        closeAppButton.setFont(
                new Font("SansSerif", Font.BOLD, 12)
        );

        closeAppButton.setBorder(
                new EmptyBorder(6, 14, 6, 14)
        );

        closeAppButton.addActionListener(e ->
                handleCloseApp()
        );

        JPanel footerButtons = new JPanel(
                new FlowLayout(FlowLayout.RIGHT, 8, 0)
        );
        footerButtons.setOpaque(false);
        footerButtons.add(switchPatientButton);
        footerButtons.add(closeAppButton);

        footerPanel.add(footerHint, BorderLayout.WEST);
        footerPanel.add(footerButtons, BorderLayout.EAST);

        // Assemble content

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

        // Recording timer

        recordingTimer = new Timer(1000, e ->
                logic.updateElapsedTime()
        );

        return rootPanel;
    }

    // ---------------- RECORDING & NAVIGATION EVENTS ----------------

    private void handleStopRecording() {

        if (logic.getElapsedSeconds() <
                logic.getMinRecordingSeconds()) {
            return;
        }

        logic.stopRecording();
    }

    private void handleCancelFalseAlarm() {

        if (!logic.isRecording()) {
            return;
        }

        JPanel confirmPanel = new JPanel(
                new BorderLayout(0, 6)
        );

        JLabel title = new JLabel(
                "Confirm False Alarm Cancellation (" +
                        logic.getAssignedPatientId() + ")"
        );

        title.setFont(
                new Font("SansSerif", Font.BOLD, 13)
        );

        title.setForeground(WARN_AMBER);

        JLabel body = new JLabel(
                "<html>Are you sure no seizure occurred and you want to " +
                        "cancel the emergency alarm?<br>" +
                        "A self-report notice will be sent to the Hospital Server.</html>"
        );

        confirmPanel.add(title, BorderLayout.NORTH);
        confirmPanel.add(body, BorderLayout.CENTER);

        int confirm = JOptionPane.showConfirmDialog(
                this,
                confirmPanel,
                "NeuroMonitor - Confirm False Alarm Cancellation",
                JOptionPane.YES_NO_OPTION,
                JOptionPane.WARNING_MESSAGE
        );

        if (confirm == JOptionPane.YES_OPTION) {
            logic.cancelFalseAlarm();
        }
    }

    private void handleSwitchPatient() {
        if (isClosing) {
            return;
        }
        if (logic.isRecording()) {
            showPatientBanner(
                    "Stop the current recording before switching patient.",
                    "WARN",
                    true
            );
            return;
        }

        recordingTimer.stop();
        if (switchPatientButton != null) {
            switchPatientButton.setEnabled(false);
        }
        statusLabel.setText("Status: Switching patient (keeping BITalino link ready)...");
        statusLabel.setForeground(NEUTRAL_GRAY);

        logic.switchPatientAsync(() -> {
            isLoggedIn = false;
            elapsedSeconds = 0;
            timerLabel.setText("00:00");
            liveChartPanel.clearData();
            portalNoticeBanner.setVisible(false);
            statusLabel.setText("Status: Idle — Ready to record");
            statusLabel.setForeground(PRIMARY_TEAL);
            setControlsEnabledDuringRecording(true);
            setTitle("NeuroMonitor - Patient Telemonitoring Portal");
            loginFeedbackLabel.setText(" ");
            cardLayout.show(mainContainer, CARD_LOGIN);
            loginIdInput.requestFocusInWindow();
            loginIdInput.selectAll();
        });
    }

    private void handleCloseApp() {
        if (isClosing) {
            return;
        }

        if (!isLoggedIn) {
            isClosing = true;
            logic.closeHardwareOnlyAsync(() -> {
                dispose();
                System.exit(0);
            });
            return;
        }

        if (logic.isRecording()) {
            String promptMessage = (logic.getElapsedSeconds() < logic.getMinRecordingSeconds())
                    ? "Recording is under 11s (minimum seizure analysis window). Stop recording, release BITalino, and exit anyway?"
                    : "Stop recording, save session data, release BITalino, and exit the Patient Portal?";

            int confirm = JOptionPane.showConfirmDialog(
                    this,
                    promptMessage,
                    "NeuroMonitor - Exit Patient Portal",
                    JOptionPane.YES_NO_OPTION,
                    JOptionPane.WARNING_MESSAGE);
            if (confirm != JOptionPane.YES_OPTION) {
                return;
            }
        }

        isClosing = true;
        if (closeAppButton != null) {
            closeAppButton.setEnabled(false);
        }
        if (switchPatientButton != null) {
            switchPatientButton.setEnabled(false);
        }
        startRecordingButton.setEnabled(false);
        stopRecordingButton.setEnabled(false);
        statusLabel.setText("Status: Closing BITalino & logging out...");
        statusLabel.setForeground(NEUTRAL_GRAY);

        recordingTimer.stop();
        logic.stopRecording();
        logic.logoutAsync(() -> {
            dispose();
            System.exit(0);
        });
    }

    // ---------------- LOGIC CALLBACKS ----------------
    /**
     * Updates the UI when a telemetry recording session begins, resetting the
     * live chart and timer and locking mode selection controls.
     *
     * @param modeLabel         human-readable acquisition source label
     * @param sessionId         identifier of the newly started session
     * @param seizureSimulation {@code true} if running in simulated seizure mode
     */
    public void onRecordingStarted(
            String modeLabel,
            String sessionId,
            boolean seizureSimulation) {

        runOnEDT(() -> {

            elapsedSeconds = 0;

            timerLabel.setText("00:00");
            liveChartPanel.clearData();

            setControlsEnabledDuringRecording(false);

            statusLabel.setText(
                    "Status: Recording (" + modeLabel + ")..."
            );

            statusLabel.setForeground(
                    seizureSimulation ? DANGER_RED : SUCCESS_GREEN
            );

            showPatientBanner(
                    "Telemetry session " + sessionId +
                            " active (" + modeLabel + ") — Streaming biosignals...",
                    "INFO",
                    true
            );

            recordingTimer.start();
        });
    }
    /**
     * Refreshes the elapsed recording timer and enables the stop button once
     * the minimum analysis window has been reached.
     *
     * @param seconds        elapsed recording time in seconds
     * @param minimumSeconds minimum required recording duration in seconds
     */
    public void onRecordingTimeUpdated(
            int seconds,
            int minimumSeconds) {

        runOnEDT(() -> {

            elapsedSeconds = seconds;

            int mins = seconds / 60;
            int secs = seconds % 60;

            timerLabel.setText(
                    String.format("%02d:%02d", mins, secs)
            );

            int remaining = minimumSeconds - seconds;

            if (remaining > 0) {

                stopRecordingButton.setEnabled(false);

                stopRecordingButton.setText(
                        "Stop (" + remaining + "s)"
                );

            } else {

                stopRecordingButton.setEnabled(true);

                stopRecordingButton.setText(
                        "Stop & Save Session"
                );
            }
        });
    }
    /**
     * Restores portal controls and notifies the patient after a telemetry
     * session stops and is saved on the hospital server.
     *
     * @param sessionId identifier of the saved session
     */
    public void onRecordingStopped(String sessionId) {

        runOnEDT(() -> {

            recordingTimer.stop();

            if (!isClosing) {
                setControlsEnabledDuringRecording(true);
            }

            statusLabel.setText(
                    "Status: Saved (" + sessionId + ")"
            );

            statusLabel.setForeground(PRIMARY_TEAL);

            showPatientBanner(
                    "Telemetry session " + sessionId +
                            " saved safely to Hospital Server.",
                    "INFO",
                    true
            );
        });
    }
    /**
     * Notifies the patient that the session was automatically stopped and saved
     * upon reaching the maximum allowed recording duration.
     *
     * @param maxSeconds maximum recording duration in seconds
     */
    public void onMaximumRecordingTimeReached(int maxSeconds) {

        runOnEDT(() -> {

            recordingTimer.stop();

            statusLabel.setText(
                    "Status: Auto-saved (Max duration " +
                            maxSeconds + "s reached)"
            );

            showPatientBanner(
                    "Maximum recording duration (" +
                            (maxSeconds / 60) +
                            " min) reached — Session automatically stopped and saved to Hospital Server.",
                    "WARN",
                    false
            );
        });
    }
    /**
     * Alerts the patient on the UI when an automatic seizure emergency dispatch
     * is triggered and activates the false-alarm cancellation button.
     *
     * @param bpm            estimated heart rate in beats per minute
     * @param movementStdDev standard deviation of the Signal Vector Magnitude in g
     */
    public void onEmergencyDetected(
            double bpm,
            double movementStdDev) {

        runOnEDT(() -> {

            Toolkit.getDefaultToolkit().beep();

            setFalseAlarmButtonActive(true);

            statusLabel.setText(
                    "EMERGENCY SENT! Press 'Cancel False Alarm' if you are OK"
            );

            statusLabel.setForeground(DANGER_RED);

            showPatientBanner(
                    String.format(
                            java.util.Locale.US,
                            "EMERGENCY ALERT DISPATCHED | HR: %.1f BPM, " +
                                    "Movement StdDev: %.3f g — Press 'Cancel False Alarm (I'm OK)' if false!",
                            bpm,
                            movementStdDev
                    ),
                    "ERROR",
                    false
            );
        });
    }
    /**
     * Updates the UI after the patient cancels a false emergency alarm and
     * resumes normal monitoring.
     *
     * @param cancelTime formatted timestamp of the cancellation
     */
    public void onFalseAlarmCancelled(String cancelTime) {

        runOnEDT(() -> {

            setFalseAlarmButtonActive(false);

            statusLabel.setText(
                    "Status: Alarm cancelled by patient — Monitoring resumed"
            );

            statusLabel.setForeground(SUCCESS_GREEN);

            showPatientBanner(
                    "False alarm cancelled at " + cancelTime +
                            " — Hospital notified that patient is conscious and safe.",
                    "WARN",
                    true
            );
        });
    }
    /**
     * Stops the recording timer, re-enables controls, and displays an error
     * banner when biosignal acquisition or streaming fails.
     *
     * @param message error description to display to the patient
     */
    public void onAcquisitionError(String message) {

        runOnEDT(() -> {

            recordingTimer.stop();

            if (!isClosing) {
                setControlsEnabledDuringRecording(true);
            }

            statusLabel.setText("Status: Acquisition error");
            statusLabel.setForeground(DANGER_RED);

            showPatientBanner(
                    message,
                    "ERROR",
                    false
            );
        });
    }
    /**
     * Restores controls and warns the patient when no paired BITalino
     * Bluetooth device can be discovered.
     */
    public void onBitalinoNotFound() {
        runOnEDT(() -> {
            recordingTimer.stop();
            if (!isClosing) {
                setControlsEnabledDuringRecording(true);
            }
            statusLabel.setText("Status: Idle — BITalino not found");
            statusLabel.setForeground(WARN_AMBER);
            showPatientBanner(
                    "No paired BITalino Bluetooth device found. Pair device or select Simulated Mode.",
                    "WARN", false);
        });
    }
    /**
     * Appends a newly processed biosignal sample to the real-time chart panel.
     *
     * @param sample processed ECG and accelerometer sample
     */
    public void addLiveSample(
            SignalProcessor.ProcessedSample sample) {

        runOnEDT(() ->
                liveChartPanel.addSample(sample)
        );
    }

    // ---------------- NOTIFICATION BANNER ----------------
    /**
     * Displays a styled notification banner at the top of the portal screen.
     *
     * @param message  text to show in the banner
     * @param type     severity level ({@code "INFO"}, {@code "WARN"}, or {@code "ERROR"})
     * @param autoHide {@code true} to automatically dismiss the banner after 5 seconds
     */
    public void showPatientBanner(
            String message,
            String type,
            boolean autoHide) {

        runOnEDT(() -> {

            if (portalNoticeBanner == null) {
                return;
            }

            if ("ERROR".equalsIgnoreCase(type)) {

                portalNoticeBanner.setBackground(DANGER_BG);

                portalNoticeBanner.setBorder(
                        BorderFactory.createCompoundBorder(
                                new LineBorder(DANGER_RED, 1, true),
                                new EmptyBorder(8, 14, 8, 14)
                        )
                );

                portalNoticeTextLabel.setForeground(DANGER_RED);

            } else if ("WARN".equalsIgnoreCase(type)) {

                portalNoticeBanner.setBackground(WARN_BG);

                portalNoticeBanner.setBorder(
                        BorderFactory.createCompoundBorder(
                                new LineBorder(WARN_AMBER, 1, true),
                                new EmptyBorder(8, 14, 8, 14)
                        )
                );

                portalNoticeTextLabel.setForeground(WARN_AMBER);

            } else {

                portalNoticeBanner.setBackground(BANNER_SKY_BG);

                portalNoticeBanner.setBorder(
                        BorderFactory.createCompoundBorder(
                                new LineBorder(BANNER_SKY_BORDER, 1, true),
                                new EmptyBorder(8, 14, 8, 14)
                        )
                );

                portalNoticeTextLabel.setForeground(PRIMARY_TEAL);
            }

            portalNoticeTextLabel.setText(message);

            portalNoticeBanner.setVisible(true);
            portalNoticeBanner.revalidate();
            portalNoticeBanner.repaint();

            if (autoHide) {

                Timer hideTimer = new Timer(
                        5000,
                        e -> portalNoticeBanner.setVisible(false)
                );

                hideTimer.setRepeats(false);
                hideTimer.start();
            }
        });
    }

    // ---------------- UI HELPERS ----------------

    private void runOnEDT(Runnable action) {

        if (SwingUtilities.isEventDispatchThread()) {
            action.run();
        } else {
            SwingUtilities.invokeLater(action);
        }
    }

    private JPanel createSectionCard(String title) {

        JPanel card = new JPanel(
                new BorderLayout(8, 8)
        );

        card.setBackground(CARD_WHITE);

        card.setBorder(
                BorderFactory.createCompoundBorder(
                        new LineBorder(BORDER_SKY, 1, true),
                        new EmptyBorder(10, 16, 10, 16)
                )
        );

        JLabel header = new JLabel(title);

        header.setFont(
                new Font("SansSerif", Font.BOLD, 14)
        );

        header.setForeground(PRIMARY_TEAL);

        card.add(header, BorderLayout.NORTH);

        return card;
    }

    private JLabel createFieldLabel(String text) {

        JLabel label = new JLabel(text);

        label.setFont(
                new Font("SansSerif", Font.BOLD, 13)
        );

        label.setForeground(new Color(15, 76, 92));

        return label;
    }

    private JButton createStyledButton(
            String text,
            Color bgColor) {

        JButton btn = new JButton(text);

        btn.setFont(
                new Font("SansSerif", Font.BOLD, 13)
        );

        btn.setForeground(Color.WHITE);
        btn.setBackground(bgColor);

        btn.setOpaque(true);
        btn.setBorderPainted(false);
        btn.setFocusPainted(false);

        btn.setCursor(
                new Cursor(Cursor.HAND_CURSOR)
        );

        btn.setBorder(
                new EmptyBorder(8, 16, 8, 16)
        );

        return btn;
    }

    private void setControlsEnabledDuringRecording(boolean enabled) {

        startRecordingButton.setEnabled(enabled);

        stopRecordingButton.setEnabled(false);

        if (switchPatientButton != null) {
            switchPatientButton.setEnabled(enabled);
        }

        if (enabled) {

            stopRecordingButton.setText(
                    "Stop & Save Session"
            );

            setFalseAlarmButtonActive(false);

        } else {

            stopRecordingButton.setText(
                    "Stop (11s)"
            );
        }

        simulatedNormalRadio.setEnabled(enabled);
        simulatedSeizureRadio.setEnabled(enabled);
        bitalinoRadio.setEnabled(enabled);
    }

    private void setFalseAlarmButtonActive(boolean active) {

        cancelFalseAlarmButton.setEnabled(active);

        cancelFalseAlarmButton.setBackground(
                active ? WARN_AMBER : NEUTRAL_GRAY
        );
    }

    // ---------------- LIVE SIGNAL CHART ----------------
    /**
     * Custom Swing panel that plots a rolling window of live ECG (mV) and
     * accelerometer Signal Vector Magnitude (SVM, in g) samples during recording.
     */
    private static class LiveSignalChartPanel extends JPanel {

        private final java.util.List<SignalProcessor.ProcessedSample> buffer =
                new java.util.ArrayList<>();

        public LiveSignalChartPanel() {

            setBackground(Color.WHITE);

            setBorder(
                    new LineBorder(BORDER_SKY, 1)
            );
        }

        public synchronized void addSample(
                SignalProcessor.ProcessedSample sample) {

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

            g2.setRenderingHint(
                    RenderingHints.KEY_ANTIALIASING,
                    RenderingHints.VALUE_ANTIALIAS_ON
            );

            int w = getWidth();
            int h = getHeight();

            if (buffer.size() < 2) {

                g2.setColor(PRIMARY_TEAL);

                g2.setFont(
                        new Font("SansSerif", Font.ITALIC, 12)
                );

                String placeholder =
                        "Live ECG (mV) & Accelerometer SVM (g) will plot here during recording";

                FontMetrics fm = g2.getFontMetrics();

                int textX = Math.max(
                        10,
                        (w - fm.stringWidth(placeholder)) / 2
                );

                g2.drawString(placeholder, textX, h / 2);

                return;
            }

            int midY = h / 2;

            g2.setColor(BANNER_SKY_BG);
            g2.drawLine(10, midY, w - 10, midY);

            g2.setFont(
                    new Font("SansSerif", Font.BOLD, 10)
            );

            g2.setColor(new Color(210, 35, 45));
            g2.drawString("ECG Signal (mV)", 12, 14);

            g2.setColor(ACCENT_SKY);

            g2.drawString(
                    "Accelerometer Magnitude SVM (g)",
                    12,
                    midY + 14
            );

            double minEcg = Double.MAX_VALUE;
            double maxEcg = -Double.MAX_VALUE;

            double minSvm = Double.MAX_VALUE;
            double maxSvm = -Double.MAX_VALUE;

            for (SignalProcessor.ProcessedSample s : buffer) {

                minEcg = Math.min(minEcg, s.ecgMv);
                maxEcg = Math.max(maxEcg, s.ecgMv);

                minSvm = Math.min(minSvm, s.svm);
                maxSvm = Math.max(maxSvm, s.svm);
            }

            if (maxEcg - minEcg < 0.01) {
                maxEcg += 0.5;
                minEcg -= 0.5;
            }

            if (maxSvm - minSvm < 0.01) {
                maxSvm += 0.5;
                minSvm -= 0.5;
            }

            int padX = 12;
            int plotW = w - 2 * padX;

            int topH = midY - 22;
            int botH = (h - midY) - 22;

            g2.setStroke(new BasicStroke(1.5f));

            for (int i = 0; i < buffer.size() - 1; i++) {

                int x1 = padX + (int) (
                        (double) i / (buffer.size() - 1) * plotW
                );

                int x2 = padX + (int) (
                        (double) (i + 1) / (buffer.size() - 1) * plotW
                );

                double nE1 =
                        (buffer.get(i).ecgMv - minEcg) /
                                (maxEcg - minEcg);

                double nE2 =
                        (buffer.get(i + 1).ecgMv - minEcg) /
                                (maxEcg - minEcg);

                g2.setColor(new Color(215, 40, 50));

                g2.drawLine(
                        x1,
                        (midY - 5) - (int) (nE1 * topH),
                        x2,
                        (midY - 5) - (int) (nE2 * topH)
                );

                double nS1 =
                        (buffer.get(i).svm - minSvm) /
                                (maxSvm - minSvm);

                double nS2 =
                        (buffer.get(i + 1).svm - minSvm) /
                                (maxSvm - minSvm);

                g2.setColor(ACCENT_SKY);

                g2.drawLine(
                        x1,
                        (h - 5) - (int) (nS1 * botH),
                        x2,
                        (h - 5) - (int) (nS2 * botH)
                );
            }
        }
    }

    // ---------------- MAIN ----------------
    /**
     * Launches the Patient Telemonitoring Portal on the Swing Event Dispatch Thread.
     *
     * @param args command-line arguments (not used)
     */
    public static void main(String[] args) {

        SwingUtilities.invokeLater(() ->
                new PatientGUI().setVisible(true)
        );
    }
}