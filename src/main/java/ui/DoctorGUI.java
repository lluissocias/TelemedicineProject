package ui;

import javax.swing.*;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.List;
import processing.SignalProcessor;
import server.DatabaseManager;

public class DoctorGUI extends JFrame {

    private JTextField patientIdField;
    private JButton loadDataButton;

    // Table Models
    private DefaultTableModel journalTableModel;
    private JTable journalTable;

    private DefaultTableModel sessionsTableModel;
    private JTable sessionsTable;

    // Clinical Report Display Area
    private JTextArea reportTextArea;
    private JButton analyzeSessionButton;

    public DoctorGUI() {
        super("Epilepsy Telemonitoring System - Doctor Dashboard");
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        setSize(950, 750);
        setLocationRelativeTo(null);

        initComponents();
    }

    private void initComponents() {
        JPanel mainPanel = new JPanel(new BorderLayout(10, 10));
        mainPanel.setBorder(BorderFactory.createEmptyBorder(12, 12, 12, 12));

        // 1. Top Panel: Patient Selector
        JPanel topPanel = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 5));
        topPanel.setBorder(BorderFactory.createTitledBorder("Patient Selection"));

        topPanel.add(new JLabel("Select Patient ID:"));
        patientIdField = new JTextField("PATIENT_01", 12);
        topPanel.add(patientIdField);

        loadDataButton = new JButton("Load Patient Data");
        loadDataButton.addActionListener(e -> loadPatientData());
        topPanel.add(loadDataButton);

        mainPanel.add(topPanel, BorderLayout.NORTH);

        // 2. Center Panel: Split Pane for Clinical Diary and Recording Sessions
        JSplitPane tablesSplitPane = new JSplitPane(JSplitPane.VERTICAL_SPLIT);
        tablesSplitPane.setResizeWeight(0.5);

        // Upper: Journals Table
        JPanel journalsPanel = new JPanel(new BorderLayout());
        journalsPanel.setBorder(BorderFactory.createTitledBorder("Patient Daily Symptoms & Clinical Journal"));
        String[] journalCols = {"ID", "Date", "Aura", "Sleep (h)", "Stress (1-5)", "Notes"};
        journalTableModel = new DefaultTableModel(journalCols, 0) {
            @Override
            public boolean isCellEditable(int row, int column) {
                return false;
            }
        };
        journalTable = new JTable(journalTableModel);
        journalsPanel.add(new JScrollPane(journalTable), BorderLayout.CENTER);
        tablesSplitPane.setTopComponent(journalsPanel);

        // Lower: Sessions Table
        JPanel sessionsPanel = new JPanel(new BorderLayout());
        sessionsPanel.setBorder(BorderFactory.createTitledBorder("Recorded Telemetry Sessions (ECG + Triaxial ACC)"));
        String[] sessionCols = {"Session ID", "Start Time", "End Time"};
        sessionsTableModel = new DefaultTableModel(sessionCols, 0) {
            @Override
            public boolean isCellEditable(int row, int column) {
                return false;
            }
        };
        sessionsTable = new JTable(sessionsTableModel);
        sessionsPanel.add(new JScrollPane(sessionsTable), BorderLayout.CENTER);
        tablesSplitPane.setBottomComponent(sessionsPanel);

        // 3. Bottom Panel: Analysis Engine Trigger & Clinical Report Display
        JPanel bottomPanel = new JPanel(new BorderLayout(8, 8));
        bottomPanel.setBorder(BorderFactory.createTitledBorder("Clinical Analysis & Seizure Detection Engine"));

        JPanel analysisControls = new JPanel(new FlowLayout(FlowLayout.LEFT));
        analyzeSessionButton = new JButton("Analyze Selected Session");
        analyzeSessionButton.addActionListener(e -> analyzeSelectedSession());
        analysisControls.add(analyzeSessionButton);

        reportTextArea = new JTextArea(8, 60);
        reportTextArea.setEditable(false);
        reportTextArea.setFont(new Font("Monospaced", Font.PLAIN, 13));
        reportTextArea.setText("Select a recording session from the table above and click 'Analyze Selected Session'.");

        bottomPanel.add(analysisControls, BorderLayout.NORTH);
        bottomPanel.add(new JScrollPane(reportTextArea), BorderLayout.CENTER);

        // Main assembly
        mainPanel.add(tablesSplitPane, BorderLayout.CENTER);
        mainPanel.add(bottomPanel, BorderLayout.SOUTH);

        add(mainPanel);
    }

    private void loadPatientData() {
        String patientId = patientIdField.getText().trim();
        if (patientId.isEmpty()) {
            JOptionPane.showMessageDialog(this, "Please enter a valid Patient ID.", "Input Error", JOptionPane.WARNING_MESSAGE);
            return;
        }

        // Clear existing rows
        journalTableModel.setRowCount(0);
        sessionsTableModel.setRowCount(0);
        reportTextArea.setText("Data refreshed. Select a session above and click 'Analyze Selected Session'.");

        // 1. Fetch Journals from SQLite
        String journalQuery = "SELECT id, entry_date, aura, sleep_hours, stress_level, notes "
                + "FROM journals WHERE patient_id = ? ORDER BY id DESC";

        try (Connection conn = DatabaseManager.connect();
             PreparedStatement pstmt = conn.prepareStatement(journalQuery)) {

            pstmt.setString(1, patientId);
            try (ResultSet rs = pstmt.executeQuery()) {
                while (rs.next()) {
                    int id = rs.getInt("id");
                    String date = rs.getString("entry_date");
                    boolean aura = rs.getInt("aura") == 1;
                    double sleep = rs.getDouble("sleep_hours");
                    int stress = rs.getInt("stress_level");
                    String notes = rs.getString("notes");

                    journalTableModel.addRow(new Object[]{id, date, aura ? "YES" : "NO", sleep, stress, notes});
                }
            }

        } catch (Exception e) {
            JOptionPane.showMessageDialog(this, "Failed to load journals: " + e.getMessage(), "Database Error", JOptionPane.ERROR_MESSAGE);
        }

        // 2. Fetch Sessions from SQLite
        String sessionQuery = "SELECT session_id, start_time, end_time "
                + "FROM sessions WHERE patient_id = ? ORDER BY start_time DESC";

        try (Connection conn = DatabaseManager.connect();
             PreparedStatement pstmt = conn.prepareStatement(sessionQuery)) {

            pstmt.setString(1, patientId);
            try (ResultSet rs = pstmt.executeQuery()) {
                while (rs.next()) {
                    String sessionId = rs.getString("session_id");
                    String start = rs.getString("start_time");
                    String end = rs.getString("end_time");
                    if (end == null || end.isEmpty()) {
                        end = "In Progress / Interrupted";
                    }

                    sessionsTableModel.addRow(new Object[]{sessionId, start, end});
                }
            }

        } catch (Exception e) {
            JOptionPane.showMessageDialog(this, "Failed to load sessions: " + e.getMessage(), "Database Error", JOptionPane.ERROR_MESSAGE);
        }
    }

    private void analyzeSelectedSession() {
        int selectedRow = sessionsTable.getSelectedRow();
        if (selectedRow == -1) {
            JOptionPane.showMessageDialog(this, "Please highlight a session in the table first.", "Selection Needed", JOptionPane.INFORMATION_MESSAGE);
            return;
        }

        String sessionId = (String) sessionsTableModel.getValueAt(selectedRow, 0);

        String query = "SELECT elapsed_ms, acc_x, acc_y, acc_z, ecg_raw "
                + "FROM biosignals WHERE session_id = ? ORDER BY id ASC";

        List<SignalProcessor.ProcessedSample> samples = new ArrayList<>();

        try (Connection conn = DatabaseManager.connect();
             PreparedStatement pstmt = conn.prepareStatement(query)) {

            pstmt.setString(1, sessionId);

            try (ResultSet rs = pstmt.executeQuery()) {
                while (rs.next()) {
                    long elapsedMs = rs.getLong("elapsed_ms");
                    int accXRaw = rs.getInt("acc_x");
                    int accYRaw = rs.getInt("acc_y");
                    int accZRaw = rs.getInt("acc_z");
                    int ecgRaw = rs.getInt("ecg_raw");

                    double ax = SignalProcessor.rawToAccG(accXRaw);
                    double ay = SignalProcessor.rawToAccG(accYRaw);
                    double az = SignalProcessor.rawToAccG(accZRaw);
                    double svm = SignalProcessor.computeSvm(ax, ay, az);
                    double ecgMv = SignalProcessor.rawToEcgMv(ecgRaw);

                    samples.add(new SignalProcessor.ProcessedSample(elapsedMs, ax, ay, az, svm, ecgMv));
                }
            }

            if (samples.isEmpty()) {
                reportTextArea.setText("Session ID: " + sessionId + "\nNo biosignal records found for this session.");
                return;
            }

            // Execute clinical detection engine
            SignalProcessor.SeizureReport report = SignalProcessor.analyzeSession(samples);
            reportTextArea.setText("Active Analysis for Session: " + sessionId + "\n\n" + report.toString());

        } catch (Exception e) {
            JOptionPane.showMessageDialog(this, "Error analyzing session data: " + e.getMessage(), "Analysis Error", JOptionPane.ERROR_MESSAGE);
        }
    }

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> {
            DoctorGUI doctorGUI = new DoctorGUI();
            doctorGUI.setVisible(true);
            doctorGUI.loadPatientData(); // Automatically load default patient on open
        });
    }
}