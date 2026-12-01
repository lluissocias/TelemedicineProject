package server;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketException;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Multi-threaded TCP server for the NeuroMonitor epilepsy telemedicine platform.
 * <p>
 * Managed exclusively through {@link gui.ServerGUI}. Listens for incoming patient
 * and doctor portal connections and persists biosignal telemetry, symptom journals,
 * emergency alerts, and clinical annotations into SQLite.
 */
public class HospitalServer {

    /**
     * Listener interface for forwarding server lifecycle events and logs to the GUI.
     */
    public interface ServerEventListener {
        void onLog(String message, boolean isError);
        void onClientCountChanged(int activeClients);
        void onServerStateChanged(boolean running);
    }

    private static final int PORT = ConfigLoader.getServerPort();
    private static final AtomicInteger activeClients = new AtomicInteger(0);
    private static final List<Socket> activeSockets = new CopyOnWriteArrayList<>();
    private static final Object ALERT_LOCK = new Object();

    private static ExecutorService clientPool;
    private static volatile boolean running = false;
    private static ServerSocket serverSocket;
    private static Thread acceptThread;
    private static volatile ServerEventListener eventListener;

    // Prevent instantiation
    private HospitalServer() {
    }

    // ---------------- LISTENER & STATUS API ----------------

    public static void setEventListener(ServerEventListener listener) {
        eventListener = listener;
    }

    public static boolean isRunning() {
        return running;
    }

    public static int getActiveClientCount() {
        return activeClients.get();
    }

    public static int getPort() {
        return PORT;
    }

    private static void log(String message) {
        System.out.println(message);
        ServerEventListener listener = eventListener;
        if (listener != null) {
            listener.onLog(message, false);
        }
    }

    private static void logError(String message) {
        System.err.println(message);
        ServerEventListener listener = eventListener;
        if (listener != null) {
            listener.onLog(message, true);
        }
    }

    private static void notifyClientCount() {
        ServerEventListener listener = eventListener;
        if (listener != null) {
            listener.onClientCountChanged(activeClients.get());
        }
    }

    private static void notifyServerState(boolean isNowRunning) {
        ServerEventListener listener = eventListener;
        if (listener != null) {
            listener.onServerStateChanged(isNowRunning);
        }
    }

    // ---------------- LIFECYCLE CONTROL ----------------

    /**
     * Starts the TCP server on a background thread.
     */
    public static synchronized void startServerAsync() {
        if (running) {
            return;
        }
        acceptThread = new Thread(HospitalServer::runServerLoop, "HospitalServerAcceptThread");
        acceptThread.start();
    }

    /**
     * Initiates a controlled server shutdown, closing the listening socket
     * and disconnecting all active clients cleanly.
     */
    public static synchronized void stopServer() {
        if (!running) {
            return;
        }
        log("[SERVER] Initiating server shutdown...");
        running = false;
        try {
            if (serverSocket != null && !serverSocket.isClosed()) {
                serverSocket.close();
            }
        } catch (Exception e) {
            logError("[SERVER SHUTDOWN ERROR] " + e.getMessage());
        }
    }

    private static void runServerLoop() {
        log("====================================================");
        log("   NEUROMONITOR - HOSPITAL TELEMEDICINE SERVER");
        log("====================================================");

        DatabaseManager.initializeDatabase();
        clientPool = Executors.newCachedThreadPool();
        running = true;
        notifyServerState(true);

        try {
            serverSocket = new ServerSocket();
            serverSocket.setReuseAddress(true);
            serverSocket.bind(new InetSocketAddress(PORT));

            log("[HOSPITAL SERVER] Listening for TCP connections on port " + PORT + "...");

            while (running) {
                try {
                    Socket clientSocket = serverSocket.accept();
                    activeClients.incrementAndGet();
                    activeSockets.add(clientSocket);
                    notifyClientCount();
                    clientPool.submit(new ClientHandler(clientSocket));
                } catch (SocketException se) {
                    if (!running) {
                        log("[HOSPITAL SERVER] Server socket closed cleanly.");
                    } else {
                        throw se;
                    }
                }
            }
        } catch (Exception e) {
            if (running) {
                logError("[HOSPITAL SERVER ERROR] " + e.getMessage());
                e.printStackTrace();
            }
        } finally {
            running = false;
            shutdownActiveClients();
            notifyServerState(false);
            log("[HOSPITAL SERVER] Server terminated safely.");
        }
    }

    /**
     * Closes all currently open client sockets and gracefully shuts down the
     * client thread pool, forcing termination if workers do not finish within 3 seconds.
     */
    private static void shutdownActiveClients() {
        for (Socket s : activeSockets) {
            try {
                if (!s.isClosed()) {
                    s.close();
                }
            } catch (Exception ignored) {}
        }
        activeSockets.clear();
        activeClients.set(0);
        notifyClientCount();

        if (clientPool != null) {
            clientPool.shutdown();
            try {
                if (!clientPool.awaitTermination(3, TimeUnit.SECONDS)) {
                    clientPool.shutdownNow();
                }
            } catch (InterruptedException e) {
                clientPool.shutdownNow();
                Thread.currentThread().interrupt();
            }
        }
    }

    // ---------------- MULTI-THREADED CLIENT PROTOCOL HANDLER ----------------

    private static class ClientHandler implements Runnable {
        private final Socket socket;

        public ClientHandler(Socket socket) {
            this.socket = socket;
        }

        @Override
        public void run() {
            try (BufferedReader in = new BufferedReader(
                    new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
                 PrintWriter out = new PrintWriter(
                         new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8), true);
                 Connection conn = DatabaseManager.connect()) {

                String message;
                while (running && (message = in.readLine()) != null) {
                    if (message.trim().isEmpty()) {
                        continue;
                    }
                    handleProtocolMessage(message.trim(), out, conn);
                }
            } catch (Exception e) {
                if (running) {
                    logError("[CLIENT HANDLER] Client disconnected: " + e.getMessage());
                }
            } finally {
                activeSockets.remove(socket);
                int remaining = activeClients.decrementAndGet();
                if (remaining < 0) {
                    activeClients.set(0);
                }
                notifyClientCount();
                try {
                    socket.close();
                } catch (Exception ignored) {}
            }
        }

        private void handleProtocolMessage(String message, PrintWriter out, Connection conn) {
            try {
                if (message.startsWith("SYMPTOMS;")) {
                    // Format: SYMPTOMS;patientId;entryDate;aura;sleepHours;stressLevel;notes
                    String[] parts = message.split(";", 7);
                    if (parts.length >= 7) {
                        String patientId = parts[1].trim();
                        String entryDate = parts[2].trim();
                        boolean aura = Boolean.parseBoolean(parts[3].trim());
                        double sleepHours = Double.parseDouble(parts[4].trim().replace(",", "."));
                        int stressLevel = Integer.parseInt(parts[5].trim());
                        String notes = parts[6];

                        int nextJournalNum = 1;
                        try (PreparedStatement countStmt = conn.prepareStatement(
                                "SELECT COUNT(*) FROM journals WHERE patient_id = ?")) {
                            countStmt.setString(1, patientId);
                            try (ResultSet rs = countStmt.executeQuery()) {
                                if (rs.next()) {
                                    nextJournalNum = rs.getInt(1) + 1;
                                }
                            }
                        }
                        String journalCode = String.format("JRN_%s_%03d", patientId, nextJournalNum);

                        try (PreparedStatement pstmt = conn.prepareStatement(
                                "INSERT INTO journals (journal_code, patient_id, entry_date, aura, sleep_hours, stress_level, notes) VALUES (?, ?, ?, ?, ?, ?, ?)")) {
                            pstmt.setString(1, journalCode);
                            pstmt.setString(2, patientId);
                            pstmt.setString(3, entryDate);
                            pstmt.setInt(4, aura ? 1 : 0);
                            pstmt.setDouble(5, sleepHours);
                            pstmt.setInt(6, stressLevel);
                            pstmt.setString(7, notes);
                            pstmt.executeUpdate();
                        }

                        log("[SERVER] Saved daily symptom journal " + journalCode + " for " + patientId);
                        out.println("ACK_SYMPTOMS;" + journalCode);
                    } else {
                        out.println("ERR_INVALID_SYMPTOMS_FORMAT");
                    }

                } else if (message.startsWith("START_SESSION;")) {
                    // Format: START_SESSION;patientId;sessionId;startTime
                    String[] parts = message.split(";", 4);
                    if (parts.length >= 4) {
                        String patientId = parts[1].trim();
                        String sessionId = parts[2].trim();
                        String startTime = parts[3].trim();

                        try (PreparedStatement pstmt = conn.prepareStatement(
                                "INSERT INTO sessions (session_id, patient_id, start_time, end_time) VALUES (?, ?, ?, NULL)")) {
                            pstmt.setString(1, sessionId);
                            pstmt.setString(2, patientId);
                            pstmt.setString(3, startTime);
                            pstmt.executeUpdate();
                        }

                        log("[SERVER] Started telemetry session " + sessionId + " for " + patientId);
                        out.println("ACK_START_SESSION");
                    } else {
                        out.println("ERR_INVALID_START_SESSION");
                    }

                } else if (message.startsWith("DATA;")) {
                    // Format: DATA;patientId;sessionId;elapsedMs;seq;accX;accY;accZ;ecgRaw
                    String[] parts = message.split(";");
                    if (parts.length >= 9) {
                        String sessionId = parts[2].trim();
                        long elapsedMs = Long.parseLong(parts[3].trim());
                        int seq = Integer.parseInt(parts[4].trim());
                        int accX = Integer.parseInt(parts[5].trim());
                        int accY = Integer.parseInt(parts[6].trim());
                        int accZ = Integer.parseInt(parts[7].trim());
                        int ecgRaw = Integer.parseInt(parts[8].trim());

                        try (PreparedStatement pstmt = conn.prepareStatement(
                                "INSERT INTO biosignals (session_id, elapsed_ms, seq, acc_x, acc_y, acc_z, ecg_raw) VALUES (?, ?, ?, ?, ?, ?, ?)")) {
                            pstmt.setString(1, sessionId);
                            pstmt.setLong(2, elapsedMs);
                            pstmt.setInt(3, seq);
                            pstmt.setInt(4, accX);
                            pstmt.setInt(5, accY);
                            pstmt.setInt(6, accZ);
                            pstmt.setInt(7, ecgRaw);
                            pstmt.executeUpdate();
                        }
                        out.println("ACK_DATA");
                    } else {
                        out.println("ERR_INVALID_DATA");
                    }

                } else if (message.startsWith("END_SESSION;")) {
                    // Format: END_SESSION;patientId;sessionId;endTime
                    String[] parts = message.split(";", 4);
                    if (parts.length >= 4) {
                        String sessionId = parts[2].trim();
                        String endTime = parts[3].trim();

                        try (PreparedStatement pstmt = conn.prepareStatement(
                                "UPDATE sessions SET end_time = ? WHERE session_id = ?")) {
                            pstmt.setString(1, endTime);
                            pstmt.setString(2, sessionId);
                            pstmt.executeUpdate();
                        }

                        log("[SERVER] Ended telemetry session " + sessionId);
                        out.println("ACK_END_SESSION");
                    } else {
                        out.println("ERR_INVALID_END_SESSION");
                    }

                } else if (message.startsWith("EMERGENCY;")) {
                    // Format: EMERGENCY;patientId;sessionId;alertTime;bpm;stdDevSvm
                    String[] parts = message.split(";", 6);
                    if (parts.length >= 6) {
                        String patientId = parts[1].trim();
                        String sessionId = parts[2].trim();
                        String alertTime = parts[3].trim();
                        double bpm = Double.parseDouble(parts[4].trim().replace(",", "."));
                        double stdSvm = Double.parseDouble(parts[5].trim().replace(",", "."));

                        try (PreparedStatement pstmt = conn.prepareStatement(
                                "INSERT INTO alerts (patient_id, session_id, alert_time, bpm, std_dev_svm, acknowledged) VALUES (?, ?, ?, ?, ?, 0)")) {
                            pstmt.setString(1, patientId);
                            pstmt.setString(2, sessionId);
                            pstmt.setString(3, alertTime);
                            pstmt.setDouble(4, bpm);
                            pstmt.setDouble(5, stdSvm);
                            pstmt.executeUpdate();
                        }

                        logError(String.format(
                                "[EMERGENCY ALERT] Automatic seizure dispatch triggered for %s (Session: %s, HR: %.1f BPM)",
                                patientId, sessionId, bpm));
                        out.println("ACK_EMERGENCY");
                    } else {
                        out.println("ERR_INVALID_EMERGENCY");
                    }

                } else if ("POLL_ALERT".equals(message)) {
                    synchronized (ALERT_LOCK) {
                        try (PreparedStatement selectStmt = conn.prepareStatement(
                                "SELECT id, patient_id, session_id, alert_time, bpm, std_dev_svm FROM alerts WHERE acknowledged = 0 ORDER BY id ASC LIMIT 1");
                             ResultSet rs = selectStmt.executeQuery()) {

                            if (rs.next()) {
                                int alertId = rs.getInt("id");
                                String patientId = rs.getString("patient_id");
                                String sessionId = rs.getString("session_id");
                                String alertTime = rs.getString("alert_time");
                                double bpm = rs.getDouble("bpm");
                                double stdSvm = rs.getDouble("std_dev_svm");

                                try (PreparedStatement ackStmt = conn.prepareStatement(
                                        "UPDATE alerts SET acknowledged = 1 WHERE id = ?")) {
                                    ackStmt.setInt(1, alertId);
                                    ackStmt.executeUpdate();
                                }

                                out.println("ALERT_FOUND;" + patientId + ";" + sessionId + ";" + alertTime + ";" + bpm + ";" + stdSvm);
                            } else {
                                out.println("NO_ALERT");
                            }
                        }
                    }

                } else if (message.startsWith("GET_PATIENTS")) {
                    String sql = "SELECT DISTINCT patient_id FROM journals "
                            + "UNION "
                            + "SELECT DISTINCT patient_id FROM sessions "
                            + "UNION "
                            + "SELECT DISTINCT patient_id FROM alerts "
                            + "ORDER BY patient_id ASC";
                    try (PreparedStatement pstmt = conn.prepareStatement(sql);
                         ResultSet rs = pstmt.executeQuery()) {
                        while (rs.next()) {
                            String pid = rs.getString("patient_id");
                            if (pid != null && !pid.trim().isEmpty()) {
                                out.println("PATIENT_ROW;" + pid.trim());
                            }
                        }
                    }
                    out.println("END_PATIENTS");

                } else if (message.startsWith("GET_JOURNALS;")) {
                    String[] parts = message.split(";", 2);
                    if (parts.length >= 2 && !parts[1].trim().isEmpty()) {
                        String patientId = parts[1].trim();
                        String sql = "SELECT entry_date, aura, sleep_hours, stress_level, notes "
                                + "FROM journals WHERE patient_id = ? ORDER BY id DESC";
                        try (PreparedStatement pstmt = conn.prepareStatement(sql)) {
                            pstmt.setString(1, patientId);
                            try (ResultSet rs = pstmt.executeQuery()) {
                                while (rs.next()) {
                                    String rawNotes = rs.getString("notes");
                                    String safeNotes = (rawNotes == null)
                                            ? ""
                                            : rawNotes.replace(";", ",").replaceAll("[\\r\\n]+", " ");
                                    out.println("JOURNAL_ROW;" + rs.getString("entry_date") + ";"
                                            + rs.getInt("aura") + ";" + rs.getDouble("sleep_hours") + ";"
                                            + rs.getInt("stress_level") + ";" + safeNotes);
                                }
                            }
                        }
                        out.println("END_JOURNALS");
                    } else {
                        out.println("ERR_MALFORMED_GET_JOURNALS");
                    }

                } else if (message.startsWith("GET_SESSIONS;")) {
                    String[] parts = message.split(";", 2);
                    if (parts.length >= 2 && !parts[1].trim().isEmpty()) {
                        String patientId = parts[1].trim();
                        try (PreparedStatement pstmt = conn.prepareStatement(
                                "SELECT session_id, start_time, end_time FROM sessions WHERE patient_id = ? ORDER BY rowid DESC")) {
                            pstmt.setString(1, patientId);
                            try (ResultSet rs = pstmt.executeQuery()) {
                                while (rs.next()) {
                                    String endTime = rs.getString("end_time");
                                    out.println("SESSION_ROW;"
                                            + rs.getString("session_id") + ";"
                                            + rs.getString("start_time") + ";"
                                            + (endTime != null && !endTime.isEmpty() ? endTime : "In Progress"));
                                }
                            }
                        }
                        out.println("END_SESSIONS");
                    } else {
                        out.println("ERR_MALFORMED_GET_SESSIONS");
                    }

                } else if (message.startsWith("GET_SIGNALS;")) {
                    String[] parts = message.split(";", 2);
                    if (parts.length >= 2 && !parts[1].trim().isEmpty()) {
                        String sessionId = parts[1].trim();
                        try (PreparedStatement pstmt = conn.prepareStatement(
                                "SELECT elapsed_ms, acc_x, acc_y, acc_z, ecg_raw FROM biosignals WHERE session_id = ? ORDER BY id ASC")) {
                            pstmt.setString(1, sessionId);
                            try (ResultSet rs = pstmt.executeQuery()) {
                                while (rs.next()) {
                                    out.println("SIGNAL_ROW;"
                                            + rs.getLong("elapsed_ms") + ";"
                                            + rs.getInt("acc_x") + ";"
                                            + rs.getInt("acc_y") + ";"
                                            + rs.getInt("acc_z") + ";"
                                            + rs.getInt("ecg_raw"));
                                }
                            }
                        }
                        out.println("END_SIGNALS");
                    } else {
                        out.println("ERR_MALFORMED_GET_SIGNALS");
                    }

                } else if (message.startsWith("ADD_CLINICAL_NOTE;")) {
                    // Format: ADD_CLINICAL_NOTE;patientId;sessionId;noteTime;doctorComment
                    String[] parts = message.split(";", 5);
                    if (parts.length >= 5) {
                        String patientId = parts[1].trim();
                        String sessionId = parts[2].trim();
                        String noteTime = parts[3].trim();
                        String doctorComment = parts[4];

                        try (PreparedStatement pstmt = conn.prepareStatement(
                                "INSERT INTO clinical_notes (patient_id, session_id, note_time, doctor_comment) VALUES (?, ?, ?, ?)")) {
                            pstmt.setString(1, patientId);
                            pstmt.setString(2, sessionId);
                            pstmt.setString(3, noteTime);
                            pstmt.setString(4, doctorComment);
                            pstmt.executeUpdate();
                        }

                        log("[SERVER] Added clinical annotation for " + patientId + " / " + sessionId);
                        out.println("ACK_CLINICAL_NOTE");
                    } else {
                        out.println("ERR_INVALID_CLINICAL_NOTE");
                    }

                } else if (message.startsWith("GET_CLINICAL_NOTES;")) {
                    String[] parts = message.split(";", 2);
                    if (parts.length >= 2 && !parts[1].trim().isEmpty()) {
                        String sessionId = parts[1].trim();
                        try (PreparedStatement pstmt = conn.prepareStatement(
                                "SELECT note_time, doctor_comment FROM clinical_notes WHERE session_id = ? ORDER BY id ASC")) {
                            pstmt.setString(1, sessionId);
                            try (ResultSet rs = pstmt.executeQuery()) {
                                while (rs.next()) {
                                    String rawComment = rs.getString("doctor_comment");
                                    String safeComment = (rawComment == null)
                                            ? ""
                                            : rawComment.replace(";", ",").replaceAll("[\\r\\n]+", " ");
                                    out.println("NOTE_ROW;" + rs.getString("note_time") + ";" + safeComment);
                                }
                            }
                        }
                        out.println("END_CLINICAL_NOTES");
                    } else {
                        out.println("ERR_MALFORMED_GET_CLINICAL_NOTES");
                    }

                } else if (message.startsWith("LOGOUT;")) {
                    String[] parts = message.split(";", 2);
                    String patientId = (parts.length >= 2 && !parts[1].trim().isEmpty()) ? parts[1].trim() : "UNKNOWN";
                    log("[SERVER] Patient portal session closed for " + patientId);
                    out.println("ACK_LOGOUT");

                } else {
                    log("[SERVER] Unknown command received: " + message);
                    out.println("ERR_UNKNOWN_COMMAND");
                }

            } catch (SQLException e) {
                logError("[SERVER DB ERROR] " + e.getMessage());
                out.println("ERR_DATABASE;" + e.getMessage());
            } catch (Exception e) {
                logError("[SERVER PROTOCOL ERROR] " + e.getMessage());
                out.println("ERR_PROTOCOL;" + e.getMessage());
            }
        }
    }
}