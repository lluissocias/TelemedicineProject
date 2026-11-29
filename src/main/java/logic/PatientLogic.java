package logic;

import gui.PatientGUI;
import hardware.BITalino;
import hardware.Frame;
import processing.SignalProcessor;
import server.ConfigLoader;
import gui.PatientGUI;

import javax.swing.SwingUtilities;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedList;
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
    private static final int CONNECT_TIMEOUT_MS = 3000;
    private static final int READ_TIMEOUT_MS = 5000;

    private volatile boolean isRecording = false;
    private volatile boolean emergencyDispatched = false;
    private volatile boolean maxDurationReached = false;
    private volatile long alarmCooldownUntilMs = 0L;
    private volatile Thread acquisitionThread;

    private String assignedPatientId = "PATIENT_01";
    private String currentSessionId;

    private int elapsedSeconds = 0;

    private final PatientGUI gui;

    public PatientLogic(PatientGUI gui) {
        this.gui = gui;
    }

    // ---------------- SOCKET & SANITIZATION HELPERS ----------------

    private Socket openConfiguredSocket() throws IOException {
        Socket socket = new Socket();
        socket.connect(new InetSocketAddress(SERVER_HOST, SERVER_PORT), CONNECT_TIMEOUT_MS);
        socket.setSoTimeout(READ_TIMEOUT_MS);
        return socket;
    }

    private static String sanitize(String text) {
        if (text == null) {
            return "";
        }
        return text.trim().replace(";", ",").replaceAll("[\\r\\n]+", " ");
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

    private boolean sendSingleMessageToServer(String message) {
        try (Socket socket = openConfiguredSocket();
             PrintWriter out = new PrintWriter(
                     new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8), true);
             BufferedReader in = new BufferedReader(
                     new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8))) {

            out.println(message);
            String response = in.readLine();
            System.out.println("[CLIENT] Server response: " + response);

            boolean ok = response != null && response.startsWith("ACK_");
            if (message.startsWith("SYMPTOMS")) {
                if (ok) {
                    gui.showPatientBanner(
                            "Daily symptom diary transmitted to Hospital Server (" + response + ").",
                            "INFO",
                            true
                    );
                } else {
                    gui.showPatientBanner(
                            "Server rejected symptom diary (" + response + ").",
                            "ERROR",
                            false
                    );
                }
            }
            return ok;

        } catch (Exception ex) {
            System.err.println("[CLIENT ERROR] Connection failed: " + ex.getMessage());
            if (!message.startsWith("EMERGENCY")) {
                gui.showPatientBanner(
                        "Cannot reach Hospital Server (" + SERVER_HOST + ":" + SERVER_PORT + "). Ensure HospitalServer is running.",
                        "ERROR",
                        false
                );
            }
            return false;
        }
    }

    // ---------------- SYMPTOM DIARY ----------------

    public void sendSymptoms(
            boolean aura,
            double sleep,
            int stress,
            String notes) {

        notes = sanitize(notes);
        if (notes.isEmpty()) {
            notes = "None";
        }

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

        currentSessionId = "SES_" + assignedPatientId + "_" + System.currentTimeMillis();
        isRecording = true;
        emergencyDispatched = false;
        maxDurationReached = false;
        alarmCooldownUntilMs = 0L;
        elapsedSeconds = 0;

        String modeLabel = useBitalino
                ? "BITalino"
                : (seizureSimulation ? "Sim: Seizure" : "Sim: Normal");

        gui.onRecordingStarted(modeLabel, currentSessionId, seizureSimulation);

        acquisitionThread = new Thread(() -> {
            if (useBitalino) {
                runRealBitalinoAcquisition(assignedPatientId, currentSessionId);
            } else {
                runSimulatedAcquisition(assignedPatientId, currentSessionId, seizureSimulation);
            }
        }, "AcquisitionThread");
        acquisitionThread.start();
    }

    public void updateElapsedTime() {
        if (!isRecording) {
            return;
        }
        elapsedSeconds++;
        if (elapsedSeconds >= MAX_RECORDING_SECONDS) {
            maxDurationReached = true;
            isRecording = false; // El hilo de adquisición cerrará sesión y enviará END_SESSION
        } else {
            gui.onRecordingTimeUpdated(elapsedSeconds, MIN_RECORDING_SECONDS);
        }
    }

    public void stopRecording() {
        // No bloquea el EDT: solo indica al hilo de adquisición que cierre limpiamente
        isRecording = false;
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
            int requiredWindowSize,
            String patientId,
            String sessionId,
            PrintWriter out,
            BufferedReader in) throws IOException {

        if (emergencyDispatched || window.size() < requiredWindowSize) {
            return;
        }
        if (System.currentTimeMillis() < alarmCooldownUntilMs) {
            return;
        }

        SignalProcessor.SeizureReport liveReport =
                SignalProcessor.analyzeSession(new ArrayList<>(window));
        if ("HIGH".equalsIgnoreCase(liveReport.riskLevel)) {
            triggerEmergencyAlert(patientId, sessionId, liveReport, out, in);
        }
    }

    private void triggerEmergencyAlert(
            String patientId,
            String sessionId,
            SignalProcessor.SeizureReport liveReport,
            PrintWriter out,
            BufferedReader in) throws IOException {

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

        out.println(emergencyMsg);
        String ack = in.readLine();
        if (ack == null || !ack.startsWith("ACK_EMERGENCY")) {
            throw new IOException("Server did not acknowledge emergency alert: " + ack);
        }

        SwingUtilities.invokeLater(() ->
                gui.onEmergencyDetected(liveReport.estimatedBpm, liveReport.stdDevSvm));
    }

    // ---------------- SIMULATED ACQUISITION ----------------

    private void runSimulatedAcquisition(
            String patientId,
            String sessionId,
            boolean seizureMode) {

        int seq = 0;
        int sampleCounter = 0;
        final int sampleIntervalMs = 20; // 50 Hz
        LinkedList<SignalProcessor.ProcessedSample> slidingWindow = new LinkedList<>();
        boolean sessionStarted = false;
        boolean hadError = false;

        try (Socket socket = openConfiguredSocket();
             PrintWriter out = new PrintWriter(
                     new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8), true);
             BufferedReader in = new BufferedReader(
                     new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8))) {

            // 1. Iniciar sesión en el mismo socket
            out.println("START_SESSION;" + patientId + ";" + sessionId + ";" + getFormattedDateTime());
            String startAck = in.readLine();
            if (startAck == null || !startAck.startsWith("ACK_START_SESSION")) {
                throw new IOException("Server rejected START_SESSION: " + startAck);
            }
            sessionStarted = true;

            long sessionStartTime = System.currentTimeMillis();

            // 2. Bucle de muestras
            while (isRecording) {
                long elapsedMs = System.currentTimeMillis() - sessionStartTime;
                double tSec = elapsedMs / 1000.0;

                double hrHz = seizureMode ? 2.25 : 1.20;
                double beatPhase = (tSec * hrHz) % 1.0;

                int simulatedEcg = 512 + (int) (Math.random() * 8 - 4);
                if (beatPhase < 0.06) simulatedEcg += 25;
                else if (beatPhase >= 0.12 && beatPhase < 0.15) simulatedEcg -= 35;
                else if (beatPhase >= 0.15 && beatPhase < 0.20) simulatedEcg += 260;
                else if (beatPhase >= 0.20 && beatPhase < 0.24) simulatedEcg -= 60;
                else if (beatPhase >= 0.32 && beatPhase < 0.44) simulatedEcg += 45;

                int simulatedAccX, simulatedAccY, simulatedAccZ;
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

                String dataMessage = String.format(
                        Locale.US,
                        "DATA;%s;%s;%d;%d;%d;%d;%d;%d",
                        patientId, sessionId, elapsedMs, seq,
                        simulatedAccX, simulatedAccY, simulatedAccZ, simulatedEcg
                );

                out.println(dataMessage);
                String ack = in.readLine();
                if (ack == null || !ack.startsWith("ACK_DATA")) {
                    throw new IOException("Connection lost or server rejected DATA: " + ack);
                }

                double ax = SignalProcessor.rawToAccG(simulatedAccX);
                double ay = SignalProcessor.rawToAccG(simulatedAccY);
                double az = SignalProcessor.rawToAccG(simulatedAccZ);
                double svm = SignalProcessor.computeSvm(ax, ay, az);
                double ecgMv = SignalProcessor.rawToEcgMv(simulatedEcg);

                SignalProcessor.ProcessedSample sample =
                        new SignalProcessor.ProcessedSample(elapsedMs, ax, ay, az, svm, ecgMv);
                slidingWindow.addLast(sample);
                gui.addLiveSample(sample);

                if (slidingWindow.size() > WINDOW_SIZE_SAMPLES) {
                    slidingWindow.removeFirst();
                }

                sampleCounter++;
                if (sampleCounter % EVALUATION_STEP_SAMPLES == 0) {
                    evaluateSlidingWindow(slidingWindow, WINDOW_SIZE_SAMPLES, patientId, sessionId, out, in);
                }

                seq = (seq + 1) % 16;
                Thread.sleep(sampleIntervalMs);
            }

            // 3. Cierre ordenado de sesión en el mismo socket
            if (sessionStarted) {
                out.println("END_SESSION;" + patientId + ";" + sessionId + ";" + getFormattedDateTime());
                in.readLine();
            }

        } catch (Exception ex) {
            hadError = true;
            System.err.println("[CLIENT SIMULATOR ERROR] " + ex.getMessage());
            isRecording = false;
            SwingUtilities.invokeLater(() ->
                    gui.onAcquisitionError("Connection lost to Hospital Server during telemetry stream."));
        } finally {
            isRecording = false;
            if (!hadError) {
                if (maxDurationReached) {
                    gui.onRecordingStopped(sessionId);
                    gui.onMaximumRecordingTimeReached(MAX_RECORDING_SECONDS);
                } else {
                    gui.onRecordingStopped(sessionId);
                }
            }
        }
    }

    // ---------------- REAL BITALINO ACQUISITION ----------------

    private void runRealBitalinoAcquisition(
            String patientId,
            String sessionId) {

        BITalino bitalino = null;
        int sampleCounter = 0;
        int samplingHz = ConfigLoader.getBitalinoSamplingHz();
        int windowSamples = samplingHz * 10;
        LinkedList<SignalProcessor.ProcessedSample> slidingWindow = new LinkedList<>();
        boolean sessionStarted = false;
        boolean hadError = false;
        boolean deviceNotFound = false;

        try {
            bitalino = new BITalino();
            String configuredPort = ConfigLoader.getBitalinoPort();
            String rawPort;

            if ("auto".equalsIgnoreCase(configuredPort) || configuredPort.isEmpty()) {
                Vector<String> ports = bitalino.findDevices();
                if (ports.isEmpty()) {
                    deviceNotFound = true;
                    isRecording = false;
                    SwingUtilities.invokeLater(gui::onBitalinoNotFound);
                    return;
                }
                rawPort = ports.firstElement();
            } else {
                rawPort = configuredPort;
            }

            boolean isWindows = System.getProperty("os.name").toLowerCase(Locale.ROOT).contains("win");
            String port = (isWindows || rawPort.startsWith("/dev/") || rawPort.contains(":"))
                    ? rawPort
                    : "/dev/" + rawPort;

            System.out.println("[BITALINO] Connecting to: " + port + " at " + samplingHz + " Hz");
            bitalino.open(port, samplingHz);
            Thread.sleep(1500);
            bitalino.start(new int[]{1, 4}); // A2 = ECG, A5 = ACC

            try (Socket socket = openConfiguredSocket();
                 PrintWriter out = new PrintWriter(
                         new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8), true);
                 BufferedReader in = new BufferedReader(
                         new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8))) {

                out.println("START_SESSION;" + patientId + ";" + sessionId + ";" + getFormattedDateTime());
                String startAck = in.readLine();
                if (startAck == null || !startAck.startsWith("ACK_START_SESSION")) {
                    throw new IOException("Server rejected START_SESSION: " + startAck);
                }
                sessionStarted = true;

                while (isRecording) {
                    Frame[] frames = bitalino.read(10);
                    if (frames == null || frames.length == 0) {
                        throw new IOException("No frames received from BITalino");
                    }

                    for (Frame f : frames) {
                        if (!isRecording) {
                            break;
                        }

                        // Timestamp real derivado de la frecuencia de muestreo
                        long elapsedMs = Math.round(sampleCounter * (1000.0 / samplingHz));
                        int ecgVal = f.analog[0];
                        int accXVal = 512;
                        int accYVal = 512;
                        int accZVal = f.analog[1];

                        String dataMessage = String.format(
                                Locale.US,
                                "DATA;%s;%s;%d;%d;%d;%d;%d;%d",
                                patientId, sessionId, elapsedMs, f.seq,
                                accXVal, accYVal, accZVal, ecgVal
                        );

                        out.println(dataMessage);
                        String ack = in.readLine();
                        if (ack == null || !ack.startsWith("ACK_DATA")) {
                            throw new IOException("Server disconnected during BITalino stream: " + ack);
                        }

                        double ax = SignalProcessor.rawToAccG(accXVal);
                        double ay = SignalProcessor.rawToAccG(accYVal);
                        double az = SignalProcessor.rawToAccG(accZVal);
                        double svm = SignalProcessor.computeSvm(ax, ay, az);
                        double ecgMv = SignalProcessor.rawToEcgMv(ecgVal);

                        SignalProcessor.ProcessedSample sample =
                                new SignalProcessor.ProcessedSample(elapsedMs, ax, ay, az, svm, ecgMv);
                        slidingWindow.addLast(sample);
                        gui.addLiveSample(sample);

                        if (slidingWindow.size() > windowSamples) {
                            slidingWindow.removeFirst();
                        }

                        sampleCounter++;
                        if (sampleCounter % samplingHz == 0) {
                            evaluateSlidingWindow(slidingWindow, windowSamples, patientId, sessionId, out, in);
                        }
                    }
                }

                if (sessionStarted) {
                    out.println("END_SESSION;" + patientId + ";" + sessionId + ";" + getFormattedDateTime());
                    in.readLine();
                }
            }

            bitalino.stop();

        } catch (Exception ex) {
            hadError = true;
            System.err.println("[BITALINO ACQUISITION ERROR] " + ex.getMessage());
            isRecording = false;
            // Si falló BITalino pero el servidor sigue vivo, cerramos la sesión abierta
            if (sessionStarted) {
                sendSingleMessageToServer("END_SESSION;" + patientId + ";" + sessionId + ";" + getFormattedDateTime());
            }
            SwingUtilities.invokeLater(() ->
                    gui.onAcquisitionError("BITalino acquisition error: " + ex.getMessage()));
        } finally {
            isRecording = false;
            if (bitalino != null) {
                try {
                    bitalino.close();
                } catch (Exception ignored) {}
            }
            if (!hadError && !deviceNotFound) {
                if (maxDurationReached) {
                    gui.onRecordingStopped(sessionId);
                    gui.onMaximumRecordingTimeReached(MAX_RECORDING_SECONDS);
                } else {
                    gui.onRecordingStopped(sessionId);
                }
            }
        }
    }

    // ---------------- APPLICATION EXIT ----------------

    public void logoutAsync(Runnable onFinished) {
        new Thread(() -> {
            isRecording = false;
            Thread t = acquisitionThread;
            if (t != null && t.isAlive()) {
                try {
                    t.join(2500);
                } catch (InterruptedException ignored) {
                    Thread.currentThread().interrupt();
                }
            }
            sendSingleMessageToServer("LOGOUT;" + assignedPatientId);
            if (onFinished != null) {
                SwingUtilities.invokeLater(onFinished);
            }
        }, "LogoutThread").start();
    }
}