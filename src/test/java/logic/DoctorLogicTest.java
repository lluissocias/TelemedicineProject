package logic;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import processing.SignalProcessor;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Collections;

import static org.junit.jupiter.api.Assertions.*;

class DoctorLogicTest {

    private DoctorLogic logic;

    @BeforeEach
    void setUp() {
        logic = new DoctorLogic();
    }

    // --- 1. Validación de ID de paciente ---

    @Test
    void testValidatePatientIdValid() {
        assertEquals("PATIENT_05", logic.validatePatientId("5"));
        assertEquals("PATIENT_05", logic.validatePatientId("  05  "));
        assertEquals("PATIENT_123", logic.validatePatientId("123"));
    }

    @Test
    void testValidatePatientIdInvalidThrowsException() {
        assertThrows(IllegalArgumentException.class, () -> logic.validatePatientId(null));
        assertThrows(IllegalArgumentException.class, () -> logic.validatePatientId(""));
        assertThrows(IllegalArgumentException.class, () -> logic.validatePatientId("   "));
        assertThrows(IllegalArgumentException.class, () -> logic.validatePatientId("PATIENT_01"));
        assertThrows(IllegalArgumentException.class, () -> logic.validatePatientId("-5"));
    }

    // --- 2. Validación de anotaciones clínicas ---

    @Test
    void testAddClinicalAnnotationRejectsEmptyComment() {
        assertThrows(IllegalArgumentException.class,
                () -> logic.addClinicalAnnotation("PATIENT_01", "S1", null));
        assertThrows(IllegalArgumentException.class,
                () -> logic.addClinicalAnnotation("PATIENT_01", "S1", "   "));
    }

    // --- 3. Modelo SessionAnalysis ---

    @Test
    void testSessionAnalysisReportTextWithoutNotes() {
        SignalProcessor.SeizureReport report = new SignalProcessor.SeizureReport();
        report.riskLevel = "LOW";
        report.clinicalSummary = "Normal";

        DoctorLogic.SessionAnalysis analysis = new DoctorLogic.SessionAnalysis(
                "PATIENT_01", "SESSION_1", Collections.emptyList(), report, Collections.emptyList()
        );

        String text = analysis.getReportText();
        assertTrue(text.contains("Patient: PATIENT_01"));
        assertTrue(text.contains("Session: SESSION_1"));
        assertTrue(text.contains("No clinical annotations recorded yet."));
    }

    @Test
    void testSessionAnalysisReportTextWithNotes() {
        SignalProcessor.SeizureReport report = new SignalProcessor.SeizureReport();
        report.riskLevel = "HIGH";
        report.clinicalSummary = "Seizure suspected";

        DoctorLogic.SessionAnalysis analysis = new DoctorLogic.SessionAnalysis(
                "PATIENT_02", "SESSION_9", Collections.emptyList(), report,
                Arrays.asList("[2026-11-30 12:00:00] Adjust dosage", "[2026-11-30 12:30:00] Follow-up")
        );

        String text = analysis.getReportText();
        assertTrue(text.contains("Adjust dosage"));
        assertTrue(text.contains("Follow-up"));
        assertFalse(text.contains("No clinical annotations recorded yet."));
    }

    // --- 4. Exportación de informe PDF ---

    @Test
    void testExportClinicalReportAppendsPdfExtensionAndWritesValidPdf(@TempDir Path tempDir) throws Exception {
        File targetWithoutExt = tempDir.resolve("report_test").toFile();

        logic.exportClinicalReport(targetWithoutExt, "PATIENT_01", "HIGH", "Line 1 (test)\nLine 2 \\ check");

        File expectedPdf = new File(targetWithoutExt.getAbsolutePath() + ".pdf");
        assertTrue(expectedPdf.exists());
        assertTrue(expectedPdf.length() > 0);

        String content = Files.readString(expectedPdf.toPath(), StandardCharsets.ISO_8859_1);
        assertTrue(content.startsWith("%PDF-1.4"));
        assertTrue(content.contains("PATIENT_01"));
        assertTrue(content.contains("Line 1 \\(test\\)")); // Verifica escape de paréntesis
        assertTrue(content.endsWith("%%EOF"));
    }

    @Test
    void testExportClinicalReportKeepsExistingPdfExtension(@TempDir Path tempDir) throws Exception {
        File targetWithExt = tempDir.resolve("already_named.pdf").toFile();

        logic.exportClinicalReport(targetWithExt, "PATIENT_03", "LOW", "Normal baseline");

        assertTrue(targetWithExt.exists());
        assertFalse(new File(targetWithExt.getAbsolutePath() + ".pdf").exists());
    }

    @Test
    void testExportClinicalReportInvalidArgsThrowsException(@TempDir Path tempDir) {
        File validFile = tempDir.resolve("out.pdf").toFile();

        assertThrows(IllegalArgumentException.class,
                () -> logic.exportClinicalReport(null, "PATIENT_01", "LOW", "Report"));
        assertThrows(IllegalArgumentException.class,
                () -> logic.exportClinicalReport(validFile, "PATIENT_01", "LOW", null));
        assertThrows(IllegalArgumentException.class,
                () -> logic.exportClinicalReport(validFile, "PATIENT_01", "LOW", ""));
    }

    // --- 5. Dirección del servidor ---

    @Test
    void testGetServerAddressFormat() {
        String address = logic.getServerAddress();
        assertNotNull(address);
        assertTrue(address.contains(":"));
    }
}