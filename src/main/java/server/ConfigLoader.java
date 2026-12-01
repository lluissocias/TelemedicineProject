package server;

import java.io.Console;
import java.io.File;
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
    private static File baseDir = new File(".");

    static {
        boolean loaded = false;
        File configFile = resolveConfigFile();

        if (configFile != null && configFile.exists()) {
            baseDir = configFile.getAbsoluteFile().getParentFile();
            try (InputStream input = new FileInputStream(configFile)) {
                properties.load(input);
                if (!getAdminPasswordHash().isEmpty()) {
                    loaded = true;
                    System.out.println("[CONFIG] Loaded configuration from " + configFile.getAbsolutePath());
                }
            } catch (Exception e) {
                System.err.println("[CONFIG WARNING] Could not read external " + configFile.getAbsolutePath() + ", trying embedded config...");
            }
        }

        if (!loaded) {
            try (InputStream internal = ConfigLoader.class.getResourceAsStream("/" + CONFIG_FILE)) {
                if (internal != null) {
                    properties.load(internal);
                    System.out.println("[CONFIG] Loaded embedded configuration from JAR.");
                } else {
                    System.err.println("[CONFIG WARNING] Could not find " + CONFIG_FILE + ", using fallback defaults.");
                }
            } catch (Exception e) {
                System.err.println("[CONFIG WARNING] Could not read embedded " + CONFIG_FILE + ", using fallback defaults.");
            }
        }
    }
    /**
     * Resolves {@code config.properties} by checking the current working directory first,
     * and then the directory containing the running JAR file (needed for macOS double-click launch).
     */
    private static File resolveConfigFile() {
        File local = new File(CONFIG_FILE);
        if (local.exists() && local.isFile()) {
            return local;
        }
        try {
            File codeLocation = new File(
                    ConfigLoader.class.getProtectionDomain().getCodeSource().getLocation().toURI()
            );
            File jarDir = codeLocation.isFile() ? codeLocation.getParentFile() : codeLocation;
            if (jarDir != null) {
                File nextToJar = new File(jarDir, CONFIG_FILE);
                if (nextToJar.exists() && nextToJar.isFile()) {
                    return nextToJar;
                }
                baseDir = jarDir;
            }
        } catch (Exception ignored) {
        }
        return null;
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
     * Returns the file path of the SQLite database. Relative paths are resolved
     * against the directory where {@code config.properties} (or the JAR) resides.
     *
     * @return database file path, defaulting to {@code "hospital.db"}
     */
    public static String getDbPath() {
        String rawPath = properties.getProperty("db.path", "hospital.db").trim();
        File dbFile = new File(rawPath);
        if (dbFile.isAbsolute()) {
            return rawPath;
        }
        return new File(baseDir, rawPath).getAbsolutePath();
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