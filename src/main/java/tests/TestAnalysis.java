package tests;

import processing.SignalProcessor;
import server.DatabaseManager;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.List;

public class TestAnalysis {

    public static void main(String[] args) {
        System.out.println("[TEST] Loading biosignals from SQLite database for seizure analysis...");

        String query = "SELECT elapsed_ms, acc_x, acc_y, acc_z, ecg_raw FROM biosignals ORDER BY id ASC";
        List<SignalProcessor.ProcessedSample> samples = new ArrayList<>();

        try (Connection conn = DatabaseManager.connect();
             PreparedStatement pstmt = conn.prepareStatement(query);
             ResultSet rs = pstmt.executeQuery()) {

            while (rs.next()) {
                long elapsedMs = rs.getLong("elapsed_ms");
                int accXRaw = rs.getInt("acc_x");
                int accYRaw = rs.getInt("acc_y");
                int accZRaw = rs.getInt("acc_z");
                int ecgRaw = rs.getInt("ecg_raw");

                // Convert to physical units
                double ax = SignalProcessor.rawToAccG(accXRaw);
                double ay = SignalProcessor.rawToAccG(accYRaw);
                double az = SignalProcessor.rawToAccG(accZRaw);
                double svm = SignalProcessor.computeSvm(ax, ay, az);
                double ecgMv = SignalProcessor.rawToEcgMv(ecgRaw);

                samples.add(new SignalProcessor.ProcessedSample(elapsedMs, ax, ay, az, svm, ecgMv));
            }

            System.out.println("[TEST] Loaded " + samples.size() + " samples. Running detection engine...\n");

            // Execute seizure detection engine
            SignalProcessor.SeizureReport report = SignalProcessor.analyzeSession(samples);
            System.out.println(report);

        } catch (Exception e) {
            System.err.println("[TEST ERROR] " + e.getMessage());
        }
    }
}