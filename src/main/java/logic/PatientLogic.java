
package logic;

import hardware.BITalino;
import hardware.Frame;
import processing.SignalProcessor;
import server.ConfigLoader;

import javax.swing.SwingUtilities;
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

public class PatientLogic {

    private static final String SERVER_HOST = ConfigLoader.getServerHost();
    private static final int SERVER_PORT = ConfigLoader.getServerPort();

    private static final DateTimeFormatter DATE_FORMATTER =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private static final int WINDOW_SIZE_SAMPLES = 500;
    private static final int EVALUATION_STEP_SAMPLES = 50;
    private static final int MIN_RECORDING_SECONDS = 11;
    private static final int MAX_RECORDING_SECONDS = 300;

    private volatile boolean isRecording = false;
    private volatile boolean emergencyDispatched = false;
    private volatile long alarmCooldownUntilMs = 0L;

    private String assignedPatientId = "PATIENT_01";
    private String currentSessionId;

    private int elapsedSeconds = 0;

    private final PatientGUI gui;

    public PatientLogic(PatientGUI gui) {
        this.gui = gui;
    }

    // ---------------- PATIENT LOGIN ----------------

    public boolean login(String rawId) {

        if (rawId == null || !rawId.trim().matches("\\d+")) {
            return false;
        }

        int num;

        try {
            num = Integer.parseInt(rawId.trim());
        } catch (NumberFormatException ex) {
            return false;
        }

        assignedPatientId = String.format("PATIENT_%02d", num);

        return true;
    }

    public String getAssignedPatientId() {
        return assignedPatientId;
    }

    // ---------------- DATE AND TIME ----------------

    private static String getFormattedDateTime() {
        return LocalDateTime.now().format(DATE_FORMATTER);
    }

    // ---------------- SERVER COMMUNICATION ----------------

    private void sendSingleMessageToServer(String message) {

        try (Socket socket = new Socket(SERVER_HOST, SERVER_PORT);
             PrintWriter out = new PrintWriter(socket.getOutputStream(), true);
             BufferedReader in = new BufferedReader(
                     new InputStreamReader(socket.getInputStream()))) {

            out.println(message);
            out.flush();

            String response = in.readLine();

            System.out.println("[CLIENT] Server response: " + response);

            if (message.startsWith("SYMPTOMS")) {
                gui.showPatientBanner(
                        "Daily symptom diary transmitted to Hospital Server (" +
                                response + ").",
                        "INFO",
                        true
                );
            }

        } catch (Exception ex) {

            System.err.println("[CLIENT ERROR] Connection failed: " + ex.getMessage());

            if (!message.startsWith("EMERGENCY")) {
                gui.showPatientBanner(
                        "Cannot reach Hospital Server (" +
                                SERVER_HOST + ":" + SERVER_PORT +
                                "). Ensure HospitalServer is running.",
                        "ERROR",
                        false
                );
            }
        }
    }

    // ---------------- SYMPTOM DIARY ----------------

    public void sendSymptoms(
            boolean aura,
            double sleep,
            int stress,
            String notes) {

        if (notes == null || notes.trim().isEmpty()) {
            notes = "None";
        }

        notes = notes.replace(";", ",");

        String formattedDate = getFormattedDateTime();

        String protocolMessage = String.format(
                Locale.US,
                "SYMPTOMS;%s;%s;%b;%.1f;%d;%s",
                assignedPatientId,
                formattedDate,
                aura,
                sleep,
                stress,
                notes
        );

        new Thread(() -> sendSingleMessageToServer(protocolMessage)).start();
    }

    // ---------------- RECORDING CONTROL ----------------

    public boolean isRecording() {
        return isRecording;
    }

    public int getElapsedSeconds() {
        return elapsedSeconds;
    }

    public int getMinRecordingSeconds() {
        return MIN_RECORDING_SECONDS;
    }

    public int getMaxRecordingSeconds() {
        return MAX_RECORDING_SECONDS;
    }

    public void startRecording(boolean seizureSimulation, boolean useBitalino) {

        if (isRecording) {
            return;
        }

        currentSessionId = "SES_" + assignedPatientId + "_" +
                System.currentTimeMillis();

        isRecording = true;
        emergencyDispatched = false;
        alarmCooldownUntilMs = 0L;
        elapsedSeconds = 0;

        String modeLabel = useBitalino
                ? "BITalino"
                : (seizureSimulation ? "Sim: Seizure" : "Sim: Normal");

        gui.onRecordingStarted(modeLabel, currentSessionId, seizureSimulation);

        new Thread(() -> {

            String startTime = getFormattedDateTime();

            sendSingleMessageToServer(
                    "START_SESSION;" + assignedPatientId + ";" +
                            currentSessionId + ";" + startTime
            );

            if (useBitalino) {
                runRealBitalinoAcquisition(
                        assignedPatientId,
                        currentSessionId
                );
            } else {
                runSimulatedAcquisition(
                        assignedPatientId,
                        currentSessionId,
                        seizureSimulation
                );
            }

        }).start();
    }

    public void updateElapsedTime() {

        if (!isRecording) {
            return;
        }

        elapsedSeconds++;

        if (elapsedSeconds >= MAX_RECORDING_SECONDS) {

            stopRecording();

            gui.onMaximumRecordingTimeReached(MAX_RECORDING_SECONDS);
        } else {
            gui.onRecordingTimeUpdated(
                    elapsedSeconds,
                    MIN_RECORDING_SECONDS
            );
        }
    }

    public void stopRecording() {

        if (!isRecording) {
            return;
        }

        isRecording = false;

        String endTime = getFormattedDateTime();

        sendSingleMessageToServer(
                "END_SESSION;" + assignedPatientId + ";" +
                        currentSessionId + ";" + endTime
        );

        gui.onRecordingStopped(currentSessionId);
    }

    // ---------------- FALSE ALARM CANCELLATION ----------------

    public void cancelFalseAlarm() {

        if (!emergencyDispatched) {
            return;
        }

        emergencyDispatched = false;

        // 10-second grace period to avoid immediate re-triggering.
        alarmCooldownUntilMs = System.currentTimeMillis() + 10_000L;

        String cancelTime = getFormattedDateTime();

        gui.onFalseAlarmCancelled(cancelTime);

        if (currentSessionId != null) {

            String noteMsg = String.format(
                    Locale.US,
                    "ADD_CLINICAL_NOTE;%s;%s;%s;" +
                            "[PATIENT SELF-REPORT] False alarm cancelled by patient " +
                            "(sudden movement/agitation - no seizure).",
                    assignedPatientId,
                    currentSessionId,
                    cancelTime
            );

            new Thread(() -> sendSingleMessageToServer(noteMsg)).start();
        }
    }

    // ---------------- SEIZURE DETECTION ----------------

    private void evaluateSlidingWindow(
            LinkedList<SignalProcessor.ProcessedSample> window,
            String patientId,
            String sessionId) {

        if (emergencyDispatched || window.size() < WINDOW_SIZE_SAMPLES) {
            return;
        }

        if (System.currentTimeMillis() < alarmCooldownUntilMs) {
            return;
        }

        SignalProcessor.SeizureReport liveReport =
                SignalProcessor.analyzeSession(new ArrayList<>(window));

        if ("HIGH".equalsIgnoreCase(liveReport.riskLevel)) {
            triggerEmergencyAlert(patientId, sessionId, liveReport);
        }
    }

    private void triggerEmergencyAlert(
            String patientId,
            String sessionId,
            SignalProcessor.SeizureReport liveReport) {

        if (emergencyDispatched) {
            return;
        }

        emergencyDispatched = true;

        String alertTime = getFormattedDateTime();

        String emergencyMsg = String.format(
                Locale.US,
                "EMERGENCY;%s;%s;%s;%.1f;%.3f",
                patientId,
                sessionId,
                alertTime,
                liveReport.estimatedBpm,
                liveReport.stdDevSvm
        );

        sendSingleMessageToServer(emergencyMsg);

        SwingUtilities.invokeLater(() ->
                gui.onEmergencyDetected(
                        liveReport.estimatedBpm,
                        liveReport.stdDevSvm
                )
        );
    }

    // ---------------- SIMULATED ACQUISITION ----------------

    private void runSimulatedAcquisition(
            String patientId,
            String sessionId,
            boolean seizureMode) {

        int seq = 0;
        int sampleCounter = 0;

        long sessionStartTime = System.currentTimeMillis();

        final int sampleIntervalMs = 20; // 50 Hz

        LinkedList<SignalProcessor.ProcessedSample> slidingWindow =
                new LinkedList<>();

        try (Socket socket = new Socket(SERVER_HOST, SERVER_PORT);
             PrintWriter out = new PrintWriter(socket.getOutputStream(), true);
             BufferedReader in = new BufferedReader(
                     new InputStreamReader(socket.getInputStream()))) {

            while (isRecording) {

                long elapsedMs =
                        System.currentTimeMillis() - sessionStartTime;

                double tSec = elapsedMs / 1000.0;

                double hrHz = seizureMode ? 2.25 : 1.20;
                double beatPhase = (tSec * hrHz) % 1.0;

                int simulatedEcg =
                        512 + (int) (Math.random() * 8 - 4);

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

                    double tremorWave =
                            Math.sin(2.0 * Math.PI * 5.0 * tSec);

                    simulatedAccX = 512 + (int) (
                            95 * tremorWave + (Math.random() * 20 - 10));

                    simulatedAccY = 512 + (int) (
                            85 * Math.cos(2.0 * Math.PI * 5.0 * tSec)
                                    + (Math.random() * 20 - 10));

                    simulatedAccZ = 615 + (int) (
                            110 * tremorWave + (Math.random() * 20 - 10));

                } else {

                    simulatedAccX = 512 + (int) (Math.random() * 6 - 3);
                    simulatedAccY = 512 + (int) (Math.random() * 6 - 3);
                    simulatedAccZ = 615 + (int) (Math.random() * 6 - 3);
                }

                String dataMessage = String.format(
                        Locale.US,
                        "DATA;%s;%s;%d;%d;%d;%d;%d;%d",
                        patientId,
                        sessionId,
                        elapsedMs,
                        seq,
                        simulatedAccX,
                        simulatedAccY,
                        simulatedAccZ,
                        simulatedEcg
                );

                out.println(dataMessage);
                in.readLine();

                double ax = SignalProcessor.rawToAccG(simulatedAccX);
                double ay = SignalProcessor.rawToAccG(simulatedAccY);
                double az = SignalProcessor.rawToAccG(simulatedAccZ);

                double svm = SignalProcessor.computeSvm(ax, ay, az);
                double ecgMv = SignalProcessor.rawToEcgMv(simulatedEcg);

                SignalProcessor.ProcessedSample sample =
                        new SignalProcessor.ProcessedSample(
                                elapsedMs, ax, ay, az, svm, ecgMv
                        );

                slidingWindow.addLast(sample);

                gui.addLiveSample(sample);

                if (slidingWindow.size() > WINDOW_SIZE_SAMPLES) {
                    slidingWindow.removeFirst();
                }

                sampleCounter++;

                if (sampleCounter % EVALUATION_STEP_SAMPLES == 0) {
                    evaluateSlidingWindow(
                            slidingWindow,
                            patientId,
                            sessionId
                    );
                }

                seq = (seq + 1) % 16;

                Thread.sleep(sampleIntervalMs);
            }

        } catch (Exception ex) {

            System.err.println(
                    "[CLIENT SIMULATOR ERROR] " + ex.getMessage()
            );

            isRecording = false;

            SwingUtilities.invokeLater(() ->
                    gui.onAcquisitionError(
                            "Connection lost to Hospital Server during telemetry stream."
                    )
            );
        }
    }

    // ---------------- REAL BITALINO ACQUISITION ----------------

    private void runRealBitalinoAcquisition(
            String patientId,
            String sessionId) {

        BITalino bitalino = null;

        long sessionStartTime = System.currentTimeMillis();

        int sampleCounter = 0;

        int samplingHz = ConfigLoader.getBitalinoSamplingHz();
        int windowSamples = samplingHz * 10;

        LinkedList<SignalProcessor.ProcessedSample> slidingWindow =
                new LinkedList<>();

        try {

            bitalino = new BITalino();

            String configuredPort = ConfigLoader.getBitalinoPort();
            String rawPort;

            if ("auto".equalsIgnoreCase(configuredPort)
                    || configuredPort.isEmpty()) {

                Vector<String> ports = bitalino.findDevices();

                if (ports.isEmpty()) {

                    SwingUtilities.invokeLater(() ->
                            gui.onBitalinoNotFound()
                    );

                    isRecording = false;
                    return;
                }

                rawPort = ports.firstElement();

            } else {
                rawPort = configuredPort;
            }

            String port = rawPort.startsWith("/dev/")
                    || rawPort.contains(":")
                    ? rawPort
                    : "/dev/" + rawPort;

            System.out.println(
                    "[BITALINO] Connecting to: " +
                            port + " at " + samplingHz + " Hz"
            );

            bitalino.open(port, samplingHz);

            Thread.sleep(1500);

            // A2 = ECG, A5 = accelerometer.
            bitalino.start(new int[]{1, 4});

            try (Socket socket = new Socket(SERVER_HOST, SERVER_PORT);
                 PrintWriter out = new PrintWriter(
                         socket.getOutputStream(), true);
                 BufferedReader in = new BufferedReader(
                         new InputStreamReader(socket.getInputStream()))) {

                while (isRecording) {

                    Frame[] frames = bitalino.read(10);

                    if (frames != null && frames.length > 0) {

                        for (Frame f : frames) {

                            if (!isRecording) {
                                break;
                            }

                            long elapsedMs =
                                    System.currentTimeMillis() - sessionStartTime;

                            int ecgVal = f.analog[0];

                            int accXVal = 512;
                            int accYVal = 512;
                            int accZVal = f.analog[1];

                            String dataMessage = String.format(
                                    Locale.US,
                                    "DATA;%s;%s;%d;%d;%d;%d;%d;%d",
                                    patientId,
                                    sessionId,
                                    elapsedMs,
                                    f.seq,
                                    accXVal,
                                    accYVal,
                                    accZVal,
                                    ecgVal
                            );

                            out.println(dataMessage);
                            in.readLine();

                            double ax = SignalProcessor.rawToAccG(accXVal);
                            double ay = SignalProcessor.rawToAccG(accYVal);
                            double az = SignalProcessor.rawToAccG(accZVal);

                            double svm =
                                    SignalProcessor.computeSvm(ax, ay, az);

                            double ecgMv =
                                    SignalProcessor.rawToEcgMv(ecgVal);

                            SignalProcessor.ProcessedSample sample =
                                    new SignalProcessor.ProcessedSample(
                                            elapsedMs,
                                            ax,
                                            ay,
                                            az,
                                            svm,
                                            ecgMv
                                    );

                            slidingWindow.addLast(sample);

                            gui.addLiveSample(sample);

                            if (slidingWindow.size() > windowSamples) {
                                slidingWindow.removeFirst();
                            }

                            sampleCounter++;

                            if (sampleCounter % samplingHz == 0
                                    && slidingWindow.size() >= windowSamples) {

                                evaluateBitalinoWindow(
                                        slidingWindow,
                                        patientId,
                                        sessionId
                                );
                            }
                        }
                    }
                }
            }

            bitalino.stop();

        } catch (Exception ex) {

            System.err.println(
                    "[BITALINO ACQUISITION ERROR] " + ex.getMessage()
            );

            isRecording = false;

            SwingUtilities.invokeLater(() ->
                    gui.onAcquisitionError(
                            "BITalino acquisition error: " + ex.getMessage()
                    )
            );

        } finally {

            if (bitalino != null) {
                try {
                    bitalino.close();
                } catch (Exception ignored) {
                }
            }
        }
    }

    private void evaluateBitalinoWindow(
            LinkedList<SignalProcessor.ProcessedSample> window,
            String patientId,
            String sessionId) {

        if (emergencyDispatched
                || System.currentTimeMillis() < alarmCooldownUntilMs) {
            return;
        }

        SignalProcessor.SeizureReport report =
                SignalProcessor.analyzeSession(new ArrayList<>(window));

        if ("HIGH".equalsIgnoreCase(report.riskLevel)) {
            triggerEmergencyAlert(patientId, sessionId, report);
        }
    }

    // ---------------- APPLICATION EXIT ----------------

    public void logout() {

        if (isRecording) {
            stopRecording();
        }

        sendSingleMessageToServer("LOGOUT;" + assignedPatientId);
    }
}
