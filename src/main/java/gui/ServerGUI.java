package gui;

import server.ConfigLoader;
import server.HospitalServer;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.border.LineBorder;
import javax.swing.text.BadLocationException;
import javax.swing.text.Style;
import javax.swing.text.StyleConstants;
import javax.swing.text.StyledDocument;
import java.awt.*;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;

/**
 * Swing-based control panel for the NeuroMonitor Hospital Telemedicine Server.
 * <p>
 * Requires administrator password authentication (verified against the SHA-256
 * hash in {@code config.properties}) before granting access to the Run/Shutdown
 * controls and live server logs.
 */
public class ServerGUI extends JFrame implements HospitalServer.ServerEventListener {

    // ---------------- COLORS ----------------

    private static final Color PRIMARY_TEAL = new Color(14, 116, 144);
    private static final Color ACCENT_SKY = new Color(2, 132, 199);
    private static final Color SUCCESS_GREEN = new Color(16, 130, 85);
    private static final Color DANGER_RED = new Color(200, 45, 50);
    private static final Color NEUTRAL_GRAY = new Color(100, 115, 135);
    private static final Color BG_LIGHT = new Color(240, 249, 255);
    private static final Color CARD_WHITE = Color.WHITE;
    private static final Color BORDER_SKY = new Color(186, 230, 253);
    private static final Color CONSOLE_BG = new Color(15, 23, 42);
    private static final Color CONSOLE_TEXT = new Color(226, 232, 240);
    private static final Color CONSOLE_ERR = new Color(248, 113, 113);
    private static final Color CONSOLE_TIME = new Color(148, 163, 184);

    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("HH:mm:ss");

    // ---------------- NAVIGATION ----------------

    private final CardLayout cardLayout = new CardLayout();
    private final JPanel mainContainer = new JPanel(cardLayout);

    private static final String CARD_LOGIN = "LOGIN";
    private static final String CARD_CONTROL = "CONTROL";

    // ---------------- LOGIN COMPONENTS ----------------

    private JPasswordField passwordField;
    private JLabel loginFeedbackLabel;

    // ---------------- CONTROL PANEL COMPONENTS ----------------

    private JLabel statusBadgeLabel;
    private JLabel activeClientsValueLabel;
    private JButton runButton;
    private JButton shutdownButton;
    private JTextPane logTextPane;
    private StyledDocument logDoc;
    private Style timeStyle;
    private Style normalStyle;
    private Style errorStyle;

    // ---------------- CONSTRUCTOR ----------------

    public ServerGUI() {
        super("NeuroMonitor - Hospital Telemedicine Server");

        setDefaultCloseOperation(JFrame.DO_NOTHING_ON_CLOSE);
        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                handleWindowClose();
            }
        });

        mainContainer.add(buildLoginScreen(), CARD_LOGIN);
        mainContainer.add(buildControlScreen(), CARD_CONTROL);
        add(mainContainer);

        cardLayout.show(mainContainer, CARD_LOGIN);

        setSize(740, 560);
        setMinimumSize(new Dimension(620, 460));
        setLocationRelativeTo(null);

        HospitalServer.setEventListener(this);

        SwingUtilities.invokeLater(() -> passwordField.requestFocusInWindow());
    }

    // ---------------- LOGIN SCREEN ----------------

    private JPanel buildLoginScreen() {
        JPanel loginRoot = new JPanel(new BorderLayout());
        loginRoot.setBackground(BG_LIGHT);

        loginRoot.add(createHeader("Administrator Access Authentication", false), BorderLayout.NORTH);

        JPanel centerWrapper = new JPanel(new GridBagLayout());
        centerWrapper.setBackground(BG_LIGHT);

        JPanel loginCard = new JPanel();
        loginCard.setLayout(new BoxLayout(loginCard, BoxLayout.Y_AXIS));
        loginCard.setBackground(CARD_WHITE);
        loginCard.setBorder(BorderFactory.createCompoundBorder(
                new LineBorder(BORDER_SKY, 1, true),
                new EmptyBorder(28, 32, 28, 32)
        ));

        JLabel cardTitle = new JLabel("Server Administrator Login");
        cardTitle.setFont(new Font("SansSerif", Font.BOLD, 17));
        cardTitle.setForeground(PRIMARY_TEAL);
        cardTitle.setAlignmentX(Component.LEFT_ALIGNMENT);

        JLabel instructionLbl = new JLabel(
                "<html>Enter the administrator password said in the server <b>manual</b><br>" +
                        "to unlock the Hospital Server control panel:</html>"
        );
        instructionLbl.setFont(new Font("SansSerif", Font.PLAIN, 13));
        instructionLbl.setForeground(new Color(71, 85, 105));
        instructionLbl.setAlignmentX(Component.LEFT_ALIGNMENT);

        passwordField = new JPasswordField(18);
        passwordField.setFont(new Font("SansSerif", Font.PLAIN, 15));
        passwordField.setMaximumSize(new Dimension(Integer.MAX_VALUE, 36));
        passwordField.setAlignmentX(Component.LEFT_ALIGNMENT);
        passwordField.addActionListener(e -> handleLoginSubmit());

        loginFeedbackLabel = new JLabel(" ");
        loginFeedbackLabel.setFont(new Font("SansSerif", Font.BOLD, 12));
        loginFeedbackLabel.setForeground(DANGER_RED);
        loginFeedbackLabel.setAlignmentX(Component.LEFT_ALIGNMENT);

        JPanel buttonRow = new JPanel(new FlowLayout(FlowLayout.RIGHT, 10, 0));
        buttonRow.setOpaque(false);
        buttonRow.setAlignmentX(Component.LEFT_ALIGNMENT);

        JButton exitBtn = createStyledButton("Exit", NEUTRAL_GRAY);
        exitBtn.addActionListener(e -> handleWindowClose());

        JButton accessBtn = createStyledButton("Access Server", ACCENT_SKY);
        accessBtn.addActionListener(e -> handleLoginSubmit());

        buttonRow.add(exitBtn);
        buttonRow.add(accessBtn);

        loginCard.add(cardTitle);
        loginCard.add(Box.createVerticalStrut(10));
        loginCard.add(instructionLbl);
        loginCard.add(Box.createVerticalStrut(16));
        loginCard.add(passwordField);
        loginCard.add(Box.createVerticalStrut(8));
        loginCard.add(loginFeedbackLabel);
        loginCard.add(Box.createVerticalStrut(14));
        loginCard.add(buttonRow);

        centerWrapper.add(loginCard);
        loginRoot.add(centerWrapper, BorderLayout.CENTER);

        return loginRoot;
    }

    private void handleLoginSubmit() {
        String expectedHash = ConfigLoader.getAdminPasswordHash();
        if (expectedHash.isEmpty()) {
            loginFeedbackLabel.setText("No admin.password.hash found in config.properties.");
            return;
        }

        char[] pwdChars = passwordField.getPassword();
        String entered = new String(pwdChars).trim();
        java.util.Arrays.fill(pwdChars, ' ');

        if (entered.isEmpty()) {
            loginFeedbackLabel.setText("Please enter the administrator password.");
            passwordField.requestFocusInWindow();
            return;
        }

        String inputHash = ConfigLoader.sha256(entered);
        if (!expectedHash.equalsIgnoreCase(inputHash)) {
            loginFeedbackLabel.setText("Incorrect password. Please try again.");
            passwordField.setText("");
            passwordField.requestFocusInWindow();
            return;
        }

        loginFeedbackLabel.setText(" ");
        passwordField.setText("");
        cardLayout.show(mainContainer, CARD_CONTROL);
    }

    // ---------------- CONTROL PANEL SCREEN ----------------

    private JPanel buildControlScreen() {
        JPanel root = new JPanel(new BorderLayout());
        root.setBackground(BG_LIGHT);

        root.add(createHeader("Central Telemedicine TCP Server Control Panel", true), BorderLayout.NORTH);

        JPanel content = new JPanel(new BorderLayout(0, 12));
        content.setBackground(BG_LIGHT);
        content.setBorder(new EmptyBorder(14, 18, 16, 18));

        content.add(createStatusAndControlsCard(), BorderLayout.NORTH);
        content.add(createLogConsoleCard(), BorderLayout.CENTER);

        root.add(content, BorderLayout.CENTER);
        return root;
    }

    private JPanel createHeader(String subtitle, boolean includeStatusBadge) {
        JPanel headerPanel = new JPanel(new BorderLayout());
        headerPanel.setBackground(PRIMARY_TEAL);
        headerPanel.setBorder(new EmptyBorder(14, 20, 14, 20));

        JLabel logoLabel = new JLabel(createNeuroMonitorLogo(42));
        logoLabel.setBorder(new EmptyBorder(0, 0, 0, 14));

        JLabel titleLabel = new JLabel("NeuroMonitor  |  Hospital Server");
        titleLabel.setForeground(Color.WHITE);
        titleLabel.setFont(new Font("SansSerif", Font.BOLD, 19));

        JLabel subtitleLabel = new JLabel(subtitle);
        subtitleLabel.setForeground(new Color(207, 250, 254));
        subtitleLabel.setFont(new Font("SansSerif", Font.PLAIN, 12));

        JPanel titleBox = new JPanel(new GridLayout(2, 1, 0, 2));
        titleBox.setOpaque(false);
        titleBox.add(titleLabel);
        titleBox.add(subtitleLabel);

        JPanel leftHeader = new JPanel(new BorderLayout());
        leftHeader.setOpaque(false);
        leftHeader.add(logoLabel, BorderLayout.WEST);
        leftHeader.add(titleBox, BorderLayout.CENTER);

        headerPanel.add(leftHeader, BorderLayout.WEST);

        if (includeStatusBadge) {
            statusBadgeLabel = new JLabel("● OFFLINE");
            statusBadgeLabel.setFont(new Font("SansSerif", Font.BOLD, 13));
            statusBadgeLabel.setForeground(new Color(252, 165, 165));
            headerPanel.add(statusBadgeLabel, BorderLayout.EAST);
        }

        return headerPanel;
    }

    private JPanel createStatusAndControlsCard() {
        JPanel card = new JPanel(new BorderLayout(12, 12));
        card.setBackground(CARD_WHITE);
        card.setBorder(BorderFactory.createCompoundBorder(
                new LineBorder(BORDER_SKY, 1, true),
                new EmptyBorder(12, 16, 12, 16)
        ));

        // Metrics row
        JPanel metricsRow = new JPanel(new GridLayout(1, 3, 12, 0));
        metricsRow.setOpaque(false);

        metricsRow.add(createMetricTile("TCP Port", String.valueOf(HospitalServer.getPort()), ACCENT_SKY));
        metricsRow.add(createMetricTile("SQLite Database", ConfigLoader.getDbPath(), PRIMARY_TEAL));

        JPanel clientsTile = new JPanel(new BorderLayout(0, 2));
        clientsTile.setBackground(BG_LIGHT);
        clientsTile.setBorder(BorderFactory.createCompoundBorder(
                new LineBorder(BORDER_SKY, 1, true),
                new EmptyBorder(8, 12, 8, 12)
        ));
        JLabel clientsTitle = new JLabel("Active Clients");
        clientsTitle.setFont(new Font("SansSerif", Font.BOLD, 11));
        clientsTitle.setForeground(NEUTRAL_GRAY);

        activeClientsValueLabel = new JLabel("0");
        activeClientsValueLabel.setFont(new Font("SansSerif", Font.BOLD, 16));
        activeClientsValueLabel.setForeground(SUCCESS_GREEN);

        clientsTile.add(clientsTitle, BorderLayout.NORTH);
        clientsTile.add(activeClientsValueLabel, BorderLayout.CENTER);
        metricsRow.add(clientsTile);

        // Control buttons row (Run & Shutdown)
        JPanel buttonsRow = new JPanel(new FlowLayout(FlowLayout.CENTER, 14, 0));
        buttonsRow.setOpaque(false);

        runButton = createStyledButton("Run", SUCCESS_GREEN);
        runButton.setPreferredSize(new Dimension(140, 36));
        runButton.addActionListener(e -> HospitalServer.startServerAsync());

        shutdownButton = createStyledButton("Shutdown", DANGER_RED);
        shutdownButton.setPreferredSize(new Dimension(140, 36));
        shutdownButton.setEnabled(false);
        shutdownButton.addActionListener(e -> HospitalServer.stopServer());

        buttonsRow.add(runButton);
        buttonsRow.add(shutdownButton);

        card.add(metricsRow, BorderLayout.CENTER);
        card.add(buttonsRow, BorderLayout.SOUTH);

        return card;
    }

    private JPanel createMetricTile(String title, String value, Color valueColor) {
        JPanel tile = new JPanel(new BorderLayout(0, 2));
        tile.setBackground(BG_LIGHT);
        tile.setBorder(BorderFactory.createCompoundBorder(
                new LineBorder(BORDER_SKY, 1, true),
                new EmptyBorder(8, 12, 8, 12)
        ));

        JLabel titleLbl = new JLabel(title);
        titleLbl.setFont(new Font("SansSerif", Font.BOLD, 11));
        titleLbl.setForeground(NEUTRAL_GRAY);

        JLabel valueLbl = new JLabel(value);
        valueLbl.setFont(new Font("SansSerif", Font.BOLD, 15));
        valueLbl.setForeground(valueColor);

        tile.add(titleLbl, BorderLayout.NORTH);
        tile.add(valueLbl, BorderLayout.CENTER);

        return tile;
    }

    private JPanel createLogConsoleCard() {
        JPanel card = new JPanel(new BorderLayout(0, 8));
        card.setBackground(CARD_WHITE);
        card.setBorder(BorderFactory.createCompoundBorder(
                new LineBorder(BORDER_SKY, 1, true),
                new EmptyBorder(10, 14, 12, 14)
        ));

        JLabel header = new JLabel("Live Server Activity Log");
        header.setFont(new Font("SansSerif", Font.BOLD, 14));
        header.setForeground(PRIMARY_TEAL);

        logTextPane = new JTextPane();
        logTextPane.setEditable(false);
        logTextPane.setBackground(CONSOLE_BG);
        logTextPane.setFont(new Font("Monospaced", Font.PLAIN, 12));
        logTextPane.setBorder(new EmptyBorder(8, 10, 8, 10));

        logDoc = logTextPane.getStyledDocument();

        timeStyle = logTextPane.addStyle("Time", null);
        StyleConstants.setForeground(timeStyle, CONSOLE_TIME);

        normalStyle = logTextPane.addStyle("Normal", null);
        StyleConstants.setForeground(normalStyle, CONSOLE_TEXT);

        errorStyle = logTextPane.addStyle("Error", null);
        StyleConstants.setForeground(errorStyle, CONSOLE_ERR);
        StyleConstants.setBold(errorStyle, true);

        JScrollPane scrollPane = new JScrollPane(logTextPane);
        scrollPane.setBorder(new LineBorder(new Color(51, 65, 85), 1));

        card.add(header, BorderLayout.NORTH);
        card.add(scrollPane, BorderLayout.CENTER);

        return card;
    }

    // ---------------- WINDOW CLOSE ----------------

    private void handleWindowClose() {
        if (HospitalServer.isRunning()) {
            HospitalServer.stopServer();
            Timer exitTimer = new Timer(400, e -> {
                dispose();
                System.exit(0);
            });
            exitTimer.setRepeats(false);
            exitTimer.start();
        } else {
            dispose();
            System.exit(0);
        }
    }

    // ---------------- SERVER EVENT CALLBACKS ----------------

    @Override
    public void onLog(String message, boolean isError) {
        SwingUtilities.invokeLater(() -> {
            String timestamp = "[" + LocalTime.now().format(TIME_FMT) + "] ";
            try {
                logDoc.insertString(logDoc.getLength(), timestamp, timeStyle);
                logDoc.insertString(logDoc.getLength(), message + "\n", isError ? errorStyle : normalStyle);
                logTextPane.setCaretPosition(logDoc.getLength());
            } catch (BadLocationException ignored) {}
        });
    }

    @Override
    public void onClientCountChanged(int activeClients) {
        SwingUtilities.invokeLater(() ->
                activeClientsValueLabel.setText(String.valueOf(activeClients))
        );
    }

    @Override
    public void onServerStateChanged(boolean running) {
        SwingUtilities.invokeLater(() -> {
            if (running) {
                statusBadgeLabel.setText("● ONLINE (Port " + HospitalServer.getPort() + ")");
                statusBadgeLabel.setForeground(new Color(134, 239, 172));
                runButton.setEnabled(false);
                shutdownButton.setEnabled(true);
            } else {
                statusBadgeLabel.setText("● OFFLINE");
                statusBadgeLabel.setForeground(new Color(252, 165, 165));
                runButton.setEnabled(true);
                shutdownButton.setEnabled(false);
            }
        });
    }

    // ---------------- HELPERS ----------------

    private JButton createStyledButton(String text, Color bgColor) {
        JButton btn = new JButton(text);
        btn.setFont(new Font("SansSerif", Font.BOLD, 13));
        btn.setForeground(Color.WHITE);
        btn.setBackground(bgColor);
        btn.setOpaque(true);
        btn.setBorderPainted(false);
        btn.setFocusPainted(false);
        btn.setCursor(new Cursor(Cursor.HAND_CURSOR));
        btn.setBorder(new EmptyBorder(8, 16, 8, 16));
        return btn;
    }

    private static Icon createNeuroMonitorLogo(int size) {
        return new Icon() {
            @Override
            public void paintIcon(Component c, Graphics g, int x, int y) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

                g2.setColor(new Color(255, 255, 255, 42));
                g2.fillRoundRect(x, y, size, size, 12, 12);

                g2.setColor(BORDER_SKY);
                g2.setStroke(new BasicStroke(1.6f));
                g2.drawRoundRect(x + 1, y + 1, size - 2, size - 2, 12, 12);

                int midY = y + size / 2 + 2;
                int[] px = {
                        x + 6, x + (int) (size * 0.28), x + (int) (size * 0.38),
                        x + (int) (size * 0.48), x + (int) (size * 0.58),
                        x + (int) (size * 0.68), x + size - 6
                };
                int[] py = {
                        midY, midY, y + (int) (size * 0.22),
                        y + (int) (size * 0.78), y + (int) (size * 0.34),
                        midY, midY
                };

                g2.setColor(Color.WHITE);
                g2.setStroke(new BasicStroke(2.2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                g2.drawPolyline(px, py, px.length);

                g2.setColor(new Color(253, 224, 71));
                g2.fillOval(px[2] - 3, py[2] - 3, 6, 6);
                g2.dispose();
            }

            @Override
            public int getIconWidth() {
                return size;
            }

            @Override
            public int getIconHeight() {
                return size;
            }
        };
    }

    // ---------------- MAIN ----------------

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> new ServerGUI().setVisible(true));
    }
}