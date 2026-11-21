package server;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;

public class DatabaseManager {

    private static final String DB_URL = "jdbc:sqlite:" + ConfigLoader.getDbPath();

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
                + "ecg_raw INTEGER NOT NULL"
                + ");";

        String createAlertsTable = "CREATE TABLE IF NOT EXISTS alerts ("
                + "id INTEGER PRIMARY KEY AUTOINCREMENT, "
                + "patient_id TEXT NOT NULL, "
                + "session_id TEXT NOT NULL, "
                + "alert_time TEXT NOT NULL, "
                + "bpm REAL NOT NULL, "
                + "std_dev_svm REAL NOT NULL, "
                + "acknowledged INTEGER DEFAULT 0"
                + ");";

        String createClinicalNotesTable = "CREATE TABLE IF NOT EXISTS clinical_notes ("
                + "id INTEGER PRIMARY KEY AUTOINCREMENT, "
                + "patient_id TEXT NOT NULL, "
                + "session_id TEXT NOT NULL, "
                + "note_time TEXT NOT NULL, "
                + "doctor_comment TEXT NOT NULL"
                + ");";

        try (Connection conn = connect();
             Statement stmt = conn.createStatement()) {
            stmt.execute(createJournalsTable);
            stmt.execute(createSessionsTable);
            stmt.execute(createBiosignalsTable);
            stmt.execute(createAlertsTable);
            stmt.execute(createClinicalNotesTable);
            System.out.println("[DB] Database initialized successfully (" + ConfigLoader.getDbPath() + ").");
        } catch (SQLException e) {
            System.err.println("[DB ERROR] Failed to initialize database: " + e.getMessage());
        }
    }
}