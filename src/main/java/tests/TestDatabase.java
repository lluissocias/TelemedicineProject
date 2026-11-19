package tests;

import server.DatabaseManager;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.Statement;

public class TestDatabase {

    public static void main(String[] args) {
        System.out.println("--- CHECKING SQLITE DATABASE CONTENTS ---");

        try (Connection conn = DatabaseManager.connect();
             Statement stmt = conn.createStatement()) {

            // 1. Check journals table
            System.out.println("\n[TABLE: journals]");
            ResultSet rsJournals = stmt.executeQuery("SELECT * FROM journals");
            while (rsJournals.next()) {
                System.out.println("ID: " + rsJournals.getInt("id")
                        + " | Patient: " + rsJournals.getString("patient_id")
                        + " | Date: " + rsJournals.getString("entry_date")
                        + " | Aura: " + rsJournals.getInt("aura")
                        + " | Sleep: " + rsJournals.getDouble("sleep_hours")
                        + " | Stress: " + rsJournals.getInt("stress_level")
                        + " | Notes: " + rsJournals.getString("notes"));
            }

            // 2. Check sessions table
            System.out.println("\n[TABLE: sessions]");
            ResultSet rsSessions = stmt.executeQuery("SELECT * FROM sessions");
            while (rsSessions.next()) {
                System.out.println("Session ID: " + rsSessions.getString("session_id")
                        + " | Patient: " + rsSessions.getString("patient_id")
                        + " | Start: " + rsSessions.getString("start_time")
                        + " | End: " + rsSessions.getString("end_time"));
            }

            // 3. Check biosignals count
            System.out.println("\n[TABLE: biosignals summary]");
            ResultSet rsCount = stmt.executeQuery("SELECT COUNT(*) AS total_samples FROM biosignals");
            if (rsCount.next()) {
                System.out.println("Total biosignal samples saved: " + rsCount.getInt("total_samples"));
            }

        } catch (Exception e) {
            System.err.println("Error reading database: " + e.getMessage());
        }
    }
}