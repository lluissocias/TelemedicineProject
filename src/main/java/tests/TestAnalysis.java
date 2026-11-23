package tests;

import processing.SignalProcessor;
import server.ConfigLoader;
import server.DatabaseManager;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.List;

public class TestAnalysis {

    public static void main(String[] args) {
        System.out.println("[TEST] Loading recorded sessions from SQLite database (" + ConfigLoader.getDbPath() + ")...");
        DatabaseManager.initializeDatabase();

        String sessionsQuery = "SELECT session_id, patient_id, start_time, end_time FROM sessions ORDER BY rowid ASC";
        String signalsQuery = "SELECT elapsed_ms, acc_x, acc_y, acc_z, ecg_raw FROM biosignals WHERE session_id = ? ORDER BY id ASC";

        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement sessionStmt = conn.prepareStatement(sessionsQuery);
             ResultSet sessionRs = sessionStmt.executeQuery()) {

            int sessionCount = 0;

            while (sessionRs.next()) {
                sessionCount++;
                String sessionId = sessionRs.getString("session_id");
                String patientId = sessionRs.getString("patient_id");
                String startTime = sessionRs.getString("start_time");
                String endTime = sessionRs.getString("end_time");

                List<SignalProcessor.ProcessedSample> samples = new ArrayList<>();

                try (PreparedStatement sigStmt = conn.prepareStatement(signalsQuery)) {
                    sigStmt.setString(1, sessionId);
                    try (ResultSet sigRs = sigStmt.executeQuery()) {
                        while (sigRs.next()) {
                            long elapsedMs = sigRs.getLong("elapsed_ms");
                            int accX = sigRs.getInt("acc_x");
                            int accY = sigRs.getInt("acc_y");
                            int accZ = sigRs.getInt("acc_z");
                            int ecgRaw = sigRs.getInt("ecg_raw");

                            double ax = SignalProcessor.rawToAccG(accX);
                            double ay = SignalProcessor.rawToAccG(accY);
                            double az = SignalProcessor.rawToAccG(accZ);
                            double svm = SignalProcessor.computeSvm(ax, ay, az);
                            double ecgMv = SignalProcessor.rawToEcgMv(ecgRaw);

                            samples.add(new SignalProcessor.ProcessedSample(elapsedMs, ax, ay, az, svm, ecgMv));
                        }
                    }
                }

                System.out.println("\n==========================================");
                System.out.println("Patient: " + patientId + " | Session: " + sessionId);
                System.out.println("Period:  " + startTime + " -> " + (endTime != null ? endTime : "ACTIVE"));

                if (samples.isEmpty()) {
                    System.out.println("No biosignal samples recorded for this session.");
                } else {
                    SignalProcessor.SeizureReport report = SignalProcessor.analyzeSession(samples);
                    System.out.println(report);
                }
            }

            if (sessionCount == 0) {
                System.out.println("[TEST] No sessions found in database.");
            }

        } catch (Exception e) {
            System.err.println("[TEST ERROR] " + e.getMessage());
            e.printStackTrace();
        }
    }
}