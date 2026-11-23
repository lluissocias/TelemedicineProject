package tests;

import server.DatabaseManager;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.Statement;

public class TestDatabase {

    public static void main(String[] args) {
        System.out.println("--- CHECKING SQLITE DATABASE CONTENTS ---");
        DatabaseManager.initializeDatabase();

        try (Connection conn = DatabaseManager.getConnection();
             Statement stmt = conn.createStatement()) {

            System.out.println("\n[TABLE: journals]");
            try (ResultSet rs = stmt.executeQuery("SELECT * FROM journals ORDER BY id ASC")) {
                while (rs.next()) {
                    String jCode = rs.getString("journal_code");
                    if (jCode == null || jCode.isEmpty()) {
                        jCode = "JRN_" + rs.getString("patient_id") + "_" + String.format("%03d", rs.getInt("id"));
                    }
                    System.out.println("Journal: " + jCode
                            + " | Patient: " + rs.getString("patient_id")
                            + " | Date: " + rs.getString("entry_date")
                            + " | Aura: " + rs.getInt("aura")
                            + " | Sleep: " + rs.getDouble("sleep_hours")
                            + " | Stress: " + rs.getInt("stress_level")
                            + " | Notes: " + rs.getString("notes"));
                }
            }

            System.out.println("\n[TABLE: sessions]");
            try (ResultSet rs = stmt.executeQuery("SELECT * FROM sessions ORDER BY rowid ASC")) {
                while (rs.next()) {
                    System.out.println("Session ID: " + rs.getString("session_id")
                            + " | Patient: " + rs.getString("patient_id")
                            + " | Start: " + rs.getString("start_time")
                            + " | End: " + rs.getString("end_time"));
                }
            }

            System.out.println("\n[TABLE: biosignals summary]");
            try (ResultSet rs = stmt.executeQuery("SELECT COUNT(*) AS total FROM biosignals")) {
                if (rs.next()) {
                    System.out.println("Total biosignal samples saved: " + rs.getInt("total"));
                }
            }

        } catch (Exception e) {
            System.err.println("[TEST DATABASE ERROR] " + e.getMessage());
            e.printStackTrace();
        }
    }
}