package server;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.File;
import java.io.FileWriter;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.net.ServerSocket;
import java.net.Socket;

public class HospitalServer {

    private static final int PORT = 9000;
    private static final String RECORDS_DIRECTORY = "records";

    public static void main(String[] args) {
        System.out.println("[SERVER] Starting Multithreaded Hospital Server on port " + PORT + "...");

        // Ensure records directory exists
        File dir = new File(RECORDS_DIRECTORY);
        if (!dir.exists()) {
            dir.mkdirs();
        }

        // Initialize SQLite database tables on startup
        DatabaseManager.initializeDatabase();

        try (ServerSocket serverSocket = new ServerSocket(PORT)) {
            System.out.println("[SERVER] Waiting for incoming patient connections...");

            while (true) {
                Socket clientSocket = serverSocket.accept();
                System.out.println("[SERVER] New connection from: " + clientSocket.getRemoteSocketAddress());
                new Thread(new ClientHandler(clientSocket)).start();
            }

        } catch (Exception e) {
            System.err.println("[SERVER ERROR] " + e.getMessage());
        }
    }

    private static class ClientHandler implements Runnable {
        private final Socket clientSocket;

        public ClientHandler(Socket socket) {
            this.clientSocket = socket;
        }

        @Override
        public void run() {
            try (BufferedReader in = new BufferedReader(new InputStreamReader(clientSocket.getInputStream()));
                 PrintWriter out = new PrintWriter(clientSocket.getOutputStream(), true)) {

                String message;
                while ((message = in.readLine()) != null) {
                    System.out.println("[SERVER RECEIVED] " + message);

                    String[] tokens = message.split(";");
                    String messageType = tokens[0].toUpperCase();

                    // Client disconnect command
                    if (messageType.equals("LOGOUT")) {
                        String patientId = tokens.length >= 2 ? tokens[1] : "UNKNOWN";
                        System.out.println("[SERVER] Patient " + patientId + " disconnected. Server remains active.");
                        out.println("ACK: Disconnected.");
                        break;
                    }

                    if (tokens.length >= 2) {
                        String patientId = tokens[1];

                        switch (messageType) {
                            case "SYMPTOMS":
                                handleSymptoms(patientId, tokens);
                                out.println("ACK: Symptoms saved for " + patientId);
                                break;

                            case "START_SESSION":
                                handleStartSession(patientId, tokens);
                                out.println("ACK: Session started on server");
                                break;

                            case "DATA":
                                handleDataSample(patientId, tokens);
                                out.println("ACK: Sample stored");
                                break;

                            case "END_SESSION":
                                handleEndSession(patientId, tokens);
                                out.println("ACK: Session ended on server");
                                break;

                            default:
                                out.println("ACK: Unknown command received");
                                break;
                        }
                    } else {
                        out.println("ERROR: Invalid message format");
                    }
                }

            } catch (Exception e) {
                System.err.println("[HANDLER ERROR] " + e.getMessage());
            } finally {
                try {
                    clientSocket.close();
                    System.out.println("[SERVER] Closed patient connection: " + clientSocket.getRemoteSocketAddress());
                } catch (Exception ignored) {}
            }
        }
    }

    private static synchronized void handleSymptoms(String patientId, String[] tokens) {
        String date = tokens[2];
        boolean aura = Boolean.parseBoolean(tokens[3]);
        double sleep = Double.parseDouble(tokens[4]);
        int stress = Integer.parseInt(tokens[5]);
        String notes = tokens[6];

        // 1. Save to SQLite database
        DatabaseManager.insertJournal(patientId, date, aura, sleep, stress, notes);

        // 2. Save to text file
        StringBuilder sb = new StringBuilder();
        sb.append("\n--------------------------------------------------\n");
        sb.append("[PATIENT SYMPTOMS - ").append(date).append("]\n");
        sb.append("Aura: ").append(aura)
                .append(" | Sleep: ").append(sleep).append(" h")
                .append(" | Stress: ").append(stress).append("/5")
                .append(" | Notes: ").append(notes).append("\n");
        sb.append("--------------------------------------------------\n");

        writeToFile(patientId, sb.toString());
    }

    private static synchronized void handleStartSession(String patientId, String[] tokens) {
        String sessionId = tokens[2];
        String startTime = tokens[3];

        // 1. Save to SQLite database
        DatabaseManager.startSession(sessionId, patientId, startTime);

        // 2. Save to text file
        StringBuilder sb = new StringBuilder();
        sb.append("\n==================================================\n");
        sb.append("[SESSION START: ").append(sessionId).append("]\n");
        sb.append("Start Time: ").append(startTime).append("\n");
        sb.append("Sampling Rate: 100 Hz\n");
        sb.append("Signals: Triaxial ACC (X, Y, Z raw 10-bit), ECG (raw 10-bit)\n");
        sb.append("--------------------------------------------------\n");
        sb.append("Elapsed_ms; Seq; ACC_X; ACC_Y; ACC_Z; ECG\n");

        writeToFile(patientId, sb.toString());
    }

    private static synchronized void handleDataSample(String patientId, String[] tokens) {
        // Expected format: DATA;PATIENT_ID;SESSION_ID;ELAPSED_MS;SEQ;ACC_X;ACC_Y;ACC_Z;ECG_RAW
        if (tokens.length < 9) {
            return;
        }

        String sessionId = tokens[2];
        int elapsedMs = Integer.parseInt(tokens[3]);
        int seq = Integer.parseInt(tokens[4]);
        int accX = Integer.parseInt(tokens[5]);
        int accY = Integer.parseInt(tokens[6]);
        int accZ = Integer.parseInt(tokens[7]);
        int ecg = Integer.parseInt(tokens[8]);

        // 1. Save to SQLite database (Triaxial ACC + ECG)
        DatabaseManager.insertBiosignal(sessionId, elapsedMs, seq, accX, accY, accZ, ecg);

        // 2. Save to text file
        String sampleRow = String.format("%d; %d; %d; %d; %d; %d\n", elapsedMs, seq, accX, accY, accZ, ecg);
        writeToFile(patientId, sampleRow);
    }

    private static synchronized void handleEndSession(String patientId, String[] tokens) {
        String sessionId = tokens[2];
        String endTime = tokens[3];

        // 1. Update session end time in SQLite database
        DatabaseManager.endSession(sessionId, endTime);

        // 2. Save to text file
        StringBuilder sb = new StringBuilder();
        sb.append("--------------------------------------------------\n");
        sb.append("[SESSION END: ").append(sessionId).append("]\n");
        sb.append("End Time: ").append(endTime).append("\n");
        sb.append("==================================================\n");

        writeToFile(patientId, sb.toString());
    }

    private static synchronized void writeToFile(String patientId, String content) {
        File file = new File(RECORDS_DIRECTORY, "patient_" + patientId + "_records.txt");
        try (FileWriter fw = new FileWriter(file, true);
             BufferedWriter bw = new BufferedWriter(fw)) {

            bw.write(content);

        } catch (Exception e) {
            System.err.println("[SERVER FILE ERROR] Could not write file: " + e.getMessage());
        }
    }
}