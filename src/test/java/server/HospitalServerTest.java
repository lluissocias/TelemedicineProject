package server;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.lang.reflect.Field;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class HospitalServerTest {

    private static final String TEST_PATIENT = "TEST_P_INT";
    private static final String TEST_SESSION = "TEST_S_INT";
    private static Thread serverThread;

    @BeforeAll
    static void startServer() throws Exception {
        // Aseguramos que running = true por si se re-ejecuta en la misma JVM
        Field runningField = HospitalServer.class.getDeclaredField("running");
        runningField.setAccessible(true);
        runningField.set(null, true);

        serverThread = new Thread(() -> HospitalServer.main(new String[]{}), "TestHospitalServer");
        serverThread.setDaemon(true);
        serverThread.start();

        // Esperamos a que el puerto esté escuchando (máx. 3 segundos)
        int port = ConfigLoader.getServerPort();
        boolean ready = false;
        for (int i = 0; i < 30; i++) {
            try (Socket s = new Socket("localhost", port)) {
                ready = true;
                break;
            } catch (Exception ignored) {
                Thread.sleep(100);
            }
        }
        assertTrue(ready, "HospitalServer no arrancó a tiempo en el puerto " + port);
    }

    @AfterAll
    static void stopServerAndCleanupDb() throws Exception {
        // 1. Cierre limpio del servidor
        Field runningField = HospitalServer.class.getDeclaredField("running");
        runningField.setAccessible(true);
        runningField.set(null, false);

        Field socketField = HospitalServer.class.getDeclaredField("serverSocket");
        socketField.setAccessible(true);
        ServerSocket ss = (ServerSocket) socketField.get(null);
        if (ss != null && !ss.isClosed()) {
            ss.close();
        }
        if (serverThread != null) {
            serverThread.join(2000);
        }

        // 2. Limpieza de los datos de prueba en hospital.db
        try (Connection conn = DatabaseManager.connect()) {
            deleteBy(conn, "DELETE FROM biosignals WHERE session_id = ?", TEST_SESSION);
            deleteBy(conn, "DELETE FROM clinical_notes WHERE session_id = ?", TEST_SESSION);
            deleteBy(conn, "DELETE FROM alerts WHERE patient_id = ?", TEST_PATIENT);
            deleteBy(conn, "DELETE FROM sessions WHERE session_id = ?", TEST_SESSION);
            deleteBy(conn, "DELETE FROM journals WHERE patient_id = ?", TEST_PATIENT);
        }
    }

    private static void deleteBy(Connection conn, String sql, String param) throws Exception {
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, param);
            ps.executeUpdate();
        }
    }

    // --- Helper de comunicación TCP ---

    private List<String> sendCommand(String command, String endMarker) throws Exception {
        List<String> lines = new ArrayList<>();
        try (Socket socket = new Socket("localhost", ConfigLoader.getServerPort());
             PrintWriter out = new PrintWriter(
                     new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8), true);
             BufferedReader in = new BufferedReader(
                     new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8))) {

            socket.setSoTimeout(3000);
            out.println(command);

            if (endMarker == null) {
                lines.add(in.readLine());
            } else {
                String line;
                while ((line = in.readLine()) != null) {
                    if (endMarker.equals(line)) {
                        break;
                    }
                    lines.add(line);
                }
            }
        }
        return lines;
    }

    // --- 1. Comandos inválidos y desconocidos ---

    @Test
    void testUnknownAndMalformedCommands() throws Exception {
        assertEquals("ERR_UNKNOWN_COMMAND", sendCommand("PING_TEST", null).get(0));
        assertEquals("ERR_INVALID_SYMPTOMS_FORMAT", sendCommand("SYMPTOMS;incomplete", null).get(0));
        assertEquals("ERR_INVALID_DATA", sendCommand("DATA;short", null).get(0));
    }

    // --- 2. Diario de síntomas ---

    @Test
    void testSymptomsAndGetJournals() throws Exception {
        String ack = sendCommand(
                "SYMPTOMS;" + TEST_PATIENT + ";2026-11-30 12:00:00;true;7.5;4;Test note",
                null
        ).get(0);
        assertTrue(ack.startsWith("ACK_SYMPTOMS;JRN_" + TEST_PATIENT));

        List<String> rows = sendCommand("GET_JOURNALS;" + TEST_PATIENT, "END_JOURNALS");
        assertFalse(rows.isEmpty());
        assertTrue(rows.get(0).contains("2026-11-30 12:00:00;1;7.5;4;Test note"));
    }

    // --- 3. Ciclo completo de sesión y bioseñales ---

    @Test
    void testSessionLifecycleAndSignals() throws Exception {
        assertEquals("ACK_START_SESSION",
                sendCommand("START_SESSION;" + TEST_PATIENT + ";" + TEST_SESSION + ";2026-11-30 12:05:00", null).get(0));

        assertEquals("ACK_DATA",
                sendCommand("DATA;" + TEST_PATIENT + ";" + TEST_SESSION + ";20;1;512;512;616;700", null).get(0));

        assertEquals("ACK_END_SESSION",
                sendCommand("END_SESSION;" + TEST_PATIENT + ";" + TEST_SESSION + ";2026-11-30 12:06:00", null).get(0));

        List<String> sessions = sendCommand("GET_SESSIONS;" + TEST_PATIENT, "END_SESSIONS");
        assertTrue(sessions.stream().anyMatch(s -> s.contains(TEST_SESSION) && s.contains("2026-11-30 12:06:00")));

        List<String> signals = sendCommand("GET_SIGNALS;" + TEST_SESSION, "END_SIGNALS");
        assertEquals(1, signals.size());
        assertEquals("SIGNAL_ROW;20;512;512;616;700", signals.get(0));
    }

    // --- 4. Alertas de emergencia ---

    @Test
    void testEmergencyAndPollAlert() throws Exception {
        String ack = sendCommand(
                "EMERGENCY;" + TEST_PATIENT + ";" + TEST_SESSION + ";2026-11-30 12:10:00;135.5;0.620",
                null
        ).get(0);
        assertEquals("ACK_EMERGENCY", ack);

        String poll = sendCommand("POLL_ALERT", null).get(0);
        assertTrue(poll.startsWith("ALERT_FOUND;"));
    }

    // --- 5. Anotaciones clínicas y logout ---

    @Test
    void testClinicalNotesAndLogout() throws Exception {
        assertEquals("ACK_CLINICAL_NOTE",
                sendCommand("ADD_CLINICAL_NOTE;" + TEST_PATIENT + ";" + TEST_SESSION + ";2026-11-30 12:15:00;Check EEG", null).get(0));

        List<String> notes = sendCommand("GET_CLINICAL_NOTES;" + TEST_SESSION, "END_CLINICAL_NOTES");
        assertTrue(notes.stream().anyMatch(n -> n.contains("Check EEG")));

        assertEquals("ACK_LOGOUT", sendCommand("LOGOUT;" + TEST_PATIENT, null).get(0));
    }
}