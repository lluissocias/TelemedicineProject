    package processing;

    import java.util.ArrayList;
    import java.util.List;

    public class SignalProcessor {

        // BITalino Hardware Specifications (10-bit ADC)
        private static final double VCC = 3.3;             // Operating voltage in Volts
        private static final double G_ECG = 1100.0;        // ECG Sensor Gain
        private static final int N_BITS = 10;              // 10-bit ADC resolution
        private static final double MAX_ADC = 1023.0;      // 2^10 - 1

        // Accelerometer calibration defaults for 10-bit
        private static final double C_MIN = 408.0;         // Approximate -1g
        private static final double C_MAX = 616.0;         // Approximate +1g

        // Clinical Thresholds for Epilepsy Detection
        private static final double TREMOR_STD_THRESHOLD = 0.35; // Acceleration dispersion threshold in g
        private static final double ICTAL_TACHYCARDIA_BPM = 100.0; // Heart rate alert threshold
        private static final double R_PEAK_THRESHOLD_MV = 0.25;    // Amplitude threshold for R-peak detection in mV

        /**
         * Data carrier for a single processed sample in physical units.
         */
        public static class ProcessedSample {
            public final long elapsedMs;
            public final double accX;
            public final double accY;
            public final double accZ;
            public final double svm;
            public final double ecgMv;

            public ProcessedSample(long elapsedMs, double accX, double accY, double accZ, double svm, double ecgMv) {
                this.elapsedMs = elapsedMs;
                this.accX = accX;
                this.accY = accY;
                this.accZ = accZ;
                this.svm = svm;
                this.ecgMv = ecgMv;
            }
        }

        /**
         * Clinical analysis report generated for a recording session.
         */
        public static class SeizureReport {
            public int totalSamples;
            public double meanSvm;
            public double stdDevSvm;
            public double maxSvm;
            public double estimatedBpm;
            public boolean tremorDetected;
            public boolean tachycardiaDetected;
            public String riskLevel; // "LOW", "MODERATE", "HIGH"
            public String clinicalSummary;

            @Override
            public String toString() {
                return String.format(
                        "--- SEIZURE ANALYSIS REPORT ---\n" +
                                "Samples Analyzed: %d\n" +
                                "Movement (SVM): Mean = %.2f g | StdDev = %.2f g | Max = %.2f g\n" +
                                "Heart Rate (ECG): %.1f BPM\n" +
                                "Tremor Activity: %s\n" +
                                "Ictal Tachycardia: %s\n" +
                                "RISK LEVEL: %s\n" +
                                "SUMMARY: %s\n" +
                                "-------------------------------",
                        totalSamples, meanSvm, stdDevSvm, maxSvm, estimatedBpm,
                        tremorDetected ? "DETECTED" : "NORMAL",
                        tachycardiaDetected ? "DETECTED" : "NORMAL",
                        riskLevel, clinicalSummary
                );
            }
        }

        // --- Physical Conversion Transfer Functions ---

        public static double rawToEcgMv(int rawEcg) {
            double vIn = ((double) rawEcg / MAX_ADC) * VCC;
            double vSignal = (vIn - (VCC / 2.0)) / G_ECG;
            return vSignal * 1000.0; // Millivolts
        }

        public static double rawToAccG(int rawAcc) {
            return (2.0 * ((double) rawAcc - C_MIN) / (C_MAX - C_MIN)) - 1.0;
        }

        public static double computeSvm(double ax, double ay, double az) {
            return Math.sqrt(ax * ax + ay * ay + az * az);
        }

        // --- Statistical Operations ---

        public static double calculateMean(List<Double> values) {
            if (values == null || values.isEmpty()) return 0.0;
            double sum = 0.0;
            for (double v : values) sum += v;
            return sum / values.size();
        }

        public static double calculateStdDev(List<Double> values) {
            if (values == null || values.size() < 2) return 0.0;
            double mean = calculateMean(values);
            double sumSquaredDiff = 0.0;
            for (double v : values) {
                sumSquaredDiff += Math.pow(v - mean, 2);
            }
            return Math.sqrt(sumSquaredDiff / values.size());
        }

        // --- Seizure Detection Engine ---

        /**
         * Executes feature extraction and seizure risk classification across a recorded session.
         */
        public static SeizureReport analyzeSession(List<ProcessedSample> samples) {
            SeizureReport report = new SeizureReport();
            report.totalSamples = samples.size();

            if (samples.isEmpty()) {
                report.riskLevel = "LOW";
                report.clinicalSummary = "No data samples available for analysis.";
                return report;
            }

            List<Double> svmList = new ArrayList<>();
            List<Long> rPeakTimestamps = new ArrayList<>();

            double maxSvm = 0.0;
            long lastPeakTime = -1000; // Refractory period tracker (minimum 300 ms between R peaks)

            for (int i = 0; i < samples.size(); i++) {
                ProcessedSample s = samples.get(i);
                svmList.add(s.svm);

                if (s.svm > maxSvm) {
                    maxSvm = s.svm;
                }

                // Simple QRS / R-peak detector with refractory period of 300ms (max HR ~200 BPM)
                if (s.ecgMv > R_PEAK_THRESHOLD_MV && (s.elapsedMs - lastPeakTime) > 300) {
                    rPeakTimestamps.add(s.elapsedMs);
                    lastPeakTime = s.elapsedMs;
                }
            }

            // 1. Motor Analysis (SVM Metrics)
            report.meanSvm = calculateMean(svmList);
            report.stdDevSvm = calculateStdDev(svmList);
            report.maxSvm = maxSvm;
            report.tremorDetected = report.stdDevSvm > TREMOR_STD_THRESHOLD;

            // 2. Cardiac Analysis (Heart Rate Estimation from RR intervals)
            if (rPeakTimestamps.size() >= 2) {
                List<Double> rrIntervals = new ArrayList<>();
                for (int i = 1; i < rPeakTimestamps.size(); i++) {
                    rrIntervals.add((double) (rPeakTimestamps.get(i) - rPeakTimestamps.get(i - 1)));
                }
                double meanRrMs = calculateMean(rrIntervals);
                if (meanRrMs > 0) {
                    report.estimatedBpm = 60000.0 / meanRrMs; // ms to BPM
                }
            } else {
                // Baseline default if recording is too short for multiple heartbeats
                report.estimatedBpm = 75.0;
            }

            report.tachycardiaDetected = report.estimatedBpm >= ICTAL_TACHYCARDIA_BPM;

            // 3. Multi-modal Clinical Decision Rule
            if (report.tremorDetected && report.tachycardiaDetected) {
                report.riskLevel = "HIGH";
                report.clinicalSummary = "Suspected Tonic-Clonic Seizure: Concurrent high-frequency motor tremors and autonomic tachycardia.";
            } else if (report.tremorDetected) {
                report.riskLevel = "MODERATE";
                report.clinicalSummary = "Abnormal Motor Activity: Intense movement or tremor detected without marked autonomic elevation.";
            } else if (report.tachycardiaDetected) {
                report.riskLevel = "MODERATE";
                report.clinicalSummary = "Autonomic Alteration: Tachycardia observed while patient is at rest (potential pre-ictal aura).";
            } else {
                report.riskLevel = "LOW";
                report.clinicalSummary = "Normal Physiological Baseline: Stable motion vector and resting cardiac rhythm.";
            }

            return report;
        }
    }