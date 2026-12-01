package server;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
/**
 * Manages SQLite database connections and schema initialization for the
 * hospital telemedicine server. Configures Write-Ahead Logging (WAL) and
 * busy timeouts to support concurrent multi-threaded access.
 */

public class DatabaseManager {

    private static final String DB_URL = "jdbc:sqlite:" + ConfigLoader.getDbPath() + "?busy_timeout=5000";
    /**
     * Opens a new connection to the configured SQLite database and sets a
     * 5-second busy timeout to prevent locking errors under concurrent access.
     *
     * @return an open {@link Connection} to the SQLite database
     * @throws SQLException if a database access error occurs
     */
    public static Connection connect() throws SQLException {
        Connection conn = DriverManager.getConnection(DB_URL);
        try (Statement stmt = conn.createStatement()) {
            // Wait up to 5 seconds if another thread or test process is accessing SQLite
            stmt.execute("PRAGMA busy_timeout = 5000;");
        }
        return conn;
    }
    /**
     * Returns a new connection to the SQLite database. Delegates directly to {@link #connect()}.
     *
     * @return an open {@link Connection} to the SQLite database
     * @throws SQLException if a database access error occurs
     */
    public static Connection getConnection() throws SQLException {
        return connect();
    }
    /**
     * Initializes the SQLite database schema if it does not already exist.
     * <p>
     * Enables WAL journal mode, creates the {@code journals}, {@code sessions},
     * {@code biosignals}, {@code alerts}, and {@code clinical_notes} tables,
     * ensures backward-compatible columns are present, and creates indexes
     * for frequent server queries.
     */
    public static void initializeDatabase() {
        String createJournalsTable = """
                CREATE TABLE IF NOT EXISTS journals (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    journal_code TEXT,
                    patient_id TEXT NOT NULL,
                    entry_date TEXT NOT NULL,
                    aura INTEGER NOT NULL,
                    sleep_hours REAL NOT NULL,
                    stress_level INTEGER NOT NULL,
                    notes TEXT
                );
                """;

        String createSessionsTable = """
                CREATE TABLE IF NOT EXISTS sessions (
                    session_id TEXT PRIMARY KEY,
                    patient_id TEXT NOT NULL,
                    start_time TEXT NOT NULL,
                    end_time TEXT
                );
                """;

        String createBiosignalsTable = """
                CREATE TABLE IF NOT EXISTS biosignals (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    session_id TEXT NOT NULL,
                    elapsed_ms INTEGER NOT NULL,
                    seq INTEGER NOT NULL,
                    acc_x INTEGER NOT NULL,
                    acc_y INTEGER NOT NULL,
                    acc_z INTEGER NOT NULL,
                    ecg_raw INTEGER NOT NULL,
                    FOREIGN KEY (session_id) REFERENCES sessions(session_id)
                );
                """;

        String createAlertsTable = """
                CREATE TABLE IF NOT EXISTS alerts (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    patient_id TEXT NOT NULL,
                    session_id TEXT NOT NULL,
                    alert_time TEXT NOT NULL,
                    bpm REAL NOT NULL,
                    std_dev_svm REAL NOT NULL,
                    acknowledged INTEGER NOT NULL DEFAULT 0
                );
                """;

        String createClinicalNotesTable = """
                CREATE TABLE IF NOT EXISTS clinical_notes (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    patient_id TEXT NOT NULL,
                    session_id TEXT NOT NULL,
                    note_time TEXT NOT NULL,
                    doctor_comment TEXT NOT NULL
                );
                """;

        try (Connection conn = connect();
             Statement stmt = conn.createStatement()) {

            // Enable Write-Ahead Logging (WAL) for concurrent reads & writes without locking
            stmt.execute("PRAGMA journal_mode = WAL;");
            stmt.execute("PRAGMA synchronous = NORMAL;");

            stmt.execute(createJournalsTable);
            try {
                stmt.execute("ALTER TABLE journals ADD COLUMN journal_code TEXT;");
            } catch (SQLException ignored) {
                // Column already exists
            }

            stmt.execute(createSessionsTable);
            stmt.execute(createBiosignalsTable);
            stmt.execute(createAlertsTable);
            stmt.execute(createClinicalNotesTable);

            // Indexes for frequent server queries
            stmt.execute("CREATE INDEX IF NOT EXISTS idx_journals_patient ON journals(patient_id);");
            stmt.execute("CREATE INDEX IF NOT EXISTS idx_sessions_patient ON sessions(patient_id);");
            stmt.execute("CREATE INDEX IF NOT EXISTS idx_biosignals_session ON biosignals(session_id);");
            stmt.execute("CREATE INDEX IF NOT EXISTS idx_alerts_ack ON alerts(acknowledged);");
            stmt.execute("CREATE INDEX IF NOT EXISTS idx_notes_session ON clinical_notes(session_id);");

            System.out.println("[DATABASE] SQLite database initialized successfully in WAL mode (" + ConfigLoader.getDbPath() + ").");
        } catch (SQLException e) {
            System.err.println("[DATABASE ERROR] Failed to initialize schema: " + e.getMessage());
            e.printStackTrace();
        }
    }
}