
package logic;

import processing.SignalProcessor;
import server.ConfigLoader;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.net.Socket;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import java.io.IOException;
import java.io.OutputStreamWriter;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
/**
 * Encapsulates the business logic and TCP client communication for the doctor
 * telemedicine portal, including patient record retrieval, emergency alert polling,
 * clinical annotations, biosignal session analysis, and PDF report export.
 */

public class DoctorLogic {

    private static final String SERVER_HOST = ConfigLoader.getServerHost();
    private static final int SERVER_PORT = ConfigLoader.getServerPort();

    private static final DateTimeFormatter DATE_FORMATTER =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    // -------------------- MODELOS DE DATOS --------------------
    /**
     * Container holding a patient's symptom journal entries and recorded telemetry sessions.
     */
    public static class PatientData {
        public final List<String[]> journals = new ArrayList<>();
        public final List<String[]> sessions = new ArrayList<>();
    }
    /**
     * Immutable representation of an unacknowledged seizure emergency alert retrieved from the server.
     */
    public static class EmergencyAlert {
        public final String patientId;
        public final String sessionId;
        public final String alertTime;
        public final double bpm;
        public final double svm;
        /**
         * Creates a new emergency alert record.
         *
         * @param patientId identifier of the affected patient
         * @param sessionId identifier of the active telemetry session
         * @param alertTime timestamp when the alert was triggered
         * @param bpm       estimated heart rate in beats per minute
         * @param svm       standard deviation of the Signal Vector Magnitude in g
         */
        public EmergencyAlert(String patientId, String sessionId,
                              String alertTime, double bpm, double svm) {
            this.patientId = patientId;
            this.sessionId = sessionId;
            this.alertTime = alertTime;
            this.bpm = bpm;
            this.svm = svm;
        }
    }/**
     * Aggregates the processed biosignal samples, automated seizure analysis report,
     * and attending physician annotations for a single telemetry session.
     */

    public static class SessionAnalysis {
        public final String patientId;
        public final String sessionId;
        public final List<SignalProcessor.ProcessedSample> samples;
        public final SignalProcessor.SeizureReport report;
        public final List<String> clinicalNotes;

        /**
         * Creates a new session analysis bundle.
         *
         * @param patientId     patient identifier
         * @param sessionId     telemetry session identifier
         * @param samples       processed biosignal samples for the session
         * @param report        automated clinical seizure report
         * @param clinicalNotes chronological list of doctor annotations
         */
        public SessionAnalysis(String patientId, String sessionId,
                               List<SignalProcessor.ProcessedSample> samples,
                               SignalProcessor.SeizureReport report,
                               List<String> clinicalNotes) {
            this.patientId = patientId;
            this.sessionId = sessionId;
            this.samples = samples;
            this.report = report;
            this.clinicalNotes = clinicalNotes;
        }

        /**
         * Builds a formatted plain-text summary combining the automated seizure report
         * and all recorded clinical annotations.
         *
         * @return complete clinical report text
         */
        public String getReportText() {
            StringBuilder text = new StringBuilder();
            text.append("Patient: ").append(patientId)
                    .append("\nSession: ").append(sessionId)
                    .append("\n\n").append(report.toString())
                    .append("\n--- DOCTOR CLINICAL ANNOTATIONS ---\n");

            if (clinicalNotes.isEmpty()) {
                text.append("No clinical annotations recorded yet.\n");
            } else {
                for (String note : clinicalNotes) {
                    text.append(note).append("\n");
                }
            }

            return text.toString();
        }
    }

    // -------------------- COMUNICACIÓN TCP --------------------
    /**
     * Sends a single protocol command to the hospital server over TCP and collects the response lines.
     *
     * @param command   protocol command string to transmit
     * @param endMarker expected multi-line terminator token, or {@code null} for single-line replies
     * @return list of response lines received from the server (excluding {@code endMarker})
     * @throws Exception if a network error, timeout, or server protocol error occurs
     */
    private List<String> sendNetworkQuery(String command, String endMarker) throws Exception {
        List<String> lines = new ArrayList<>();

        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress(SERVER_HOST, SERVER_PORT), 3000);
            socket.setSoTimeout(5000);

            try (PrintWriter out = new PrintWriter(
                    new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8), true);
                 BufferedReader in = new BufferedReader(
                         new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8))) {

                out.println(command);

                if (endMarker == null) {
                    String reply = in.readLine();
                    if (reply == null) {
                        throw new IOException("Server closed connection without reply.");
                    }
                    lines.add(reply);
                } else {
                    String line;
                    while ((line = in.readLine()) != null) {
                        if (endMarker.equals(line)) {
                            break;
                        }
                        if (line.startsWith("ERR_")) {
                            throw new IOException("Server protocol error: " + line);
                        }
                        lines.add(line);
                    }
                }
            }
        }
        return lines;
    }
    /**
     * Returns the configured hospital server address in {@code host:port} format.
     *
     * @return server host and port string
     */
    public String getServerAddress() {
        return SERVER_HOST + ":" + SERVER_PORT;
    }

    // -------------------- VALIDACIÓN --------------------
    /**
     * Validates a raw numeric patient identifier and formats it into the canonical
     * {@code PATIENT_XX} protocol identifier.
     *
     * @param rawId raw user input containing only digits
     * @return formatted patient ID (e.g., {@code "PATIENT_05"})
     * @throws IllegalArgumentException if {@code rawId} is {@code null} or contains non-numeric characters
     */
    public String validatePatientId(String rawId) {
        if (rawId == null || !rawId.trim().matches("\\d+")) {
            throw new IllegalArgumentException(
                    "El ID del paciente debe contener únicamente números.");
        }

        int number = Integer.parseInt(rawId.trim());
        return String.format("PATIENT_%02d", number);
    }

    // -------------------- CONSULTA DE PACIENTES --------------------
    /**
     * Fetches all symptom journal entries and telemetry sessions for the specified patient.
     *
     * @param patientId canonical patient identifier
     * @return {@link PatientData} populated with journals and sessions
     * @throws Exception if communication with the server fails
     */
    public PatientData loadPatientData(String patientId) throws Exception {
        PatientData data = new PatientData();

        List<String> journalRows = sendNetworkQuery(
                "GET_JOURNALS;" + patientId, "END_JOURNALS");

        for (String row : journalRows) {
            String[] parts = row.split(";", 6);

            if (parts.length >= 6) {
                data.journals.add(new String[]{
                        parts[1],
                        "1".equals(parts[2]) ? "YES" : "NO",
                        parts[3],
                        parts[4],
                        parts[5]
                });
            }
        }

        List<String> sessionRows = sendNetworkQuery(
                "GET_SESSIONS;" + patientId, "END_SESSIONS");

        for (String row : sessionRows) {
            String[] parts = row.split(";", 4);

            if (parts.length >= 4) {
                data.sessions.add(new String[]{
                        parts[1], parts[2], parts[3]
                });
            }
        }

        return data;
    }

    // -------------------- MONITORIZACIÓN DE EMERGENCIAS --------------------
    /**
     * Polls the hospital server for the oldest unacknowledged emergency seizure alert.
     *
     * @return an {@link EmergencyAlert} if one is pending, or {@code null} if no alerts exist
     * @throws Exception if communication with the server fails
     */
    public EmergencyAlert pollEmergency() throws Exception {
        List<String> reply = sendNetworkQuery("POLL_ALERT", null);

        if (reply.isEmpty() || !reply.get(0).startsWith("ALERT_FOUND;")) {
            return null;
        }

        String[] parts = reply.get(0).split(";");

        if (parts.length < 6) {
            return null;
        }

        return new EmergencyAlert(
                parts[1],
                parts[2],
                parts[3],
                Double.parseDouble(parts[4].replace(",", ".")),
                Double.parseDouble(parts[5].replace(",", "."))
        );
    }

    // -------------------- ANOTACIONES CLÍNICAS --------------------
    /**
     * Sanitizes and transmits a new doctor clinical annotation to the server for a given session.
     *
     * @param patientId canonical patient identifier
     * @param sessionId telemetry session identifier
     * @param comment   non-empty clinical comment text
     * @throws IllegalArgumentException if {@code comment} is {@code null} or blank
     * @throws Exception                if the server rejects the note or a network error occurs
     */
    public void addClinicalAnnotation(String patientId, String sessionId, String comment) throws Exception {
        if (comment == null || comment.trim().isEmpty()) {
            throw new IllegalArgumentException("La anotación clínica no puede estar vacía.");
        }

        String noteTime = LocalDateTime.now().format(DATE_FORMATTER);
        String safeComment = comment.trim().replace(";", ",").replaceAll("[\\r\\n]+", " ");

        String message = "ADD_CLINICAL_NOTE;" + patientId + ";" + sessionId + ";" + noteTime + ";" + safeComment;
        List<String> reply = sendNetworkQuery(message, null);

        if (reply.isEmpty() || !reply.get(0).startsWith("ACK_CLINICAL_NOTE")) {
            throw new IOException("Server rejected clinical annotation: " + reply);
        }
    }

// -------------------- SESSION ANALYSIS --------------------

    /**
     * Downloads raw biosignals and clinical notes for a session, converts readings
     * to physical units, and executes automated seizure risk analysis.
     *
     * @param patientId canonical patient identifier
     * @param sessionId telemetry session identifier
     * @return {@link SessionAnalysis} containing samples, report, and notes,
     *         or {@code null} if the session has no recorded samples
     * @throws Exception if communication with the server fails
     */
    public SessionAnalysis analyzeSession(String patientId, String sessionId)
            throws Exception {

        List<SignalProcessor.ProcessedSample> samples = new ArrayList<>();

        List<String> signalRows = sendNetworkQuery(
                "GET_SIGNALS;" + sessionId, "END_SIGNALS");

        for (String row : signalRows) {
            String[] parts = row.split(";");

            if (parts.length >= 6) {
                long elapsedMs = Long.parseLong(parts[1]);
                int accXRaw = Integer.parseInt(parts[2]);
                int accYRaw = Integer.parseInt(parts[3]);
                int accZRaw = Integer.parseInt(parts[4]);
                int ecgRaw = Integer.parseInt(parts[5]);

                double ax = SignalProcessor.rawToAccG(accXRaw);
                double ay = SignalProcessor.rawToAccG(accYRaw);
                double az = SignalProcessor.rawToAccG(accZRaw);

                double svm = SignalProcessor.computeSvm(ax, ay, az);
                double ecgMv = SignalProcessor.rawToEcgMv(ecgRaw);

                samples.add(new SignalProcessor.ProcessedSample(
                        elapsedMs, ax, ay, az, svm, ecgMv));
            }
        }

        if (samples.isEmpty()) {
            return null;
        }

        List<String> clinicalNotes = new ArrayList<>();

        List<String> noteRows = sendNetworkQuery(
                "GET_CLINICAL_NOTES;" + sessionId,
                "END_CLINICAL_NOTES");

        for (String row : noteRows) {
            String[] parts = row.split(";", 3);

            if (parts.length >= 3) {
                clinicalNotes.add("[" + parts[1] + "] " + parts[2]);
            }
        }

        SignalProcessor.SeizureReport report =
                SignalProcessor.analyzeSession(samples);

        return new SessionAnalysis(
                patientId, sessionId, samples, report, clinicalNotes);
    }

    // -------------------- EXPORTACIÓN DEL INFORME PDF --------------------
    /**
     * Exports a formatted clinical telemetry report to a standalone PDF file.
     * Automatically appends the {@code .pdf} extension if not already present.
     *
     * @param file       destination file chosen by the user
     * @param patientId  canonical patient identifier
     * @param riskStatus classified seizure risk level
     * @param reportText full clinical report body
     * @throws IllegalArgumentException if {@code file} is {@code null} or {@code reportText} is empty
     * @throws Exception                if writing the PDF file fails
     */
    public void exportClinicalReport(File file, String patientId,
                                     String riskStatus, String reportText)
            throws Exception {

        if (file == null || reportText == null || reportText.isEmpty()) {
            throw new IllegalArgumentException("No hay informe para exportar.");
        }

        File outputFile = file;

        if (!outputFile.getName().toLowerCase(Locale.ROOT).endsWith(".pdf")) {
            outputFile = new File(outputFile.getAbsolutePath() + ".pdf");
        }

        List<String> lines = new ArrayList<>();

        lines.add("NEUROMONITOR - CLINICAL EPILEPSY TELEMETRY REPORT");
        lines.add("===============================================================");
        lines.add("Report Date:    " +
                LocalDateTime.now().format(DATE_FORMATTER));
        lines.add("Patient:        " + patientId);
        lines.add("Classification: " + riskStatus);
        lines.add("---------------------------------------------------------------");

        for (String line : reportText.split("\n")) {
            lines.add(line);
        }

        lines.add("---------------------------------------------------------------");
        lines.add("Authorized by Attending Neurologist: __________________________");
        lines.add("Status: Approved for Electronic Health Record (EHR) archive.");

        writeSimplePdf(outputFile, lines);
    }
    /**
     * Generates a minimal single-page PDF 1.4 document directly without external PDF libraries.
     *
     * @param file  destination PDF file
     * @param lines text lines to render sequentially on the page
     * @throws Exception if an I/O error occurs while writing the file
     */
    private void writeSimplePdf(File file, List<String> lines)
            throws Exception {

        StringBuilder contentStream = new StringBuilder();

        contentStream.append("BT\n");
        contentStream.append("/F1 11 Tf\n");
        contentStream.append("50 780 Td\n");
        contentStream.append("16 TL\n");

        for (int i = 0; i < lines.size(); i++) {
            String safeLine = lines.get(i)
                    .replace("\\", "\\\\")
                    .replace("(", "\\(")
                    .replace(")", "\\)");

            if (i == 0) {
                contentStream.append("/F2 13 Tf\n");
                contentStream.append("(").append(safeLine).append(") Tj\n");
                contentStream.append("/F1 10 Tf\n");
            } else {
                contentStream.append("T* (")
                        .append(safeLine).append(") Tj\n");
            }
        }

        contentStream.append("ET\n");

        byte[] streamBytes =
                contentStream.toString().getBytes("ISO-8859-1");

        try (FileOutputStream out = new FileOutputStream(file)) {
            List<Integer> offsets = new ArrayList<>();
            ByteArrayOutputStream buffer = new ByteArrayOutputStream();

            writePdfString(buffer, "%PDF-1.4\n");

            offsets.add(buffer.size());
            writePdfString(buffer,
                    "1 0 obj\n<< /Type /Catalog /Pages 2 0 R >>\nendobj\n");

            offsets.add(buffer.size());
            writePdfString(buffer,
                    "2 0 obj\n<< /Type /Pages /Kids [3 0 R] /Count 1 >>\nendobj\n");

            offsets.add(buffer.size());
            writePdfString(buffer,
                    "3 0 obj\n<< /Type /Page /Parent 2 0 R "
                            + "/MediaBox [0 0 595 842] "
                            + "/Resources << /Font << /F1 4 0 R /F2 5 0 R >> >> "
                            + "/Contents 6 0 R >>\nendobj\n");

            offsets.add(buffer.size());
            writePdfString(buffer,
                    "4 0 obj\n<< /Type /Font /Subtype /Type1 "
                            + "/BaseFont /Courier >>\nendobj\n");

            offsets.add(buffer.size());
            writePdfString(buffer,
                    "5 0 obj\n<< /Type /Font /Subtype /Type1 "
                            + "/BaseFont /Helvetica-Bold >>\nendobj\n");

            offsets.add(buffer.size());
            writePdfString(buffer,
                    "6 0 obj\n<< /Length " + streamBytes.length
                            + " >>\nstream\n");

            buffer.write(streamBytes);
            writePdfString(buffer, "endstream\nendobj\n");

            int xrefOffset = buffer.size();

            writePdfString(buffer,
                    "xref\n0 " + (offsets.size() + 1) + "\n");
            writePdfString(buffer, "0000000000 65535 f \n");

            for (int offset : offsets) {
                writePdfString(buffer,
                        String.format("%010d 00000 n \n", offset));
            }

            writePdfString(buffer,
                    "trailer\n<< /Size " + (offsets.size() + 1)
                            + " /Root 1 0 R >>\n");

            writePdfString(buffer,
                    "startxref\n" + xrefOffset + "\n%%EOF");

            out.write(buffer.toByteArray());
        }
    }
    /**
     * Writes an ISO-8859-1 encoded string into the PDF byte buffer.
     *
     * @param buffer target byte stream
     * @param value  string to encode and append
     * @throws Exception if encoding or writing fails
     */
    private void writePdfString(ByteArrayOutputStream buffer, String value)
            throws Exception {
        buffer.write(value.getBytes("ISO-8859-1"));
    }
}
