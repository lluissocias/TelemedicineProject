package server;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.util.Properties;

import static org.junit.jupiter.api.Assertions.*;

class ConfigLoaderTest {

    private Properties configProps;
    private Properties backupProps;

    @BeforeEach
    void setUp() throws Exception {
        Field field = ConfigLoader.class.getDeclaredField("properties");
        field.setAccessible(true);
        configProps = (Properties) field.get(null);

        // Guardamos el estado original y limpiamos para cada test
        backupProps = new Properties();
        backupProps.putAll(configProps);
        configProps.clear();
    }

    @AfterEach
    void tearDown() {
        configProps.clear();
        configProps.putAll(backupProps);
    }

    // --- 1. Valores por defecto ---

    @Test
    void testDefaultValuesWhenPropertiesEmpty() {
        assertEquals("localhost", ConfigLoader.getServerHost());
        assertEquals(9000, ConfigLoader.getServerPort());
        assertEquals("hospital.db", ConfigLoader.getDbPath());
        assertEquals("auto", ConfigLoader.getBitalinoPort());
        assertEquals(100, ConfigLoader.getBitalinoSamplingHz());
        assertEquals("", ConfigLoader.getAdminPasswordHash());
    }

    // --- 2. Lectura de propiedades válidas y limpieza de espacios ---

    @Test
    void testCustomPropertiesAndTrimming() {
        configProps.setProperty("server.host", "  192.168.1.50  ");
        configProps.setProperty("server.port", " 8080 ");
        configProps.setProperty("db.path", "  test.db ");
        configProps.setProperty("bitalino.port", " COM3 ");
        configProps.setProperty("bitalino.sampling.hz", " 1000 ");
        configProps.setProperty("admin.password.hash", "  abc123hash  ");

        assertEquals("192.168.1.50", ConfigLoader.getServerHost());
        assertEquals(8080, ConfigLoader.getServerPort());
        assertEquals("test.db", ConfigLoader.getDbPath());
        assertEquals("COM3", ConfigLoader.getBitalinoPort());
        assertEquals(1000, ConfigLoader.getBitalinoSamplingHz());
        assertEquals("abc123hash", ConfigLoader.getAdminPasswordHash());
    }

    // --- 3. Fallback ante enteros inválidos o vacíos ---

    @Test
    void testInvalidIntegersFallbackToDefault() {
        configProps.setProperty("server.port", "not_a_number");
        configProps.setProperty("bitalino.sampling.hz", "   ");

        assertEquals(9000, ConfigLoader.getServerPort());
        assertEquals(100, ConfigLoader.getBitalinoSamplingHz());
    }

    // --- 4. Hash SHA-256 ---

    @Test
    void testSha256KnownVectors() {
        assertEquals(
                "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855",
                ConfigLoader.sha256("")
        );
        assertEquals(
                "2cf24dba5fb0a30e26e83b2ac5b9e29e1b161e5c1fa7425e73043362938b9824",
                ConfigLoader.sha256("hello")
        );
    }

    @Test
    void testSha256FormatAndUniqueness() {
        String hash1 = ConfigLoader.sha256("password1");
        String hash2 = ConfigLoader.sha256("password2");

        assertEquals(64, hash1.length());
        assertEquals(hash1, hash1.toLowerCase());
        assertNotEquals(hash1, hash2);
    }
}