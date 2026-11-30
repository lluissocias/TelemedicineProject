package server;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class DatabaseManagerTest {

    @BeforeAll
    static void initDb() {
        DatabaseManager.initializeDatabase();
    }

    @Test
    void testConnectAndGetConnectionReturnOpenConnection() throws Exception {
        try (Connection c1 = DatabaseManager.connect();
             Connection c2 = DatabaseManager.getConnection()) {
            assertNotNull(c1);
            assertFalse(c1.isClosed());
            assertNotNull(c2);
            assertFalse(c2.isClosed());
        }
    }

    @Test
    void testInitializeDatabaseIsIdempotent() {
        assertDoesNotThrow(DatabaseManager::initializeDatabase);
    }

    @Test
    void testAllTablesExist() throws Exception {
        Set<String> tables = querySqliteMaster("table");

        assertTrue(tables.contains("journals"));
        assertTrue(tables.contains("sessions"));
        assertTrue(tables.contains("biosignals"));
        assertTrue(tables.contains("alerts"));
        assertTrue(tables.contains("clinical_notes"));
    }

    @Test
    void testAllIndexesExist() throws Exception {
        Set<String> indexes = querySqliteMaster("index");

        assertTrue(indexes.contains("idx_journals_patient"));
        assertTrue(indexes.contains("idx_sessions_patient"));
        assertTrue(indexes.contains("idx_biosignals_session"));
        assertTrue(indexes.contains("idx_alerts_ack"));
        assertTrue(indexes.contains("idx_notes_session"));
    }

    @Test
    void testWalModeEnabled() throws Exception {
        try (Connection conn = DatabaseManager.connect();
             Statement stmt = conn.createStatement();
             ResultSet rs = stmt.executeQuery("PRAGMA journal_mode;")) {
            assertTrue(rs.next());
            assertEquals("wal", rs.getString(1).toLowerCase());
        }
    }

    @Test
    void testJournalsTableHasJournalCodeColumn() throws Exception {
        Set<String> columns = new HashSet<>();
        try (Connection conn = DatabaseManager.connect();
             Statement stmt = conn.createStatement();
             ResultSet rs = stmt.executeQuery("PRAGMA table_info(journals);")) {
            while (rs.next()) {
                columns.add(rs.getString("name"));
            }
        }
        assertTrue(columns.contains("journal_code"));
    }

    @Test
    void testAlertsDefaultAcknowledgedWithRollback() throws Exception {
        try (Connection conn = DatabaseManager.connect()) {
            conn.setAutoCommit(false);
            try {
                String insert = "INSERT INTO alerts (patient_id, session_id, alert_time, bpm, std_dev_svm) " +
                        "VALUES ('TEST_P', 'TEST_S', '2026-11-30T12:00:00', 125.0, 0.55)";
                try (Statement stmt = conn.createStatement()) {
                    stmt.executeUpdate(insert);
                }

                try (PreparedStatement ps = conn.prepareStatement(
                        "SELECT acknowledged FROM alerts WHERE patient_id = 'TEST_P' AND session_id = 'TEST_S'");
                     ResultSet rs = ps.executeQuery()) {
                    assertTrue(rs.next());
                    assertEquals(0, rs.getInt("acknowledged"));
                }
            } finally {
                conn.rollback(); // Deja hospital.db intacta
            }
        }
    }

    private Set<String> querySqliteMaster(String type) throws Exception {
        Set<String> names = new HashSet<>();
        try (Connection conn = DatabaseManager.connect();
             PreparedStatement ps = conn.prepareStatement("SELECT name FROM sqlite_master WHERE type = ?")) {
            ps.setString(1, type);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    names.add(rs.getString("name"));
                }
            }
        }
        return names;
    }
}