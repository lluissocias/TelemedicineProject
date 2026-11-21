package server;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketException;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.Scanner;
import java.util.concurrent.atomic.AtomicInteger;

public class HospitalServer {

    private static final int PORT = ConfigLoader.getServerPort();
    private static final AtomicInteger activeClients = new AtomicInteger(0);
    private static volatile boolean running = true;
    private static ServerSocket serverSocket;

    public static void main(String[] args) {
        DatabaseManager.initializeDatabase();
        System.out.println("[HOSPITAL SERVER] Starting NeuroMonitor Server on port " + PORT + "...");

        // Start Administrator Console Thread (Requirement R8)
        Thread adminConsoleThread = new Thread(HospitalServer::runAdminConsole, "AdminConsoleThread");
        adminConsoleThread.setDaemon(true);
        adminConsoleThread.start();

        try {
            serverSocket = new ServerSocket(PORT);
            System.out.println("[HOSPITAL SERVER] Listening for incoming client connections...");
            System.out.println("[ADMIN CONSOLE] Type 'status' to check active clients or 'shutdown' for controlled termination.");

            while (running) {
                try {
                    Socket clientSocket = serverSocket.accept();
                    activeClients.incrementAndGet();
                    new Thread(new ClientHandler(clientSocket)).start();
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
        }
        System.out.println("[HOSPITAL SERVER] Server terminated safely.");
        System.exit(0);
    }

    /**
     * Interactive Administrator Console supporting status inspection and
     * password-protected controlled shutdown (Requirement R8).
     */
    private static void runAdminConsole() {
        Scanner scanner = new Scanner(System.in);
        while (running) {
            if (!scanner.hasNextLine()) {
                break;
            }
            String command = scanner.nextLine().trim().toLowerCase();

            if ("status".equals(command)) {
                System.out.println("[ADMIN STATUS] Server running on port " + PORT
                        + " | Active client connections: " + activeClients.get());

            } else if ("shutdown".equals(command)) {
                String expectedHash = ConfigLoader.getAdminPasswordHash().trim();
                if (expectedHash.isEmpty()) {
                    System.out.println("[ADMIN AUTH ERROR] 'admin.password.hash' is empty in config.properties.");
                    continue;
                }

                boolean authenticated = false;
                int attempt = 1;
                while (attempt <= 3) {
                    System.out.println("[ADMIN AUTH] Enter administrator password (attempt " + attempt + "/3):");
                    if (!scanner.hasNextLine()) {
                        return;
                    }
                    String enteredPassword = scanner.nextLine().trim();
                    if (enteredPassword.isEmpty()) {
                        continue;
                    }
                    String enteredHash = ConfigLoader.sha256(enteredPassword);

                    if (expectedHash.equalsIgnoreCase(enteredHash)) {
                        authenticated = true;
                        break;
                    } else {
                        System.out.println("[ADMIN AUTH] Invalid password.");
                        attempt++;
                    }
                }

                if (!authenticated) {
                    System.out.println("[ADMIN AUTH] Maximum attempts reached. Shutdown aborted (type 'shutdown' to retry).");
                    continue;
                }

                int currentClients = activeClients.get();
                System.out.println("[ADMIN SHUTDOWN] Authentication successful.");
                System.out.println("[ADMIN SHUTDOWN] Currently connected clients: " + currentClients);

                if (currentClients > 0) {
                    System.out.println("[ADMIN SHUTDOWN] Active connections remain. Proceed with shutdown? (yes/no):");
                    if (!scanner.hasNextLine()) {
                        break;
                    }
                    String confirm = scanner.nextLine().trim().toLowerCase();
                    if (!"yes".equals(confirm) && !"y".equals(confirm)) {
                        System.out.println("[ADMIN SHUTDOWN] Shutdown cancelled by administrator.");
                        continue;
                    }
                }

                System.out.println("[ADMIN SHUTDOWN] Initiating controlled server shutdown...");
                running = false;
                try {
                    if (serverSocket != null && !serverSocket.isClosed()) {
                        serverSocket.close();
                    }
                } catch (Exception e) {
                    System.out.println("[ADMIN SHUTDOWN ERROR] " + e.getMessage());
                }
                break;

            } else if (!command.isEmpty()) {
                System.out.println("[ADMIN CONSOLE] Unknown command. Available commands: 'status', 'shutdown'.");
            }
        }
    }

    private static class ClientHandler implements Runnable {
        private final Socket socket;

        public ClientHandler(Socket socket) {
            this.socket = socket;
        }

        @Override
        public void run() {
            try (BufferedReader in = new BufferedReader(new InputStreamReader(socket.getInputStream()));
                 PrintWriter out = new PrintWriter(socket.getOutputStream(), true)) {

                String message;
                while ((message = in.readLine()) != null) {
                    handleProtocolMessage(message, out);
                }
            } catch (Exception e) {
                if (running) {
                    System.err.println("[CLIENT HANDLER] Client disconnected: " + e.getMessage());
                }
            } finally {
                activeClients.decrementAndGet();
                try {
                    socket.close();
                } catch (Exception ignored) {}
            }
        }

        private void handleProtocolMessage(String message, PrintWriter out) {
            try {
                if (message.startsWith("SYMPTOMS;")) {
                    String[] parts = message.split(";", 7);
                    if (parts.length >= 7) {
                        String patientId = parts[1];
                        String entryDate = parts[2];
                        int aura = Boolean.parseBoolean(parts[3]) ? 1 : 0;
                        double sleepHours = Double.parseDouble(parts[4].replace(",", "."));
                        int stressLevel = Integer.parseInt(parts[5]);
                        String notes = parts[6];

                        String sql = "INSERT INTO journals (patient_id, entry_date, aura, sleep_hours, stress_level, notes) "
                                + "VALUES (?, ?, ?, ?, ?, ?)";
                        try (Connection conn = DatabaseManager.connect();
                             PreparedStatement pstmt = conn.prepareStatement(sql)) {
                            pstmt.setString(1, patientId);
                            pstmt.setString(2, entryDate);
                            pstmt.setInt(3, aura);
                            pstmt.setDouble(4, sleepHours);
                            pstmt.setInt(5, stressLevel);
                            pstmt.setString(6, notes);
                            pstmt.executeUpdate();
                        }
                        System.out.println("[SERVER] Saved daily symptom journal for " + patientId);
                        out.println("ACK_SYMPTOMS");
                    } else {
                        out.println("ERR_MALFORMED_SYMPTOMS");
                    }

                } else if (message.startsWith("START_SESSION;")) {
                    String[] parts = message.split(";");
                    if (parts.length >= 4) {
                        String patientId = parts[1];
                        String sessionId = parts[2];
                        String startTime = parts[3];

                        String sql = "INSERT INTO sessions (session_id, patient_id, start_time) VALUES (?, ?, ?)";
                        try (Connection conn = DatabaseManager.connect();
                             PreparedStatement pstmt = conn.prepareStatement(sql)) {
                            pstmt.setString(1, sessionId);
                            pstmt.setString(2, patientId);
                            pstmt.setString(3, startTime);
                            pstmt.executeUpdate();
                        }
                        System.out.println("[SERVER] Started telemetry session " + sessionId + " for " + patientId);
                        out.println("ACK_START_SESSION");
                    } else {
                        out.println("ERR_MALFORMED_START_SESSION");
                    }

                } else if (message.startsWith("DATA;")) {
                    String[] parts = message.split(";");
                    if (parts.length >= 9) {
                        String sessionId = parts[2];
                        long elapsedMs = Long.parseLong(parts[3]);
                        int seq = Integer.parseInt(parts[4]);
                        int accX = Integer.parseInt(parts[5]);
                        int accY = Integer.parseInt(parts[6]);
                        int accZ = Integer.parseInt(parts[7]);
                        int ecgRaw = Integer.parseInt(parts[8]);

                        String sql = "INSERT INTO biosignals (session_id, elapsed_ms, seq, acc_x, acc_y, acc_z, ecg_raw) "
                                + "VALUES (?, ?, ?, ?, ?, ?, ?)";
                        try (Connection conn = DatabaseManager.connect();
                             PreparedStatement pstmt = conn.prepareStatement(sql)) {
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
                        out.println("ERR_MALFORMED_DATA");
                    }

                } else if (message.startsWith("END_SESSION;")) {
                    String[] parts = message.split(";");
                    if (parts.length >= 4) {
                        String sessionId = parts[2];
                        String endTime = parts[3];

                        String sql = "UPDATE sessions SET end_time = ? WHERE session_id = ?";
                        try (Connection conn = DatabaseManager.connect();
                             PreparedStatement pstmt = conn.prepareStatement(sql)) {
                            pstmt.setString(1, endTime);
                            pstmt.setString(2, sessionId);
                            pstmt.executeUpdate();
                        }
                        System.out.println("[SERVER] Ended telemetry session " + sessionId);
                        out.println("ACK_END_SESSION");
                    } else {
                        out.println("ERR_MALFORMED_END_SESSION");
                    }

                } else if (message.startsWith("EMERGENCY;")) {
                    String[] parts = message.split(";");
                    if (parts.length >= 6) {
                        String patientId = parts[1];
                        String sessionId = parts[2];
                        String alertTime = parts[3];
                        double bpm = Double.parseDouble(parts[4].replace(",", "."));
                        double stdDevSvm = Double.parseDouble(parts[5].replace(",", "."));

                        String sql = "INSERT INTO alerts (patient_id, session_id, alert_time, bpm, std_dev_svm, acknowledged) "
                                + "VALUES (?, ?, ?, ?, ?, 0)";
                        try (Connection conn = DatabaseManager.connect();
                             PreparedStatement pstmt = conn.prepareStatement(sql)) {
                            pstmt.setString(1, patientId);
                            pstmt.setString(2, sessionId);
                            pstmt.setString(3, alertTime);
                            pstmt.setDouble(4, bpm);
                            pstmt.setDouble(5, stdDevSvm);
                            pstmt.executeUpdate();
                        }
                        System.err.println("[EMERGENCY ALERT] Automatic seizure dispatch triggered for "
                                + patientId + " (Session: " + sessionId + ", HR: " + bpm + " BPM)");
                        out.println("ACK_EMERGENCY");
                    } else {
                        out.println("ERR_MALFORMED_EMERGENCY");
                    }

                } else if (message.startsWith("GET_JOURNALS;")) {
                    String[] parts = message.split(";");
                    if (parts.length >= 2) {
                        String patientId = parts[1];
                        String sql = "SELECT entry_date, aura, sleep_hours, stress_level, notes "
                                + "FROM journals WHERE patient_id = ? ORDER BY id DESC";
                        try (Connection conn = DatabaseManager.connect();
                             PreparedStatement pstmt = conn.prepareStatement(sql)) {
                            pstmt.setString(1, patientId);
                            try (ResultSet rs = pstmt.executeQuery()) {
                                while (rs.next()) {
                                    String safeNotes = rs.getString("notes").replace(";", ",");
                                    out.println("JOURNAL_ROW;" + rs.getString("entry_date") + ";"
                                            + rs.getInt("aura") + ";" + rs.getDouble("sleep_hours") + ";"
                                            + rs.getInt("stress_level") + ";" + safeNotes);
                                }
                            }
                        }
                        out.println("END_JOURNALS");
                    }

                } else if (message.startsWith("GET_SESSIONS;")) {
                    String[] parts = message.split(";");
                    if (parts.length >= 2) {
                        String patientId = parts[1];
                        String sql = "SELECT session_id, start_time, end_time "
                                + "FROM sessions WHERE patient_id = ? ORDER BY start_time DESC";
                        try (Connection conn = DatabaseManager.connect();
                             PreparedStatement pstmt = conn.prepareStatement(sql)) {
                            pstmt.setString(1, patientId);
                            try (ResultSet rs = pstmt.executeQuery()) {
                                while (rs.next()) {
                                    String end = rs.getString("end_time");
                                    if (end == null || end.isEmpty()) {
                                        end = "In Progress / Interrupted";
                                    }
                                    out.println("SESSION_ROW;" + rs.getString("session_id") + ";"
                                            + rs.getString("start_time") + ";" + end);
                                }
                            }
                        }
                        out.println("END_SESSIONS");
                    }

                } else if (message.startsWith("GET_SIGNALS;")) {
                    String[] parts = message.split(";");
                    if (parts.length >= 2) {
                        String sessionId = parts[1];
                        String sql = "SELECT elapsed_ms, acc_x, acc_y, acc_z, ecg_raw "
                                + "FROM biosignals WHERE session_id = ? ORDER BY id ASC";
                        try (Connection conn = DatabaseManager.connect();
                             PreparedStatement pstmt = conn.prepareStatement(sql)) {
                            pstmt.setString(1, sessionId);
                            try (ResultSet rs = pstmt.executeQuery()) {
                                while (rs.next()) {
                                    out.println("SIGNAL_ROW;" + rs.getLong("elapsed_ms") + ";"
                                            + rs.getInt("acc_x") + ";" + rs.getInt("acc_y") + ";"
                                            + rs.getInt("acc_z") + ";" + rs.getInt("ecg_raw"));
                                }
                            }
                        }
                        out.println("END_SIGNALS");
                    }

                } else if (message.startsWith("POLL_ALERT")) {
                    String selectSql = "SELECT id, patient_id, session_id, alert_time, bpm, std_dev_svm "
                            + "FROM alerts WHERE acknowledged = 0 ORDER BY id ASC LIMIT 1";
                    try (Connection conn = DatabaseManager.connect();
                         PreparedStatement pstmt = conn.prepareStatement(selectSql);
                         ResultSet rs = pstmt.executeQuery()) {
                        if (rs.next()) {
                            int alertId = rs.getInt("id");
                            String alertLine = "ALERT_FOUND;" + rs.getString("patient_id") + ";"
                                    + rs.getString("session_id") + ";" + rs.getString("alert_time") + ";"
                                    + rs.getDouble("bpm") + ";" + rs.getDouble("std_dev_svm");
                            try (PreparedStatement upd = conn.prepareStatement(
                                    "UPDATE alerts SET acknowledged = 1 WHERE id = ?")) {
                                upd.setInt(1, alertId);
                                upd.executeUpdate();
                            }
                            out.println(alertLine);
                        } else {
                            out.println("NO_ALERT");
                        }
                    }

                } else if (message.startsWith("ADD_CLINICAL_NOTE;")) {
                    String[] parts = message.split(";", 5);
                    if (parts.length >= 5) {
                        String sql = "INSERT INTO clinical_notes (patient_id, session_id, note_time, doctor_comment) "
                                + "VALUES (?, ?, ?, ?)";
                        try (Connection conn = DatabaseManager.connect();
                             PreparedStatement pstmt = conn.prepareStatement(sql)) {
                            pstmt.setString(1, parts[1]);
                            pstmt.setString(2, parts[2]);
                            pstmt.setString(3, parts[3]);
                            pstmt.setString(4, parts[4]);
                            pstmt.executeUpdate();
                        }
                        System.out.println("[SERVER] Added clinical annotation for " + parts[1] + " / " + parts[2]);
                        out.println("ACK_CLINICAL_NOTE");
                    } else {
                        out.println("ERR_MALFORMED_CLINICAL_NOTE");
                    }

                } else if (message.startsWith("GET_CLINICAL_NOTES;")) {
                    String[] parts = message.split(";");
                    if (parts.length >= 2) {
                        String sql = "SELECT note_time, doctor_comment FROM clinical_notes "
                                + "WHERE session_id = ? ORDER BY id ASC";
                        try (Connection conn = DatabaseManager.connect();
                             PreparedStatement pstmt = conn.prepareStatement(sql)) {
                            pstmt.setString(1, parts[1]);
                            try (ResultSet rs = pstmt.executeQuery()) {
                                while (rs.next()) {
                                    out.println("NOTE_ROW;" + rs.getString("note_time") + ";"
                                            + rs.getString("doctor_comment").replace(";", ","));
                                }
                            }
                        }
                        out.println("END_CLINICAL_NOTES");
                    }

                } else if (message.startsWith("LOGOUT;")) {
                    String[] parts = message.split(";");
                    String patientId = (parts.length >= 2) ? parts[1] : "UNKNOWN";
                    System.out.println("[SERVER] Patient client logged out: " + patientId);
                    out.println("ACK_LOGOUT");

                } else {
                    System.out.println("[SERVER] Unknown command received: " + message);
                    out.println("ERR_UNKNOWN_COMMAND");
                }
            } catch (Exception e) {
                System.err.println("[SERVER PROTOCOL ERROR] Failed to process message '" + message + "': " + e.getMessage());
                out.println("ERR_SERVER_EXCEPTION");
            }
        }
    }
}