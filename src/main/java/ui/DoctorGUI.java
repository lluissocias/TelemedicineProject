package ui;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.border.LineBorder;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;
import javax.swing.table.JTableHeader;
import java.awt.*;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.List;
import processing.SignalProcessor;
import server.DatabaseManager;

public class DoctorGUI extends JFrame {

    // Medical application color palette
    private static final Color PRIMARY_BLUE = new Color(25, 75, 145);
    private static final Color ACCENT_BLUE = new Color(37, 99, 235);
    private static final Color BG_LIGHT = new Color(243, 246, 251);
    private static final Color CARD_WHITE = Color.WHITE;
    private static final Color BORDER_GRAY = new Color(215, 222, 232);
    private static final Color ROW_ALT = new Color(248, 250, 252);

    private JTextField patientIdField;
    private JButton loadDataButton;
    private JLabel statusLabel;

    // Table models
    private DefaultTableModel journalTableModel;
    private JTable journalTable;

    private DefaultTableModel sessionsTableModel;
    private JTable sessionsTable;

    // Clinical report and chart display
    private JTextArea reportTextArea;
    private JButton analyzeSessionButton;
    private SignalChartPanel chartPanel;

    public DoctorGUI() {
        super("NeuroMonitor - Clinical Epilepsy Dashboard");
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);

        // Adapt window size automatically to 85% of the current screen resolution
        Dimension screenSize = Toolkit.getDefaultToolkit().getScreenSize();
        int width = Math.max(900, (int) (screenSize.width * 0.85));
        int height = Math.max(650, (int) (screenSize.height * 0.85));
        setSize(width, height);
        setMinimumSize(new Dimension(880, 620));
        setLocationRelativeTo(null);

        initComponents();
    }

    private void initComponents() {
        JPanel rootPanel = new JPanel(new BorderLayout(0, 0));
        rootPanel.setBackground(BG_LIGHT);

        // 1. Application header
        JPanel headerPanel = new JPanel(new BorderLayout());
        headerPanel.setBackground(PRIMARY_BLUE);
        headerPanel.setBorder(new EmptyBorder(14, 20, 14, 20));

        JLabel titleLabel = new JLabel("NeuroMonitor  |  Doctor Clinical Dashboard");
        titleLabel.setForeground(Color.WHITE);
        titleLabel.setFont(new Font("SansSerif", Font.BOLD, 19));

        JLabel subtitleLabel = new JLabel("Remote Epilepsy Telemonitoring & Seizure Detection System");
        subtitleLabel.setForeground(new Color(200, 220, 255));
        subtitleLabel.setFont(new Font("SansSerif", Font.PLAIN, 12));

        JPanel titleBox = new JPanel(new GridLayout(2, 1, 0, 2));
        titleBox.setOpaque(false);
        titleBox.add(titleLabel);
        titleBox.add(subtitleLabel);
        headerPanel.add(titleBox, BorderLayout.WEST);

        rootPanel.add(headerPanel, BorderLayout.NORTH);

        // Central container with responsive margins
        JPanel contentPanel = new JPanel(new BorderLayout(12, 12));
        contentPanel.setBackground(BG_LIGHT);
        contentPanel.setBorder(new EmptyBorder(12, 16, 14, 16));

        // 2. Patient search bar card
        JPanel topCard = createCardPanel(new BorderLayout(10, 0));
        topCard.setBorder(BorderFactory.createCompoundBorder(
                new LineBorder(BORDER_GRAY, 1, true),
                new EmptyBorder(10, 14, 10, 14)
        ));

        JPanel searchLeft = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 0));
        searchLeft.setOpaque(false);

        JLabel idLbl = new JLabel("Patient ID:");
        idLbl.setFont(new Font("SansSerif", Font.BOLD, 13));
        searchLeft.add(idLbl);

        patientIdField = new JTextField("PATIENT_01", 14);
        patientIdField.setFont(new Font("SansSerif", Font.PLAIN, 13));
        patientIdField.setPreferredSize(new Dimension(150, 32));
        searchLeft.add(patientIdField);

        loadDataButton = createStyledButton("Load Patient Records", ACCENT_BLUE);
        loadDataButton.addActionListener(e -> loadPatientData());
        searchLeft.add(loadDataButton);

        statusLabel = new JLabel("Ready");
        statusLabel.setFont(new Font("SansSerif", Font.ITALIC, 12));
        statusLabel.setForeground(new Color(90, 105, 125));

        topCard.add(searchLeft, BorderLayout.WEST);
        topCard.add(statusLabel, BorderLayout.EAST);
        contentPanel.add(topCard, BorderLayout.NORTH);

        // 3. Central split: tables on top (58%), analysis & waveform panel at bottom (42%)
        JSplitPane mainVerticalSplit = new JSplitPane(JSplitPane.VERTICAL_SPLIT);
        mainVerticalSplit.setResizeWeight(0.58);
        mainVerticalSplit.setBorder(null);
        mainVerticalSplit.setOpaque(false);

        // Upper split: clinical journal and telemetry sessions tables
        JSplitPane tablesSplitPane = new JSplitPane(JSplitPane.VERTICAL_SPLIT);
        tablesSplitPane.setResizeWeight(0.50);
        tablesSplitPane.setBorder(null);
        tablesSplitPane.setOpaque(false);

        // Clinical journal table
        JPanel journalsCard = createSectionCard("Patient Daily Symptoms & Clinical Journal");
        String[] journalCols = {"ID", "Date", "Aura", "Sleep (h)", "Stress (1-5)", "Clinical Notes"};
        journalTableModel = new DefaultTableModel(journalCols, 0) {
            @Override
            public boolean isCellEditable(int row, int column) {
                return false;
            }
        };
        journalTable = new JTable(journalTableModel);
        styleTable(journalTable, true);
        journalsCard.add(new JScrollPane(journalTable), BorderLayout.CENTER);
        tablesSplitPane.setTopComponent(journalsCard);

        // Telemetry sessions table
        JPanel sessionsCard = createSectionCard("Recorded Telemetry Sessions (ECG + Triaxial ACC)");
        String[] sessionCols = {"Session ID", "Start Time", "End Time"};
        sessionsTableModel = new DefaultTableModel(sessionCols, 0) {
            @Override
            public boolean isCellEditable(int row, int column) {
                return false;
            }
        };
        sessionsTable = new JTable(sessionsTableModel);
        styleTable(sessionsTable, false);
        sessionsCard.add(new JScrollPane(sessionsTable), BorderLayout.CENTER);
        tablesSplitPane.setBottomComponent(sessionsCard);

        mainVerticalSplit.setTopComponent(tablesSplitPane);

        // 4. Bottom panel: Clinical report and biosignal waveforms
        JPanel bottomCard = createSectionCard("Clinical Analysis & Biosignal Viewer");

        JPanel actionBar = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 2));
        actionBar.setOpaque(false);
        analyzeSessionButton = createStyledButton("Analyze Selected Session", new Color(16, 130, 85));
        analyzeSessionButton.addActionListener(e -> analyzeSelectedSession());
        actionBar.add(analyzeSessionButton);
        bottomCard.add(actionBar, BorderLayout.NORTH);

        // Horizontal split: text report (40%) on the left, ECG/SVM chart (60%) on the right
        JSplitPane analysisSplit = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT);
        analysisSplit.setResizeWeight(0.40);
        analysisSplit.setBorder(null);
        analysisSplit.setOpaque(false);

        reportTextArea = new JTextArea();
        reportTextArea.setEditable(false);
        reportTextArea.setFont(new Font("Monospaced", Font.PLAIN, 12));
        reportTextArea.setBackground(new Color(250, 252, 255));
        reportTextArea.setBorder(new EmptyBorder(8, 8, 8, 8));
        reportTextArea.setText("Select a session above and click 'Analyze Selected Session'\nto inspect ECG/ACC signals and seizure risk indicators.");

        JScrollPane reportScroll = new JScrollPane(reportTextArea);
        reportScroll.setBorder(new LineBorder(BORDER_GRAY, 1));
        analysisSplit.setLeftComponent(reportScroll);

        chartPanel = new SignalChartPanel();
        analysisSplit.setRightComponent(chartPanel);

        bottomCard.add(analysisSplit, BorderLayout.CENTER);
        mainVerticalSplit.setBottomComponent(bottomCard);

        contentPanel.add(mainVerticalSplit, BorderLayout.CENTER);

        rootPanel.add(contentPanel, BorderLayout.CENTER);
        add(rootPanel);
    }

    // --- UI STYLING HELPERS ---

    private JPanel createCardPanel(LayoutManager layout) {
        JPanel panel = new JPanel(layout);
        panel.setBackground(CARD_WHITE);
        return panel;
    }

    private JPanel createSectionCard(String title) {
        JPanel card = new JPanel(new BorderLayout(6, 6));
        card.setBackground(CARD_WHITE);
        card.setBorder(BorderFactory.createCompoundBorder(
                new LineBorder(BORDER_GRAY, 1, true),
                new EmptyBorder(8, 12, 8, 12)
        ));

        JLabel header = new JLabel(title);
        header.setFont(new Font("SansSerif", Font.BOLD, 13));
        header.setForeground(PRIMARY_BLUE);
        card.add(header, BorderLayout.NORTH);
        return card;
    }

    private JButton createStyledButton(String text, Color bgColor) {
        JButton btn = new JButton(text);
        btn.setFont(new Font("SansSerif", Font.BOLD, 13));
        btn.setForeground(Color.WHITE);
        btn.setBackground(bgColor);
        btn.setOpaque(true);
        btn.setBorderPainted(false);
        btn.setFocusPainted(false);
        btn.setCursor(new Cursor(Cursor.HAND_CURSOR));
        // Auto-fit width to button text with clean padding across any OS
        btn.setBorder(new EmptyBorder(7, 18, 7, 18));
        return btn;
    }

    private void styleTable(JTable table, boolean highlightAura) {
        table.setRowHeight(26);
        table.setFont(new Font("SansSerif", Font.PLAIN, 13));
        table.setSelectionBackground(new Color(219, 234, 254));
        table.setSelectionForeground(Color.BLACK);
        table.setGridColor(new Color(230, 235, 242));
        table.setShowVerticalLines(false);
        table.setFillsViewportHeight(true);

        JTableHeader header = table.getTableHeader();
        header.setFont(new Font("SansSerif", Font.BOLD, 12));
        header.setBackground(new Color(235, 241, 250));
        header.setForeground(PRIMARY_BLUE);
        header.setPreferredSize(new Dimension(0, 28));

        table.setDefaultRenderer(Object.class, new DefaultTableCellRenderer() {
            @Override
            public Component getTableCellRendererComponent(JTable tbl, Object val, boolean isSelected,
                                                           boolean hasFocus, int row, int col) {
                Component c = super.getTableCellRendererComponent(tbl, val, isSelected, hasFocus, row, col);
                if (!isSelected) {
                    c.setBackground(row % 2 == 0 ? Color.WHITE : ROW_ALT);
                    c.setForeground(Color.DARK_GRAY);
                }
                // Highlight "YES" in the Aura column with clinical red
                if (highlightAura && col == 2 && "YES".equals(val)) {
                    c.setForeground(new Color(185, 28, 28));
                    c.setFont(c.getFont().deriveFont(Font.BOLD));
                }
                setBorder(new EmptyBorder(0, 8, 0, 8));
                return c;
            }
        });
    }

    // --- DATABASE AND ANALYSIS LOGIC ---

    private void loadPatientData() {
        String patientId = patientIdField.getText().trim();
        if (patientId.isEmpty()) {
            JOptionPane.showMessageDialog(this, "Please enter a valid Patient ID.", "Input Error", JOptionPane.WARNING_MESSAGE);
            return;
        }

        journalTableModel.setRowCount(0);
        sessionsTableModel.setRowCount(0);
        chartPanel.clearData();
        reportTextArea.setText("Data loaded for " + patientId + ".\nSelect a session above and click 'Analyze Selected Session'.");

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

        statusLabel.setText("Loaded " + journalTableModel.getRowCount() + " journals, "
                + sessionsTableModel.getRowCount() + " sessions for " + patientId);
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
                chartPanel.clearData();
                reportTextArea.setText("Session ID: " + sessionId + "\nNo biosignal records found for this session.");
                return;
            }

            SignalProcessor.SeizureReport report = SignalProcessor.analyzeSession(samples);
            reportTextArea.setText("Session: " + sessionId + "\n\n" + report.toString());
            chartPanel.setSamples(samples);

        } catch (Exception e) {
            JOptionPane.showMessageDialog(this, "Error analyzing session data: " + e.getMessage(), "Analysis Error", JOptionPane.ERROR_MESSAGE);
        }
    }

    // --- CUSTOM CHART PANEL FOR ECG AND ACCELEROMETER WAVEFORMS ---
    private static class SignalChartPanel extends JPanel {
        private List<SignalProcessor.ProcessedSample> samples = new ArrayList<>();

        public SignalChartPanel() {
            setBackground(Color.WHITE);
            setBorder(new LineBorder(BORDER_GRAY, 1));
        }

        public void setSamples(List<SignalProcessor.ProcessedSample> samples) {
            this.samples = samples;
            repaint();
        }

        public void clearData() {
            this.samples = new ArrayList<>();
            repaint();
        }

        @Override
        protected void paintComponent(Graphics g) {
            super.paintComponent(g);
            Graphics2D g2 = (Graphics2D) g;
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

            int w = getWidth();
            int h = getHeight();

            if (samples == null || samples.size() < 2) {
                g2.setColor(Color.GRAY);
                g2.setFont(new Font("SansSerif", Font.ITALIC, 12));
                String placeholder = "Select a session and click Analyze to plot ECG & Movement";
                FontMetrics fm = g2.getFontMetrics();
                int textX = Math.max(12, (w - fm.stringWidth(placeholder)) / 2);
                g2.drawString(placeholder, textX, h / 2);
                return;
            }

            int midY = h / 2;
            // Central horizontal divider
            g2.setColor(new Color(225, 230, 238));
            g2.drawLine(10, midY, w - 10, midY);

            // Waveform labels
            g2.setFont(new Font("SansSerif", Font.BOLD, 11));
            g2.setColor(new Color(210, 35, 45));
            g2.drawString("ECG Signal (mV)", 14, 18);

            g2.setColor(new Color(30, 90, 200));
            g2.drawString("Accelerometer Magnitude SVM (g)", 14, midY + 18);

            // Find min and max values to auto-scale waveforms inside the panel
            double minEcg = Double.MAX_VALUE, maxEcg = -Double.MAX_VALUE;
            double minSvm = Double.MAX_VALUE, maxSvm = -Double.MAX_VALUE;

            // Display up to the last 600 samples (6 seconds) to keep the trace readable
            int startIdx = Math.max(0, samples.size() - 600);
            List<SignalProcessor.ProcessedSample> visible = samples.subList(startIdx, samples.size());

            for (SignalProcessor.ProcessedSample s : visible) {
                if (s.ecgMv < minEcg) minEcg = s.ecgMv;
                if (s.ecgMv > maxEcg) maxEcg = s.ecgMv;
                if (s.svm < minSvm) minSvm = s.svm;
                if (s.svm > maxSvm) maxSvm = s.svm;
            }
            if (maxEcg - minEcg < 0.01) { maxEcg += 0.5; minEcg -= 0.5; }
            if (maxSvm - minSvm < 0.01) { maxSvm += 0.5; minSvm -= 0.5; }

            int padX = 14;
            int plotW = w - 2 * padX;
            int topH = midY - 30;
            int botH = (h - midY) - 30;

            g2.setStroke(new BasicStroke(1.6f));

            for (int i = 0; i < visible.size() - 1; i++) {
                int x1 = padX + (int) ((double) i / (visible.size() - 1) * plotW);
                int x2 = padX + (int) ((double) (i + 1) / (visible.size() - 1) * plotW);

                // Plot ECG waveform (upper half)
                double normEcg1 = (visible.get(i).ecgMv - minEcg) / (maxEcg - minEcg);
                double normEcg2 = (visible.get(i + 1).ecgMv - minEcg) / (maxEcg - minEcg);
                int yEcg1 = (midY - 8) - (int) (normEcg1 * topH);
                int yEcg2 = (midY - 8) - (int) (normEcg2 * topH);
                g2.setColor(new Color(215, 40, 50));
                g2.drawLine(x1, yEcg1, x2, yEcg2);

                // Plot SVM magnitude waveform (lower half)
                double normSvm1 = (visible.get(i).svm - minSvm) / (maxSvm - minSvm);
                double normSvm2 = (visible.get(i + 1).svm - minSvm) / (maxSvm - minSvm);
                int ySvm1 = (h - 8) - (int) (normSvm1 * botH);
                int ySvm2 = (h - 8) - (int) (normSvm2 * botH);
                g2.setColor(new Color(37, 99, 235));
                g2.drawLine(x1, ySvm1, x2, ySvm2);
            }
        }
    }

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> {
            DoctorGUI doctorGUI = new DoctorGUI();
            doctorGUI.setVisible(true);
            doctorGUI.loadPatientData();
        });
    }
}