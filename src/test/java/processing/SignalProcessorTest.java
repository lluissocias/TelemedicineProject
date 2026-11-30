package processing;

import org.junit.jupiter.api.Test;
import processing.SignalProcessor.ProcessedSample;
import processing.SignalProcessor.SeizureReport;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class SignalProcessorTest {

    // --- 1. Conversiones físicas ---

    @Test
    void testRawToEcgMv() {
        assertEquals(-1.5, SignalProcessor.rawToEcgMv(0), 0.01);
        assertEquals(0.0, SignalProcessor.rawToEcgMv(512), 0.01);
        assertEquals(1.5, SignalProcessor.rawToEcgMv(1023), 0.01);
    }

    @Test
    void testRawToAccG() {
        assertEquals(-1.0, SignalProcessor.rawToAccG(408), 0.001);
        assertEquals(0.0, SignalProcessor.rawToAccG(512), 0.001);
        assertEquals(1.0, SignalProcessor.rawToAccG(616), 0.001);
    }

    @Test
    void testComputeSvm() {
        assertEquals(5.0, SignalProcessor.computeSvm(3.0, 4.0, 0.0), 0.001);
        assertEquals(1.0, SignalProcessor.computeSvm(0.0, 0.0, 1.0), 0.001);
        assertEquals(0.0, SignalProcessor.computeSvm(0.0, 0.0, 0.0), 0.001);
    }

    // --- 2. Estadística ---

    @Test
    void testCalculateMean() {
        assertEquals(0.0, SignalProcessor.calculateMean(null));
        assertEquals(0.0, SignalProcessor.calculateMean(Collections.emptyList()));
        assertEquals(2.0, SignalProcessor.calculateMean(Arrays.asList(1.0, 2.0, 3.0)), 0.001);
    }

    @Test
    void testCalculateStdDev() {
        assertEquals(0.0, SignalProcessor.calculateStdDev(null));
        assertEquals(0.0, SignalProcessor.calculateStdDev(Collections.singletonList(5.0)));
        assertEquals(0.0, SignalProcessor.calculateStdDev(Arrays.asList(3.0, 3.0, 3.0)), 0.001);
        assertEquals(2.0, SignalProcessor.calculateStdDev(Arrays.asList(2.0, 4.0, 4.0, 4.0, 5.0, 5.0, 7.0, 9.0)), 0.001);
    }

    // --- 3. Motor de detección de crisis ---

    @Test
    void testAnalyzeSessionEmpty() {
        SeizureReport report = SignalProcessor.analyzeSession(Collections.emptyList());

        assertEquals(0, report.totalSamples);
        assertEquals("LOW", report.riskLevel);
    }

    @Test
    void testAnalyzeSessionNormalBaseline() {
        // SVM estable (1.0g) y picos R cada 800 ms -> 75 BPM
        List<ProcessedSample> samples = buildSyntheticSession(false, 800);
        SeizureReport report = SignalProcessor.analyzeSession(samples);

        assertFalse(report.tremorDetected);
        assertFalse(report.tachycardiaDetected);
        assertEquals(75.0, report.estimatedBpm, 0.1);
        assertEquals("LOW", report.riskLevel);
    }

    @Test
    void testAnalyzeSessionTremorOnly() {
        // SVM oscilando entre 0.5g y 2.0g (stdDev > 0.35), ritmo normal (75 BPM)
        List<ProcessedSample> samples = buildSyntheticSession(true, 800);
        SeizureReport report = SignalProcessor.analyzeSession(samples);

        assertTrue(report.tremorDetected);
        assertFalse(report.tachycardiaDetected);
        assertEquals("MODERATE", report.riskLevel);
    }

    @Test
    void testAnalyzeSessionTachycardiaOnly() {
        // SVM estable, picos R cada 500 ms -> 120 BPM (>= 100)
        List<ProcessedSample> samples = buildSyntheticSession(false, 500);
        SeizureReport report = SignalProcessor.analyzeSession(samples);

        assertFalse(report.tremorDetected);
        assertTrue(report.tachycardiaDetected);
        assertEquals(120.0, report.estimatedBpm, 0.1);
        assertEquals("MODERATE", report.riskLevel);
    }

    @Test
    void testAnalyzeSessionHighRiskSeizure() {
        // Temblor + taquicardia (120 BPM)
        List<ProcessedSample> samples = buildSyntheticSession(true, 500);
        SeizureReport report = SignalProcessor.analyzeSession(samples);

        assertTrue(report.tremorDetected);
        assertTrue(report.tachycardiaDetected);
        assertEquals("HIGH", report.riskLevel);
    }

    @Test
    void testRefractoryPeriodIgnoresClosePeaks() {
        List<ProcessedSample> samples = Arrays.asList(
                new ProcessedSample(0, 0, 0, 1, 1.0, 0.8),    // Pico 1 válido
                new ProcessedSample(200, 0, 0, 1, 1.0, 0.8),  // Ignorado (< 300 ms)
                new ProcessedSample(1000, 0, 0, 1, 1.0, 0.8)  // Pico 2 válido -> RR = 1000 ms (60 BPM)
        );

        SeizureReport report = SignalProcessor.analyzeSession(samples);
        assertEquals(60.0, report.estimatedBpm, 0.1);
    }

    @Test
    void testShortSessionDefaultsTo75Bpm() {
        List<ProcessedSample> samples = Collections.singletonList(
                new ProcessedSample(0, 0, 0, 1, 1.0, 0.8)
        );

        SeizureReport report = SignalProcessor.analyzeSession(samples);
        assertEquals(75.0, report.estimatedBpm, 0.01);
    }

    // Helper para generar sesiones sintéticas de 5 picos R
    private List<ProcessedSample> buildSyntheticSession(boolean withTremor, long rrIntervalMs) {
        List<ProcessedSample> samples = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            double svm = withTremor ? (i % 2 == 0 ? 0.5 : 2.0) : 1.0;
            samples.add(new ProcessedSample(i * rrIntervalMs, 0, 0, svm, svm, 0.8));
        }
        return samples;
    }
}