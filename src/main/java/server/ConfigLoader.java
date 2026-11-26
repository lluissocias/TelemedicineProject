package server;

import java.io.Console;
import java.io.FileInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Properties;
import java.util.Scanner;

public class ConfigLoader {

    private static final String CONFIG_FILE = "config.properties";
    private static final Properties properties = new Properties();

    static {
        try (InputStream input = new FileInputStream(CONFIG_FILE)) {
            properties.load(input);
            System.out.println("[CONFIG] Loaded configuration from " + CONFIG_FILE);
            if (getAdminPasswordHash().isEmpty()) {
                System.err.println("[CONFIG WARNING] 'admin.password.hash' is empty in " + CONFIG_FILE
                        + ". Admin shutdown will be unavailable until configured.");
            }
        } catch (Exception e) {
            System.err.println("[CONFIG WARNING] Could not read " + CONFIG_FILE + ", using fallback defaults.");
        }
    }

    private static int getIntProperty(String key, int defaultValue) {
        String raw = properties.getProperty(key);
        if (raw == null || raw.trim().isEmpty()) {
            return defaultValue;
        }
        try {
            return Integer.parseInt(raw.trim());
        } catch (NumberFormatException e) {
            System.err.println("[CONFIG WARNING] Invalid integer for '" + key + "' (" + raw
                    + "), using default: " + defaultValue);
            return defaultValue;
        }
    }

    public static String getServerHost() {
        return properties.getProperty("server.host", "localhost").trim();
    }

    public static int getServerPort() {
        return getIntProperty("server.port", 9000);
    }

    public static String getDbPath() {
        return properties.getProperty("db.path", "hospital.db").trim();
    }

    public static String getBitalinoPort() {
        return properties.getProperty("bitalino.port", "auto").trim();
    }

    public static int getBitalinoSamplingHz() {
        return getIntProperty("bitalino.sampling.hz", 100);
    }

    public static String getAdminPasswordHash() {
        return properties.getProperty("admin.password.hash", "").trim();
    }

    /**
     * Computes the lowercase hexadecimal SHA-256 digest of a plain string.
     */
    public static String sha256(String input) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hashBytes = digest.digest(input.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder();
            for (byte b : hashBytes) {
                hex.append(String.format("%02x", b));
            }
            return hex.toString();
        } catch (Exception e) {
            throw new RuntimeException("SHA-256 algorithm unavailable", e);
        }
    }

    /**
     * Utility entry point to generate a SHA-256 hash for a new administrator password
     * without hardcoding credentials in source code (Requirement R8).
     */
    public static void main(String[] args) {
        String plainPassword;
        Console console = System.console();

        if (console != null) {
            char[] passwordChars = console.readPassword("Enter new administrator password: ");
            if (passwordChars == null || passwordChars.length == 0) {
                System.err.println("Error: Password cannot be empty.");
                return;
            }
            plainPassword = new String(passwordChars);
            java.util.Arrays.fill(passwordChars, ' ');
        } else {
            System.out.print("Enter new administrator password: ");
            try (Scanner scanner = new Scanner(System.in)) {
                if (!scanner.hasNextLine()) {
                    System.err.println("Error: No input provided.");
                    return;
                }
                plainPassword = scanner.nextLine().trim();
            }
            if (plainPassword.isEmpty()) {
                System.err.println("Error: Password cannot be empty.");
                return;
            }
        }

        System.out.println("SHA-256 hash (copy to config.properties -> admin.password.hash):");
        System.out.println(sha256(plainPassword));
    }
}
