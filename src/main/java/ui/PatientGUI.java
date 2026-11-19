package ui;

import javax.swing.*;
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

    // Daily Journal input fields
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

    // Admin Close button
    private JButton closeAppButton;

    // Session control flags
    private volatile boolean isRecording = false;
    private String currentSessionId = null;

    public PatientGUI() {
        super("Epilepsy Telemonitoring System - Patient Client");
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);

        initComponents();

        pack();
        setLocationRelativeTo(null);
    }

    private void initComponents() {
        JPanel mainPanel = new JPanel();
        mainPanel.setLayout(new BoxLayout(mainPanel, BoxLayout.Y_AXIS));
        mainPanel.setBorder(BorderFactory.createEmptyBorder(15, 15, 15, 15));

        // 1. Patient Daily Journal Section
        JPanel formPanel = new JPanel(new GridLayout(5, 2, 8, 8));
        formPanel.setBorder(BorderFactory.createTitledBorder("Patient Daily Journal (Quantified Self)"));

        formPanel.add(new JLabel("Patient ID:"));
        patientIdField = new JTextField("PATIENT_01", 12);
        formPanel.add(patientIdField);

        formPanel.add(new JLabel("Pre-seizure Aura:"));
        auraCheckBox = new JCheckBox("Felt warning signs (aura)");
        formPanel.add(auraCheckBox);

        formPanel.add(new JLabel("Sleep Duration (hours):"));
        sleepSpinner = new JSpinner(new SpinnerNumberModel(7.0, 0.0, 16.0, 0.5));
        formPanel.add(sleepSpinner);

        formPanel.add(new JLabel("Stress Level (1-5):"));
        stressSlider = new JSlider(1, 5, 3);
        stressSlider.setMajorTickSpacing(1);
        stressSlider.setPaintLabels(true);
        stressSlider.setPaintTicks(true);
        formPanel.add(stressSlider);

        formPanel.add(new JLabel("Notes / Triggers:"));
        notesField = new JTextField(15);
        formPanel.add(notesField);

        sendSymptomsButton = new JButton("Send Symptoms to Server");
        sendSymptomsButton.addActionListener(e -> onSendSymptomsClicked());

        JPanel symptomsButtonPanel = new JPanel(new FlowLayout(FlowLayout.CENTER));
        symptomsButtonPanel.add(sendSymptomsButton);

        // 2. Monitoring Session Section
        JPanel sessionPanel = new JPanel();
        sessionPanel.setLayout(new BoxLayout(sessionPanel, BoxLayout.Y_AXIS));
        sessionPanel.setBorder(BorderFactory.createTitledBorder("Biosignal Acquisition Session (Triaxial ACC & ECG)"));

        JPanel modeSelectionPanel = new JPanel(new FlowLayout(FlowLayout.LEFT));
        simulatedRadio = new JRadioButton("Simulated Data", true);
        bitalinoRadio = new JRadioButton("Real BITalino Device");
        ButtonGroup group = new ButtonGroup();
        group.add(simulatedRadio);
        group.add(bitalinoRadio);
        modeSelectionPanel.add(new JLabel("Mode: "));
        modeSelectionPanel.add(simulatedRadio);
        modeSelectionPanel.add(bitalinoRadio);

        JPanel controlButtonsPanel = new JPanel(new FlowLayout(FlowLayout.CENTER, 15, 5));
        startRecordingButton = new JButton("Start Recording");
        stopRecordingButton = new JButton("Stop Recording");
        stopRecordingButton.setEnabled(false);

        startRecordingButton.addActionListener(e -> onStartRecordingClicked());
        stopRecordingButton.addActionListener(e -> onStopRecordingClicked());

        controlButtonsPanel.add(startRecordingButton);
        controlButtonsPanel.add(stopRecordingButton);

        JPanel statusPanel = new JPanel(new FlowLayout(FlowLayout.CENTER));
        statusLabel = new JLabel("Status: Idle");
        statusLabel.setForeground(Color.DARK_GRAY);
        statusPanel.add(statusLabel);

        sessionPanel.add(modeSelectionPanel);
        sessionPanel.add(controlButtonsPanel);
        sessionPanel.add(statusPanel);

        // 3. Admin Tools Section
        JPanel adminPanel = new JPanel(new FlowLayout(FlowLayout.RIGHT));
        closeAppButton = new JButton("Admin: Close Application");
        closeAppButton.addActionListener(e -> onCloseAppClicked());
        adminPanel.add(closeAppButton);

        // Assemble everything
        mainPanel.add(formPanel);
        mainPanel.add(Box.createVerticalStrut(5));
        mainPanel.add(symptomsButtonPanel);
        mainPanel.add(Box.createVerticalStrut(10));
        mainPanel.add(sessionPanel);
        mainPanel.add(Box.createVerticalStrut(10));
        mainPanel.add(adminPanel);

        add(mainPanel);
    }

    private static String getFormattedDateTime() {
        return LocalDateTime.now().format(DATE_FORMATTER);
    }

    private void onSendSymptomsClicked() {
        String patientId = patientIdField.getText().trim();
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
        currentSessionId = "SES_" + System.currentTimeMillis();
        isRecording = true;

        startRecordingButton.setEnabled(false);
        stopRecordingButton.setEnabled(true);
        simulatedRadio.setEnabled(false);
        bitalinoRadio.setEnabled(false);

        statusLabel.setText("Status: Recording (" + (simulatedRadio.isSelected() ? "Simulated" : "BITalino") + ")...");
        statusLabel.setForeground(new Color(0, 130, 0));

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
        statusLabel.setForeground(Color.DARK_GRAY);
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
                statusLabel.setForeground(Color.RED);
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