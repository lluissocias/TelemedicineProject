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
import java.util.Vector;
import hardware.BITalino;
import hardware.Frame;

public class PatientGUI extends JFrame {

    private static final String SERVER_HOST = "localhost";
    private static final int SERVER_PORT = 9000;
    private static final String ADMIN_PASSWORD = "admin";
    private static final DateTimeFormatter DATE_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    // Medical application color palette (matching DoctorGUI)
    private static final Color PRIMARY_BLUE = new Color(25, 75, 145);
    private static final Color ACCENT_BLUE = new Color(37, 99, 235);
    private static final Color SUCCESS_GREEN = new Color(16, 130, 85);
    private static final Color DANGER_RED = new Color(200, 45, 50);
    private static final Color NEUTRAL_GRAY = new Color(100, 115, 135);
    private static final Color BG_LIGHT = new Color(243, 246, 251);
    private static final Color CARD_WHITE = Color.WHITE;
    private static final Color BORDER_GRAY = new Color(215, 222, 232);

    // Daily journal input fields
    private JTextField patientIdField;
    private JCheckBox auraCheckBox;
    private JSpinner sleepSpinner;
    private JSlider stressSlider;
    private JTextField notesField;
    private JButton sendSymptomsButton;

    // Recording session controls
    private JRadioButton simulatedRadio;
    private JRadioButton bitalinoRadio;
    private JButton startRecordingButton;
    private JButton stopRecordingButton;
    private JLabel statusLabel;

    // Admin close button
    private JButton closeAppButton;

    // Session control flags
    private volatile boolean isRecording = false;
    private String currentSessionId = null;

    public PatientGUI() {
        super("NeuroMonitor - Patient Telemonitoring Portal");
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);

        initComponents();

        // Automatically fit window to content with safe minimum dimensions for any screen
        pack();
        Dimension screenSize = Toolkit.getDefaultToolkit().getScreenSize();
        int width = Math.min((int) (screenSize.width * 0.9), Math.max(580, getWidth() + 30));
        int height = Math.min((int) (screenSize.height * 0.9), Math.max(620, getHeight() + 20));
        setSize(width, height);
        setMinimumSize(new Dimension(540, 580));
        setLocationRelativeTo(null);
    }

    private void initComponents() {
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

        // Central content container with clean padding
        JPanel contentPanel = new JPanel();
        contentPanel.setLayout(new BoxLayout(contentPanel, BoxLayout.Y_AXIS));
        contentPanel.setBackground(BG_LIGHT);
        contentPanel.setBorder(new EmptyBorder(14, 18, 16, 18));

        // 2. Patient Daily Journal Card
        JPanel journalCard = createSectionCard("1. Daily Symptom Diary (Quantified Self)");

        JPanel formGrid = new JPanel(new GridBagLayout());
        formGrid.setOpaque(false);
        GridBagConstraints gbc = new GridBagConstraints();
        gbc.insets = new Insets(6, 4, 6, 8);
        gbc.anchor = GridBagConstraints.WEST;
        gbc.fill = GridBagConstraints.HORIZONTAL;

        // Row 0: Patient ID
        gbc.gridx = 0; gbc.gridy = 0; gbc.weightx = 0.35;
        formGrid.add(createFieldLabel("Patient ID:"), gbc);
        gbc.gridx = 1; gbc.weightx = 0.65;
        patientIdField = new JTextField("PATIENT_01", 15);
        patientIdField.setFont(new Font("SansSerif", Font.PLAIN, 13));
        patientIdField.setPreferredSize(new Dimension(180, 30));
        formGrid.add(patientIdField, gbc);

        // Row 1: Pre-seizure Aura
        gbc.gridx = 0; gbc.gridy = 1; gbc.weightx = 0.35;
        formGrid.add(createFieldLabel("Pre-seizure Aura:"), gbc);
        gbc.gridx = 1; gbc.weightx = 0.65;
        auraCheckBox = new JCheckBox("Felt warning signs (aura)");
        auraCheckBox.setFont(new Font("SansSerif", Font.PLAIN, 13));
        auraCheckBox.setOpaque(false);
        formGrid.add(auraCheckBox, gbc);

        // Row 2: Sleep Duration
        gbc.gridx = 0; gbc.gridy = 2; gbc.weightx = 0.35;
        formGrid.add(createFieldLabel("Sleep Duration (hours):"), gbc);
        gbc.gridx = 1; gbc.weightx = 0.65;
        sleepSpinner = new JSpinner(new SpinnerNumberModel(7.0, 0.0, 16.0, 0.5));
        sleepSpinner.setFont(new Font("SansSerif", Font.PLAIN, 13));
        sleepSpinner.setPreferredSize(new Dimension(100, 30));
        formGrid.add(sleepSpinner, gbc);

        // Row 3: Stress Level
        gbc.gridx = 0; gbc.gridy = 3; gbc.weightx = 0.35;
        formGrid.add(createFieldLabel("Stress Level (1 - 5):"), gbc);
        gbc.gridx = 1; gbc.weightx = 0.65;
        stressSlider = new JSlider(1, 5, 3);
        stressSlider.setMajorTickSpacing(1);
        stressSlider.setPaintLabels(true);
        stressSlider.setPaintTicks(true);
        stressSlider.setOpaque(false);
        stressSlider.setFont(new Font("SansSerif", Font.PLAIN, 12));
        formGrid.add(stressSlider, gbc);

        // Row 4: Clinical Notes / Triggers
        gbc.gridx = 0; gbc.gridy = 4; gbc.weightx = 0.35;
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

        // 3. Biosignal Telemetry Acquisition Card
        JPanel sessionCard = createSectionCard("2. Live Biosignal Telemetry (ECG & Triaxial ACC)");

        JPanel sessionBody = new JPanel();
        sessionBody.setLayout(new BoxLayout(sessionBody, BoxLayout.Y_AXIS));
        sessionBody.setOpaque(false);

        // Acquisition mode selector
        JPanel modeRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 4));
        modeRow.setOpaque(false);
        modeRow.add(createFieldLabel("Acquisition Source:"));

        simulatedRadio = new JRadioButton("Simulated Sensor Stream", true);
        bitalinoRadio = new JRadioButton("Real BITalino Device (Bluetooth)");
        simulatedRadio.setFont(new Font("SansSerif", Font.PLAIN, 13));
        bitalinoRadio.setFont(new Font("SansSerif", Font.PLAIN, 13));
        simulatedRadio.setOpaque(false);
        bitalinoRadio.setOpaque(false);

        ButtonGroup group = new ButtonGroup();
        group.add(simulatedRadio);
        group.add(bitalinoRadio);
        modeRow.add(simulatedRadio);
        modeRow.add(bitalinoRadio);

        // Start / Stop controls
        JPanel controlRow = new JPanel(new FlowLayout(FlowLayout.CENTER, 14, 8));
        controlRow.setOpaque(false);

        startRecordingButton = createStyledButton("Start Recording", SUCCESS_GREEN);
        stopRecordingButton = createStyledButton("Stop Recording", DANGER_RED);
        stopRecordingButton.setEnabled(false);

        startRecordingButton.addActionListener(e -> onStartRecordingClicked());
        stopRecordingButton.addActionListener(e -> onStopRecordingClicked());

        controlRow.add(startRecordingButton);
        controlRow.add(stopRecordingButton);

        // Status indicator pill
        JPanel statusRow = new JPanel(new FlowLayout(FlowLayout.CENTER, 6, 4));
        statusRow.setBackground(new Color(248, 250, 252));
        statusRow.setBorder(BorderFactory.createCompoundBorder(
                new LineBorder(BORDER_GRAY, 1, true),
                new EmptyBorder(6, 14, 6, 14)
        ));

        statusLabel = new JLabel("Status: Idle — Ready to record");
        statusLabel.setFont(new Font("SansSerif", Font.BOLD, 12));
        statusLabel.setForeground(NEUTRAL_GRAY);
        statusRow.add(statusLabel);

        sessionBody.add(modeRow);
        sessionBody.add(Box.createVerticalStrut(4));
        sessionBody.add(controlRow);
        sessionBody.add(Box.createVerticalStrut(4));
        sessionBody.add(statusRow);

        sessionCard.add(sessionBody, BorderLayout.CENTER);

        // 4. Footer with Admin Close control
        JPanel footerPanel = new JPanel(new BorderLayout());
        footerPanel.setOpaque(false);
        footerPanel.setBorder(new EmptyBorder(4, 2, 0, 2));

        JLabel footerHint = new JLabel("Server Target: " + SERVER_HOST + ":" + SERVER_PORT);
        footerHint.setFont(new Font("SansSerif", Font.ITALIC, 11));
        footerHint.setForeground(NEUTRAL_GRAY);

        closeAppButton = createStyledButton("Admin: Close App", NEUTRAL_GRAY);
        closeAppButton.setFont(new Font("SansSerif", Font.BOLD, 12));
        closeAppButton.setBorder(new EmptyBorder(6, 14, 6, 14));
        closeAppButton.addActionListener(e -> onCloseAppClicked());

        footerPanel.add(footerHint, BorderLayout.WEST);
        footerPanel.add(closeAppButton, BorderLayout.EAST);

        // Assemble cards into content panel
        contentPanel.add(journalCard);
        contentPanel.add(Box.createVerticalStrut(12));
        contentPanel.add(sessionCard);
        contentPanel.add(Box.createVerticalStrut(10));
        contentPanel.add(footerPanel);

        rootPanel.add(contentPanel, BorderLayout.CENTER);
        add(rootPanel);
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
        // Auto-fit width to button text with clean padding across any OS
        btn.setBorder(new EmptyBorder(8, 18, 8, 18));
        return btn;
    }

    // --- NETWORK AND ACQUISITION LOGIC ---

    private static String getFormattedDateTime() {
        return LocalDateTime.now().format(DATE_FORMATTER);
    }

    private void onSendSymptomsClicked() {
        String patientId = patientIdField.getText().trim();
        if (patientId.isEmpty()) {
            JOptionPane.showMessageDialog(this, "Please enter a valid Patient ID.", "Input Error", JOptionPane.WARNING_MESSAGE);
            return;
        }

        boolean aura = auraCheckBox.isSelected();
        double sleep = (Double) sleepSpinner.getValue();
        int stress = stressSlider.getValue();
        String notes = notesField.getText().trim();
        if (notes.isEmpty()) {
            notes = "None";
        }
        notes = notes.replace(";", ",");

        String formattedDate = getFormattedDateTime();
        String protocolMessage = String.format("SYMPTOMS;%s;%s;%b;%.1f;%d;%s",
                patientId, formattedDate, aura, sleep, stress, notes);

        sendSingleMessageToServer(protocolMessage);
    }

    private void onStartRecordingClicked() {
        String patientId = patientIdField.getText().trim();
        if (patientId.isEmpty()) {
            JOptionPane.showMessageDialog(this, "Please enter a valid Patient ID.", "Input Error", JOptionPane.WARNING_MESSAGE);
            return;
        }

        currentSessionId = "SES_" + System.currentTimeMillis();
        isRecording = true;

        startRecordingButton.setEnabled(false);
        stopRecordingButton.setEnabled(true);
        simulatedRadio.setEnabled(false);
        bitalinoRadio.setEnabled(false);

        statusLabel.setText("Status: Recording (" + (simulatedRadio.isSelected() ? "Simulated" : "BITalino") + ")...");
        statusLabel.setForeground(SUCCESS_GREEN);

        new Thread(() -> {
            String startTime = getFormattedDateTime();
            sendSingleMessageToServer("START_SESSION;" + patientId + ";" + currentSessionId + ";" + startTime);

            if (simulatedRadio.isSelected()) {
                runSimulatedAcquisition(patientId, currentSessionId);
            } else {
                runRealBitalinoAcquisition(patientId, currentSessionId);
            }
        }).start();
    }

    private void onStopRecordingClicked() {
        isRecording = false;
        String patientId = patientIdField.getText().trim();
        String endTime = getFormattedDateTime();

        sendSingleMessageToServer("END_SESSION;" + patientId + ";" + currentSessionId + ";" + endTime);

        startRecordingButton.setEnabled(true);
        stopRecordingButton.setEnabled(false);
        simulatedRadio.setEnabled(true);
        bitalinoRadio.setEnabled(true);

        statusLabel.setText("Status: Stopped (Last session: " + currentSessionId + ")");
        statusLabel.setForeground(NEUTRAL_GRAY);
    }

    private void onCloseAppClicked() {
        JPasswordField pwd = new JPasswordField(10);
        int action = JOptionPane.showConfirmDialog(this, pwd, "Enter Administrator Password to Close:", JOptionPane.OK_CANCEL_OPTION);

        if (action == JOptionPane.OK_OPTION) {
            String enteredPassword = new String(pwd.getPassword());
            if (enteredPassword.equals(ADMIN_PASSWORD)) {
                if (isRecording) {
                    onStopRecordingClicked();
                }
                String patientId = patientIdField.getText().trim();
                sendSingleMessageToServer("LOGOUT;" + patientId);

                JOptionPane.showMessageDialog(this,
                        "Password correct. Closing client interface.",
                        "Admin Action",
                        JOptionPane.INFORMATION_MESSAGE);
                dispose();
                System.exit(0);
            } else {
                JOptionPane.showMessageDialog(this,
                        "Incorrect password. Access denied.",
                        "Admin Error",
                        JOptionPane.ERROR_MESSAGE);
            }
        }
    }

    private void runSimulatedAcquisition(String patientId, String sessionId) {
        int seq = 0;
        long sessionStartTime = System.currentTimeMillis();

        try (Socket socket = new Socket(SERVER_HOST, SERVER_PORT);
             PrintWriter out = new PrintWriter(socket.getOutputStream(), true);
             BufferedReader in = new BufferedReader(new InputStreamReader(socket.getInputStream()))) {

            while (isRecording) {
                // Simulated 10-bit raw values:
                // ACC X and Y centered around 512 (0g baseline)
                // ACC Z centered around 615 (~1g baseline due to gravity)
                int simulatedAccX = 512 + (int) (Math.random() * 40 - 20);
                int simulatedAccY = 512 + (int) (Math.random() * 40 - 20);
                int simulatedAccZ = 615 + (int) (Math.random() * 40 - 20);
                int simulatedEcg = 580 + (int) (Math.random() * 80 - 40);

                long elapsedMs = System.currentTimeMillis() - sessionStartTime;

                // Protocol: DATA;patientId;sessionId;elapsedMs;seq;accX;accY;accZ;ecgRaw
                String dataMessage = String.format("DATA;%s;%s;%d;%d;%d;%d;%d;%d",
                        patientId, sessionId, elapsedMs, seq, simulatedAccX, simulatedAccY, simulatedAccZ, simulatedEcg);

                out.println(dataMessage);
                in.readLine();

                seq = (seq + 1) % 16;
                Thread.sleep(100);
            }
        } catch (Exception ex) {
            System.err.println("[CLIENT SIMULATOR ERROR] " + ex.getMessage());
        }
    }

    private void runRealBitalinoAcquisition(String patientId, String sessionId) {
        BITalino bitalino = null;
        long sessionStartTime = System.currentTimeMillis();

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

            // Channel 0: A1 (ECG)
            // Channel 3: A4 (ACC X)
            // Channel 4: A5 (ACC Y)
            // Channel 5: A6 (ACC Z)
            bitalino.start(new int[]{0, 3, 4, 5});

            try (Socket socket = new Socket(SERVER_HOST, SERVER_PORT);
                 PrintWriter out = new PrintWriter(socket.getOutputStream(), true);
                 BufferedReader in = new BufferedReader(new InputStreamReader(socket.getInputStream()))) {

                while (isRecording) {
                    Frame[] frames = bitalino.read(10);
                    if (frames != null && frames.length > 0) {
                        for (Frame f : frames) {
                            long elapsedMs = System.currentTimeMillis() - sessionStartTime;

                            int ecgVal = f.analog[0];  // A1
                            int accXVal = f.analog[1]; // A4
                            int accYVal = f.analog[2]; // A5
                            int accZVal = f.analog[3]; // A6

                            // Protocol: DATA;patientId;sessionId;elapsedMs;seq;accX;accY;accZ;ecgRaw
                            String dataMessage = String.format("DATA;%s;%s;%d;%d;%d;%d;%d;%d",
                                    patientId, sessionId, elapsedMs, f.seq, accXVal, accYVal, accZVal, ecgVal);
                            out.println(dataMessage);
                            in.readLine();
                        }
                    }
                }
            }

            bitalino.stop();

        } catch (Exception ex) {
            System.err.println("[BITALINO ACQUISITION ERROR] " + ex.getMessage());
            ex.printStackTrace();
            SwingUtilities.invokeLater(() -> {
                statusLabel.setText("Status: Error during acquisition");
                statusLabel.setForeground(DANGER_RED);
                startRecordingButton.setEnabled(true);
                stopRecordingButton.setEnabled(false);
                simulatedRadio.setEnabled(true);
                bitalinoRadio.setEnabled(true);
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
            JOptionPane.showMessageDialog(this,
                    "Failed to connect to Hospital Server.\nMake sure the server is running on port " + SERVER_PORT,
                    "Connection Error",
                    JOptionPane.ERROR_MESSAGE);
        }
    }

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> new PatientGUI().setVisible(true));
    }
}