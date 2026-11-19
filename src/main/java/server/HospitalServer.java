package server;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.net.ServerSocket;
import java.net.Socket;
import java.sql.Connection;
import java.sql.PreparedStatement;

public class HospitalServer {

    private static final int PORT = 9000;

    public static void main(String[] args) {
        DatabaseManager.initializeDatabase();
        System.out.println("[HOSPITAL SERVER] Starting NeuroMonitor Server on port " + PORT + "...");

        try (ServerSocket serverSocket = new ServerSocket(PORT)) {
            System.out.println("[HOSPITAL SERVER] Listening for incoming client connections...");

            while (true) {
                Socket clientSocket = serverSocket.accept();
                new Thread(new ClientHandler(clientSocket)).start();
            }
        } catch (Exception e) {
            System.err.println("[HOSPITAL SERVER ERROR] " + e.getMessage());
            e.printStackTrace();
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
                System.err.println("[CLIENT HANDLER] Connection closed: " + e.getMessage());
            } finally {
                try {
                    socket.close();
                } catch (Exception ignored) {}
            }
        }

        private void handleProtocolMessage(String message, PrintWriter out) {
            try {
                if (message.startsWith("SYMPTOMS;")) {
                    // Format: SYMPTOMS;patientId;entryDate;aura;sleepHours;stressLevel;notes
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
                    }

                } else if (message.startsWith("START_SESSION;")) {
                    // Format: START_SESSION;patientId;sessionId;startTime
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
                    }

                } else if (message.startsWith("DATA;")) {
                    // Format: DATA;patientId;sessionId;elapsedMs;seq;accX;accY;accZ;ecgRaw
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
                    }

                } else if (message.startsWith("END_SESSION;")) {
                    // Format: END_SESSION;patientId;sessionId;endTime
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
                    }

                } else if (message.startsWith("EMERGENCY;")) {
                    // Format: EMERGENCY;patientId;sessionId;timestamp;bpm;stdDevSvm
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