package server;

import java.io.FileInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Properties;

public class ConfigLoader {

    private static final String CONFIG_FILE = "config.properties";
    private static final Properties properties = new Properties();

    static {
        try (InputStream input = new FileInputStream(CONFIG_FILE)) {
            properties.load(input);
            System.out.println("[CONFIG] Loaded configuration from " + CONFIG_FILE);
        } catch (Exception e) {
            System.err.println("[CONFIG WARNING] Could not read " + CONFIG_FILE + ", using fallback defaults.");
        }
    }

    public static String getServerHost() {
        return properties.getProperty("server.host", "localhost").trim();
    }

    public static int getServerPort() {
        return Integer.parseInt(properties.getProperty("server.port", "9000").trim());
    }

    public static String getDbPath() {
        return properties.getProperty("db.path", "hospital.db").trim();
    }

    public static String getBitalinoPort() {
        return properties.getProperty("bitalino.port", "auto").trim();
    }

    public static int getBitalinoSamplingHz() {
        return Integer.parseInt(properties.getProperty("bitalino.sampling.hz", "100").trim());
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
     * Utility entry point to generate a SHA-256 hash for a new administrator password.
     */
    public static void main(String[] args) {
        String plainPassword = "admin2026";
        System.out.println("Plaintext password: " + plainPassword);
        System.out.println("SHA-256 hash:       " + sha256(plainPassword));
    }
}