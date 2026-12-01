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
import java.util.Scanner;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;


/**
 * Multi-threaded TCP server for the NeuroMonitor epilepsy telemedicine platform.
 * <p>
 * Listens for incoming patient and doctor portal connections, persists biosignal
 * telemetry, symptom journals, emergency alerts, and clinical annotations into SQLite,
 * and provides a password-protected administrator console for controlled shutdown.
 */
public class HospitalServer {

    private static final int PORT = ConfigLoader.getServerPort();
    private static final AtomicInteger activeClients = new AtomicInteger(0);
    private static final List<Socket> activeSockets = new CopyOnWriteArrayList<>();
    private static final ExecutorService clientPool = Executors.newCachedThreadPool();
    private static final Object ALERT_LOCK = new Object();
    private static volatile boolean running = true;
    private static ServerSocket serverSocket;


    /**
     * Entry point for the hospital telemedicine server.
     * <p>
     * Initializes the SQLite database, launches the interactive administrator console
     * on a daemon thread, binds the TCP {@link ServerSocket} on the configured port,
     * and dispatches each accepted client connection to {@link ClientHandler}.
     *
     * @param args command-line arguments (not used)
     */
    public static void main(String[] args) {
        System.out.println("====================================================");
        System.out.println("   NEUROMONITOR - HOSPITAL TELEMEDICINE SERVER");
        System.out.println("====================================================");

        DatabaseManager.initializeDatabase();

        // Start interactive administrator console thread (Requirement R8)
        Thread adminThread = new Thread(HospitalServer::runAdminConsole, "AdminConsoleThread");
        adminThread.setDaemon(true);
        adminThread.start();

        try {
            serverSocket = new ServerSocket();
            serverSocket.setReuseAddress(true);
            serverSocket.bind(new InetSocketAddress(PORT));

            System.out.println("[HOSPITAL SERVER] Listening for TCP connections on port " + PORT + "...");
            System.out.println("[ADMIN CONSOLE] Type 'status' to check active clients or 'shutdown' for controlled termination.");

            while (running) {
                try {
                    Socket clientSocket = serverSocket.accept();
                    activeClients.incrementAndGet();
                    activeSockets.add(clientSocket);
                    clientPool.submit(new ClientHandler(clientSocket));
                } catch (SocketException se) {
                    if (!running) {
                        System.out.println("[HOSPITAL SERVER] Server socket closed cleanly.");
                    } else {
                        throw se;
                    }
                }
            }
        } catch (Exception e) {
            if (running) {
                System.err.println("[HOSPITAL SERVER ERROR] " + e.getMessage());
                e.printStackTrace();
            }
        } finally {
            shutdownActiveClients();
        }
        System.out.println("[HOSPITAL SERVER] Server terminated safely.");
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

    // --- ADMINISTRATOR CONSOLE & PASSWORD-PROTECTED SHUTDOWN (REQUIREMENT R8) ---

    /**
     * Runs the interactive server administrator console on standard input.
     * <p>
     * Supports the {@code status} command to inspect active client connections and
     * the {@code shutdown} command, which verifies the SHA-256 administrator password
     * (up to 3 attempts) and prompts for confirmation if clients are connected.
     */
    private static void runAdminConsole() {
        Scanner scanner = new Scanner(System.in);
        String expectedHash = ConfigLoader.getAdminPasswordHash();

        while (running) {
            if (!scanner.hasNextLine()) {
                break;
            }
            String cmd = scanner.nextLine().trim();

            if ("status".equalsIgnoreCase(cmd)) {
                System.out.println("[ADMIN STATUS] Server running on port " + PORT
                        + " | Active client connections: " + activeClients.get());

            } else if ("shutdown".equalsIgnoreCase(cmd)) {
                if (expectedHash.isEmpty()) {
                    System.err.println("[ADMIN SECURITY] No administrator password hash configured in config.properties. Shutdown aborted.");
                    continue;
                }

                System.out.println("[ADMIN SHUTDOWN] Controlled shutdown initiated.");
                boolean authenticated = false;

                for (int attempt = 1; attempt <= 3; attempt++) {
                    System.out.print("Enter administrator password (attempt " + attempt + "/3): ");
                    if (!scanner.hasNextLine()) {
                        return;
                    }
                    String passwordInput = scanner.nextLine().trim();
                    String inputHash = ConfigLoader.sha256(passwordInput);

                    if (expectedHash.equalsIgnoreCase(inputHash)) {
                        authenticated = true;
                        break;
                    } else {
                        System.out.println("[ADMIN SECURITY] Incorrect password.");
                    }
                }

                if (!authenticated) {
                    System.out.println("[ADMIN SECURITY] Maximum attempts (3) exceeded. Shutdown aborted.");
                    continue;
                }

                int connected = activeClients.get();
                System.out.println("[ADMIN SHUTDOWN] Authentication successful. Active client connections: " + connected);

                if (connected > 0) {
                    System.out.print("Warning: " + connected + " client(s) currently connected. Confirm shutdown? (yes/no): ");
                    if (!scanner.hasNextLine()) {
                        continue;
                    }
                    String confirm = scanner.nextLine().trim();
                    if (!"yes".equalsIgnoreCase(confirm) && !"y".equalsIgnoreCase(confirm)) {
                        System.out.println("[ADMIN SHUTDOWN] Shutdown cancelled by administrator.");
                        continue;
                    }
                }

                System.out.println("[SERVER] Initiating controlled server shutdown...");
                running = false;
                try {
                    if (serverSocket != null && !serverSocket.isClosed()) {
                        serverSocket.close();
                    }
                } catch (Exception e) {
                    System.err.println("[ADMIN SHUTDOWN ERROR] " + e.getMessage());
                }
                break;

            } else if (!cmd.isEmpty()) {
                System.out.println("[ADMIN CONSOLE] Unknown command. Use 'status' or 'shutdown'.");
            }
        }
    }

    // --- MULTI-THREADED CLIENT PROTOCOL HANDLER ---
    /**
     * Worker task that handles the lifetime of a single TCP client connection,
     * reading semicolon-delimited protocol commands and executing them against SQLite.
     */
    private static class ClientHandler implements Runnable {
        private final Socket socket;
        /**
         * Creates a new handler bound to the given client socket.
         *
         * @param socket accepted client TCP socket
         */
        public ClientHandler(Socket socket) {
            this.socket = socket;
        }
        /**
         * Opens UTF-8 streams and a dedicated database connection for the client,
         * processes incoming commands until disconnection or server shutdown, and
         * releases all resources upon exit.
         */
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
                    System.err.println("[CLIENT HANDLER] Client disconnected: " + e.getMessage());
                }
            } finally {
                activeSockets.remove(socket);
                activeClients.decrementAndGet();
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

                        System.out.println("[SERVER] Saved daily symptom journal " + journalCode + " for " + patientId);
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

                        System.out.println("[SERVER] Started telemetry session " + sessionId + " for " + patientId);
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

                        System.out.println("[SERVER] Ended telemetry session " + sessionId);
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

                        System.err.printf("[EMERGENCY ALERT] Automatic seizure dispatch triggered for %s (Session: %s, HR: %.1f BPM)%n",
                                patientId, sessionId, bpm);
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

                        System.out.println("[SERVER] Added clinical annotation for " + patientId + " / " + sessionId);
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
                    System.out.println("[SERVER] Patient portal session closed for " + patientId);
                    out.println("ACK_LOGOUT");

                } else {
                    System.out.println("[SERVER] Unknown command received: " + message);
                    out.println("ERR_UNKNOWN_COMMAND");
                }

            } catch (SQLException e) {
                System.err.println("[SERVER DB ERROR] " + e.getMessage());
                out.println("ERR_DATABASE;" + e.getMessage());
            } catch (Exception e) {
                System.err.println("[SERVER PROTOCOL ERROR] " + e.getMessage());
                out.println("ERR_PROTOCOL;" + e.getMessage());
            }
        }
    }
}