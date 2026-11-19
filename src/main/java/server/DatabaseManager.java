package server;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Statement;

public class DatabaseManager {

    private static final String DB_URL = "jdbc:sqlite:hospital.db";

    public static Connection connect() throws SQLException {
        return DriverManager.getConnection(DB_URL);
    }

    public static void initializeDatabase() {
        String createJournalsTable = "CREATE TABLE IF NOT EXISTS journals ("
                + "id INTEGER PRIMARY KEY AUTOINCREMENT, "
                + "patient_id TEXT NOT NULL, "
                + "entry_date TEXT NOT NULL, "
                + "aura INTEGER NOT NULL, "
                + "sleep_hours REAL NOT NULL, "
                + "stress_level INTEGER NOT NULL, "
                + "notes TEXT"
                + ");";

        String createSessionsTable = "CREATE TABLE IF NOT EXISTS sessions ("
                + "session_id TEXT PRIMARY KEY, "
                + "patient_id TEXT NOT NULL, "
                + "start_time TEXT NOT NULL, "
                + "end_time TEXT"
                + ");";

        String createBiosignalsTable = "CREATE TABLE IF NOT EXISTS biosignals ("
                + "id INTEGER PRIMARY KEY AUTOINCREMENT, "
                + "session_id TEXT NOT NULL, "
                + "elapsed_ms INTEGER NOT NULL, "
                + "seq INTEGER NOT NULL, "
                + "acc_x INTEGER NOT NULL, "
                + "acc_y INTEGER NOT NULL, "
                + "acc_z INTEGER NOT NULL, "
                + "ecg_raw INTEGER NOT NULL, "
                + "FOREIGN KEY(session_id) REFERENCES sessions(session_id)"
                + ");";

        try (Connection conn = connect();
             Statement stmt = conn.createStatement()) {

            stmt.execute(createJournalsTable);
            stmt.execute(createSessionsTable);
            stmt.execute(createBiosignalsTable);
            System.out.println("[DATABASE] SQLite database tables ready (Triaxial ACC + ECG).");

        } catch (SQLException e) {
            System.err.println("[DATABASE ERROR] Failed to initialize database: " + e.getMessage());
        }
    }

    public static void insertJournal(String patientId, String date, boolean aura, double sleepHours, int stressLevel, String notes) {
        String sql = "INSERT INTO journals(patient_id, entry_date, aura, sleep_hours, stress_level, notes) VALUES(?, ?, ?, ?, ?, ?)";
        try (Connection conn = connect();
             PreparedStatement pstmt = conn.prepareStatement(sql)) {

            pstmt.setString(1, patientId);
            pstmt.setString(2, date);
            pstmt.setInt(3, aura ? 1 : 0);
            pstmt.setDouble(4, sleepHours);
            pstmt.setInt(5, stressLevel);
            pstmt.setString(6, notes);
            pstmt.executeUpdate();

        } catch (SQLException e) {
            System.err.println("[DATABASE ERROR] Insert journal failed: " + e.getMessage());
        }
    }

    public static void startSession(String sessionId, String patientId, String startTime) {
        String sql = "INSERT INTO sessions(session_id, patient_id, start_time) VALUES(?, ?, ?)";
        try (Connection conn = connect();
             PreparedStatement pstmt = conn.prepareStatement(sql)) {

            pstmt.setString(1, sessionId);
            pstmt.setString(2, patientId);
            pstmt.setString(3, startTime);
            pstmt.executeUpdate();

        } catch (SQLException e) {
            System.err.println("[DATABASE ERROR] Start session failed: " + e.getMessage());
        }
    }

    public static void endSession(String sessionId, String endTime) {
        String sql = "UPDATE sessions SET end_time = ? WHERE session_id = ?";
        try (Connection conn = connect();
             PreparedStatement pstmt = conn.prepareStatement(sql)) {

            pstmt.setString(1, endTime);
            pstmt.setString(2, sessionId);
            pstmt.executeUpdate();

        } catch (SQLException e) {
            System.err.println("[DATABASE ERROR] End session failed: " + e.getMessage());
        }
    }

    public static void insertBiosignal(String sessionId, int elapsedMs, int seq, int accX, int accY, int accZ, int ecgRaw) {
        String sql = "INSERT INTO biosignals(session_id, elapsed_ms, seq, acc_x, acc_y, acc_z, ecg_raw) VALUES(?, ?, ?, ?, ?, ?, ?)";
        try (Connection conn = connect();
             PreparedStatement pstmt = conn.prepareStatement(sql)) {

            pstmt.setString(1, sessionId);
            pstmt.setInt(2, elapsedMs);
            pstmt.setInt(3, seq);
            pstmt.setInt(4, accX);
            pstmt.setInt(5, accY);
            pstmt.setInt(6, accZ);
            pstmt.setInt(7, ecgRaw);
            pstmt.executeUpdate();

        } catch (SQLException e) {
            System.err.println("[DATABASE ERROR] Insert biosignal failed: " + e.getMessage());
        }
    }
}