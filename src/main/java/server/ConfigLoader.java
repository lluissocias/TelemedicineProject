package server;

import java.io.Console;
import java.io.FileInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Properties;
import java.util.Scanner;
/**
 * Loads and provides access to application configuration parameters from
 * {@code config.properties}, falling back to safe default values when keys
 * are missing or malformed. Also includes SHA-256 hashing utilities for
 * administrator authentication.
 */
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
    /**
     * Parses an integer property from the loaded configuration.
     *
     * @param key          property key to look up
     * @param defaultValue fallback value returned if the key is missing, empty, or not a valid integer
     * @return parsed integer value or {@code defaultValue}
     */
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
    /**
     * Returns the configured hostname or IP address of the hospital server.
     *
     * @return server host string, defaulting to {@code "localhost"}
     */
    public static String getServerHost() {
        return properties.getProperty("server.host", "localhost").trim();
    }
    /**
     * Returns the configured TCP port of the hospital server.
     *
     * @return server port number, defaulting to {@code 9000}
     */
    public static int getServerPort() {
        return getIntProperty("server.port", 9000);
    }
    /**
     * Returns the file path of the SQLite database.
     *
     * @return database file path, defaulting to {@code "hospital.db"}
     */
    public static String getDbPath() {
        return properties.getProperty("db.path", "hospital.db").trim();
    }
    /**
     * Returns the configured serial/Bluetooth port for the BITalino device.
     *
     * @return device port identifier, defaulting to {@code "auto"} for automatic discovery
     */
    public static String getBitalinoPort() {
        return properties.getProperty("bitalino.port", "auto").trim();
    }
    /**
     * Returns the configured BITalino sampling frequency in Hertz.
     *
     * @return sampling rate in Hz, defaulting to {@code 100}
     */
    public static int getBitalinoSamplingHz() {
        return getIntProperty("bitalino.sampling.hz", 100);
    }
    /**
     * Returns the configured SHA-256 hexadecimal hash of the administrator password.
     *
     * @return trimmed password hash, or an empty string if not configured
     */
    public static String getAdminPasswordHash() {
        return properties.getProperty("admin.password.hash", "").trim();
    }

    /**
     * Computes the lowercase hexadecimal SHA-256 digest of a plain-text string.
     *
     * @param input plain-text string to hash
     * @return 64-character lowercase hexadecimal SHA-256 digest
     * @throws RuntimeException if the SHA-256 algorithm is unavailable in the JVM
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
     * Command-line utility to generate an SHA-256 hash for a new administrator password
     * without hardcoding credentials in source code (Requirement R8).
     *
     * @param args command-line arguments (not used)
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
