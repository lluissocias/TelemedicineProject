package logic;

import gui.PatientGUI;
import hardware.BITalino;
import hardware.Frame;
import processing.SignalProcessor;
import server.ConfigLoader;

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
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Manages the business logic, biosignal acquisition, real-time sliding-window
 * seizure detection, and TCP communication for the patient telemedicine portal.
 * Supports both real BITalino hardware streaming and synthetic signal simulation.
 */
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

    // Mantiene la sesión RFCOMM de BITalino abierta entre grabaciones para evitar el bloqueo de macOS
    private BITalino activeBitalino = null;

    private String assignedPatientId = "PATIENT_01";
    private String currentSessionId;

    private int elapsedSeconds = 0;

    private final PatientGUI gui;

    /**
     * Creates a new {@code PatientLogic} controller bound to the given GUI view.
     *
     * @param gui patient portal graphical interface used for status callbacks
     */
    public PatientLogic(PatientGUI gui) {
        this.gui = gui;
    }

    // ---------------- SOCKET & SANITIZATION HELPERS ----------------

    /**
     * Opens a TCP socket connected to the configured hospital server with
     * connection and read timeouts applied.
     *
     * @return connected and configured {@link Socket}
     * @throws IOException if the connection fails or times out
     */
    private Socket openConfiguredSocket() throws IOException {
        Socket socket = new Socket();
        socket.connect(new InetSocketAddress(SERVER_HOST, SERVER_PORT), CONNECT_TIMEOUT_MS);
        socket.setSoTimeout(READ_TIMEOUT_MS);
        return socket;
    }

    /**
     * Sanitizes free-text input to prevent protocol delimiter collisions by
     * replacing semicolons with commas and collapsing line breaks into spaces.
     *
     * @param text raw input text, possibly {@code null}
     * @return sanitized, trimmed string (never {@code null})
     */
    private static String sanitize(String text) {
        if (text == null) {
            return "";
        }
        return text.trim().replace(";", ",").replaceAll("[\\r\\n]+", " ");
    }

    // ---------------- PATIENT LOGIN ----------------

    /**
     * Validates a numeric patient ID and assigns it in canonical {@code PATIENT_XX} format.
     *
     * @param rawId raw numeric string entered by the patient
     * @return {@code true} if the ID is a valid non-negative integer; {@code false} otherwise
     */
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

    /**
     * Returns the currently assigned canonical patient identifier.
     *
     * @return patient ID string (e.g., {@code "PATIENT_01"})
     */
    public String getAssignedPatientId() {
        return assignedPatientId;
    }

    // ---------------- DATE AND TIME ----------------

    /**
     * Returns the current local timestamp formatted as {@code yyyy-MM-dd HH:mm:ss}.
     *
     * @return formatted date-time string
     */
    private static String getFormattedDateTime() {
        return LocalDateTime.now().format(DATE_FORMATTER);
    }

    // ---------------- SERVER COMMUNICATION ----------------

    /**
     * Transmits a single-line protocol message to the hospital server, waits for
     * an acknowledgement, and updates the GUI banner on symptom diary or network errors.
     *
     * @param message formatted protocol command
     * @return {@code true} if the server responded with an {@code ACK_} prefix; {@code false} otherwise
     */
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

    /**
     * Formats and asynchronously transmits a daily symptom diary entry to the hospital server.
     *
     * @param aura   {@code true} if the patient experienced a pre-ictal aura
     * @param sleep  hours of sleep recorded
     * @param stress self-reported stress level
     * @param notes  optional free-text notes (defaults to {@code "None"} if blank)
     */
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

    /**
     * Indicates whether a telemetry recording session is currently active.
     *
     * @return {@code true} if recording is in progress
     */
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

    /**
     * Starts a new telemetry recording session on a background thread using either
     * a physical BITalino device or the built-in biosignal simulator.
     *
     * @param seizureSimulation {@code true} to simulate seizure patterns (ignored if {@code useBitalino} is {@code true})
     * @param useBitalino       {@code true} to acquire from real BITalino hardware; {@code false} for simulation
     */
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

    /**
     * Increments the elapsed session timer by one second and automatically stops
     * recording once {@link #MAX_RECORDING_SECONDS} is reached.
     */
    public void updateElapsedTime() {
        if (!isRecording) {
            return;
        }
        elapsedSeconds++;
        if (elapsedSeconds >= MAX_RECORDING_SECONDS) {
            maxDurationReached = true;
            isRecording = false;
        } else {
            gui.onRecordingTimeUpdated(elapsedSeconds, MIN_RECORDING_SECONDS);
        }
    }

    public void stopRecording() {
        isRecording = false;
    }

    // ---------------- FALSE ALARM CANCELLATION ----------------

    /**
     * Cancels an active emergency alert as a false alarm, applies a 10-second
     * cooldown to prevent immediate re-triggering, and logs a patient self-report
     * clinical note on the server.
     */
    public void cancelFalseAlarm() {
        if (!emergencyDispatched) {
            return;
        }

        emergencyDispatched = false;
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

    /**
     * Evaluates the current sliding window of biosignal samples and dispatches
     * an emergency alert if the seizure risk level reaches {@code HIGH}.
     *
     * @param window             rolling buffer of recent processed samples
     * @param requiredWindowSize minimum number of samples required before evaluation
     * @param patientId          canonical patient identifier
     * @param sessionId          active session identifier
     * @param out                socket writer for transmitting emergency alerts
     * @param in                 socket reader for receiving server acknowledgements
     * @throws IOException if dispatching the emergency alert fails
     */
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

    /**
     * Sends an {@code EMERGENCY} protocol alert to the hospital server and notifies
     * the GUI on the Swing Event Dispatch Thread.
     *
     * @param patientId  canonical patient identifier
     * @param sessionId  active session identifier
     * @param liveReport seizure report that triggered the alert
     * @param out        socket writer
     * @param in         socket reader
     * @throws IOException if the server does not acknowledge the emergency alert
     */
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

    /**
     * Runs a 50 Hz synthetic ECG and accelerometer acquisition loop, streaming
     * samples to the server and performing live sliding-window seizure analysis.
     *
     * @param patientId   canonical patient identifier
     * @param sessionId   generated session identifier
     * @param seizureMode {@code true} to synthesize tachycardia and 5 Hz tremor; {@code false} for normal baseline
     */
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

            out.println("START_SESSION;" + patientId + ";" + sessionId + ";" + getFormattedDateTime());
            String startAck = in.readLine();
            if (startAck == null || !startAck.startsWith("ACK_START_SESSION")) {
                throw new IOException("Server rejected START_SESSION: " + startAck);
            }
            sessionStarted = true;

            long sessionStartTime = System.currentTimeMillis();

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

    private synchronized void closeActiveBitalino() {
        if (activeBitalino != null) {
            try {
                activeBitalino.close();
            } catch (Exception ignored) {
            } finally {
                activeBitalino = null;
            }
        }
    }

    private String resolveBitalinoPort(BITalino probe) {
        String configuredPort = ConfigLoader.getBitalinoPort();
        String rawPort;

        if ("auto".equalsIgnoreCase(configuredPort) || configuredPort.isEmpty()) {
            Vector<String> ports = probe.findDevices();
            if (ports.isEmpty()) {
                return null;
            }
            rawPort = ports.firstElement();
        } else {
            rawPort = configuredPort;
        }

        return BITalino.normalizePortPath(rawPort);
    }

    /**
     * Discovers and connects to a physical BITalino board, streams live ECG (A2)
     * and accelerometer (A5) frames to the hospital server, and performs real-time
     * sliding-window seizure detection.
     */
    private void runRealBitalinoAcquisition(
            String patientId,
            String sessionId) {

        int sampleCounter = 0;
        int samplingHz = ConfigLoader.getBitalinoSamplingHz();
        int windowSamples = samplingHz * 10;
        LinkedList<SignalProcessor.ProcessedSample> slidingWindow = new LinkedList<>();
        boolean sessionStarted = false;
        boolean hadError = false;
        boolean deviceNotFound = false;

        try {
            int[] channels = new int[]{1, 4}; // A2 = ECG, A5 = ACC

            // Si ya tenemos el enlace abierto de una grabación anterior, reutilizamos la conexión RFCOMM
            if (activeBitalino != null && activeBitalino.isConnected()) {
                try {
                    System.out.println("[BITALINO] Reusing active Bluetooth connection at " + samplingHz + " Hz");
                    activeBitalino.start(channels);
                } catch (Exception reuseEx) {
                    System.out.println("[BITALINO] Active link stale, reopening port...");
                    closeActiveBitalino();
                }
            }

            if (activeBitalino == null || !activeBitalino.isConnected()) {
                BITalino freshBitalino = new BITalino();
                String port = resolveBitalinoPort(freshBitalino);
                if (port == null) {
                    deviceNotFound = true;
                    isRecording = false;
                    SwingUtilities.invokeLater(gui::onBitalinoNotFound);
                    return;
                }

                System.out.println("[BITALINO] Connecting to: " + port + " at " + samplingHz + " Hz");
                freshBitalino.open(port, samplingHz);
                activeBitalino = freshBitalino;
                activeBitalino.start(channels);
            }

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

                BlockingQueue<String> outboundQueue = new LinkedBlockingQueue<>(2000);
                AtomicReference<Exception> networkError = new AtomicReference<>(null);

                Thread senderThread = new Thread(() -> {
                    try {
                        while (isRecording && networkError.get() == null) {
                            String msg = outboundQueue.poll(100, TimeUnit.MILLISECONDS);
                            if (msg == null) continue;
                            synchronized (out) {
                                out.println(msg);
                                String ack = in.readLine();
                                if (ack == null || !ack.startsWith("ACK_")) {
                                    throw new IOException("Server disconnected during BITalino stream: " + ack);
                                }
                            }
                        }
                    } catch (Exception e) {
                        if (isRecording) {
                            networkError.set(e);
                            isRecording = false;
                        }
                    }
                }, "BitalinoTcpSenderThread");
                senderThread.start();

                while (isRecording) {
                    if (networkError.get() != null) {
                        throw networkError.get();
                    }

                    Frame[] frames = activeBitalino.read(10);
                    if (frames == null || frames.length == 0) {
                        throw new IOException("No frames received from BITalino");
                    }

                    for (Frame f : frames) {
                        if (!isRecording) {
                            break;
                        }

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

                        if (!outboundQueue.offer(dataMessage)) {
                            throw new IOException("Telemetry buffer overflow: server too slow");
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
                            synchronized (out) {
                                evaluateSlidingWindow(slidingWindow, windowSamples, patientId, sessionId, out, in);
                            }
                        }
                    }
                }

                senderThread.join(2000);
                if (networkError.get() != null) {
                    throw networkError.get();
                }

                if (sessionStarted) {
                    synchronized (out) {
                        out.println("END_SESSION;" + patientId + ";" + sessionId + ";" + getFormattedDateTime());
                        in.readLine();
                    }
                }
            }

            // Detener el muestreo dejando el puerto Bluetooth abierto en reposo para la siguiente grabación
            if (activeBitalino != null) {
                activeBitalino.stop();
            }

        } catch (Exception ex) {
            hadError = true;
            System.err.println("[BITALINO ACQUISITION ERROR] " + ex.getMessage());
            isRecording = false;
            closeActiveBitalino();
            if (sessionStarted) {
                sendSingleMessageToServer("END_SESSION;" + patientId + ";" + sessionId + ";" + getFormattedDateTime());
            }
            SwingUtilities.invokeLater(() ->
                    gui.onAcquisitionError("BITalino acquisition error: " + ex.getMessage()));
        } finally {
            isRecording = false;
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

    // ---------------- PATIENT SWITCH & APPLICATION EXIT ----------------

    /**
     * Logs out the current patient profile on the server while keeping the active
     * BITalino Bluetooth link open so the next patient can record without re-pairing.
     *
     * @param onReady optional callback executed on the Swing EDT once logout completes
     */
    public void switchPatientAsync(Runnable onReady) {
        new Thread(() -> {
            isRecording = false;
            Thread t = acquisitionThread;
            if (t != null && t.isAlive()) {
                try {
                    t.join(6000);
                } catch (InterruptedException ignored) {
                    Thread.currentThread().interrupt();
                }
            }
            sendSingleMessageToServer("LOGOUT;" + assignedPatientId);
            if (onReady != null) {
                SwingUtilities.invokeLater(onReady);
            }
        }, "SwitchPatientThread").start();
    }

    /**
     * Safely closes any open BITalino hardware connection when exiting from the login screen.
     *
     * @param onFinished optional callback executed on the Swing EDT once hardware is released
     */
    public void closeHardwareOnlyAsync(Runnable onFinished) {
        new Thread(() -> {
            isRecording = false;
            Thread t = acquisitionThread;
            if (t != null && t.isAlive()) {
                try {
                    t.join(4000);
                } catch (InterruptedException ignored) {
                    Thread.currentThread().interrupt();
                }
            }
            closeActiveBitalino();
            if (onFinished != null) {
                SwingUtilities.invokeLater(onFinished);
            }
        }, "CloseHardwareThread").start();
    }

    /**
     * Stops any ongoing acquisition, waits briefly for the acquisition thread to finish,
     * releases BITalino hardware, sends a {@code LOGOUT} notification to the server,
     * and invokes the completion callback on the Swing Event Dispatch Thread.
     *
     * @param onFinished optional callback executed once logout completes
     */
    public void logoutAsync(Runnable onFinished) {
        new Thread(() -> {
            isRecording = false;
            Thread t = acquisitionThread;
            if (t != null && t.isAlive()) {
                try {
                    // Dar tiempo suficiente a que termine read(10), END_SESSION y stop()
                    t.join(6000);
                } catch (InterruptedException ignored) {
                    Thread.currentThread().interrupt();
                }
            }
            closeActiveBitalino();
            sendSingleMessageToServer("LOGOUT;" + assignedPatientId);
            if (onFinished != null) {
                SwingUtilities.invokeLater(onFinished);
            }
        }, "LogoutThread").start();
    }
}