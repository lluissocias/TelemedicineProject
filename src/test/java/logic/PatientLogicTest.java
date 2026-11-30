package logic;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

import static org.junit.jupiter.api.Assertions.*;

class PatientLogicTest {

    private PatientLogic logic;

    @BeforeEach
    void setUp() {
        logic = new PatientLogic(null);
    }

    // --- 1. Estado inicial ---

    @Test
    void testInitialState() {
        assertEquals("PATIENT_01", logic.getAssignedPatientId());
        assertFalse(logic.isRecording());
        assertEquals(0, logic.getElapsedSeconds());
        assertEquals(11, logic.getMinRecordingSeconds());
        assertEquals(300, logic.getMaxRecordingSeconds());
    }

    // --- 2. Login y formateo de ID ---

    @Test
    void testLoginValidIds() {
        assertTrue(logic.login("7"));
        assertEquals("PATIENT_07", logic.getAssignedPatientId());

        assertTrue(logic.login("  42  "));
        assertEquals("PATIENT_42", logic.getAssignedPatientId());

        assertTrue(logic.login("105"));
        assertEquals("PATIENT_105", logic.getAssignedPatientId());
    }

    @Test
    void testLoginInvalidIdsReturnFalseAndKeepPreviousId() {
        assertTrue(logic.login("12"));

        assertFalse(logic.login(null));
        assertFalse(logic.login(""));
        assertFalse(logic.login("   "));
        assertFalse(logic.login("PATIENT_12"));
        assertFalse(logic.login("-3"));
        assertFalse(logic.login("99999999999999999999")); // Overflow de int

        assertEquals("PATIENT_12", logic.getAssignedPatientId());
    }

    // --- 3. Control de grabación y temporizador ---

    @Test
    void testUpdateElapsedTimeIgnoredWhenNotRecording() {
        logic.updateElapsedTime();
        assertEquals(0, logic.getElapsedSeconds());
    }

    @Test
    void testUpdateElapsedTimeStopsAtMaxDuration() throws Exception {
        setPrivateField("isRecording", true);
        setPrivateField("elapsedSeconds", logic.getMaxRecordingSeconds() - 1);

        logic.updateElapsedTime();

        assertEquals(logic.getMaxRecordingSeconds(), logic.getElapsedSeconds());
        assertFalse(logic.isRecording());
    }

    @Test
    void testStopRecordingClearsFlag() throws Exception {
        setPrivateField("isRecording", true);

        logic.stopRecording();

        assertFalse(logic.isRecording());
    }

    @Test
    void testCancelFalseAlarmDoesNothingIfNoEmergencyDispatched() {
        assertDoesNotThrow(() -> logic.cancelFalseAlarm());
    }

    // --- 4. Sanitización de mensajes del protocolo ---

    @Test
    void testSanitizeRemovesSemicolonsAndNewlines() throws Exception {
        Method sanitize = PatientLogic.class.getDeclaredMethod("sanitize", String.class);
        sanitize.setAccessible(true);

        assertEquals("", sanitize.invoke(null, new Object[]{null}));
        assertEquals("Dolor leve, cansancio", sanitize.invoke(null, "  Dolor leve; cansancio  "));
        assertEquals("Linea 1 Linea 2", sanitize.invoke(null, "Linea 1\r\nLinea 2"));
    }

    private void setPrivateField(String fieldName, Object value) throws Exception {
        Field field = PatientLogic.class.getDeclaredField(fieldName);
        field.setAccessible(true);
        field.set(logic, value);
    }
}