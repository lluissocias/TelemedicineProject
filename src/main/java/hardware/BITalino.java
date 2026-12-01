package hardware;

import com.fazecast.jSerialComm.SerialPort;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;
import java.util.Vector;
import java.util.regex.Pattern;

public class BITalino {
    private int[] analogChannels;
    private int number_bytes;
    private int samplingRateByte;
    private String currentPortPath;
    private SerialPort serialPort;
    private InputStream iStream;
    private OutputStream oStream;
    private Thread shutdownHook;

    private static volatile long lastClosedAtMs = 0L;
    private static final Pattern BITALINO_MAC_PORT =
            Pattern.compile("^(/dev/)?(tty|cu)\\.BITalino.*", Pattern.CASE_INSENSITIVE);

    public BITalino() {
        number_bytes = 0;
        samplingRateByte = 0x83; // 100 Hz por defecto
        currentPortPath = null;
        analogChannels = null;
        serialPort = null;
        iStream = null;
        oStream = null;
        shutdownHook = null;
    }

    private static boolean isWindows() {
        return System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win");
    }

    private static boolean isMac() {
        return System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("mac");
    }

    /**
     * Normaliza la ruta del puerto según el SO:
     * - macOS: fuerza siempre /dev/cu.* (nunca /dev/tty.*) para evitar bloqueos en bluetoothd.
     * - Windows: mantiene COMx limpio sin prefijo /dev/.
     */
    public static String normalizePortPath(String portPath) {
        if (portPath == null) {
            return null;
        }
        String p = portPath.trim();
        if (p.isEmpty()) {
            return p;
        }
        if (isWindows()) {
            if (p.startsWith("/dev/")) {
                p = p.substring("/dev/".length());
            }
            return p;
        }
        if (isMac()) {
            if (p.startsWith("/dev/tty.")) {
                p = "/dev/cu." + p.substring("/dev/tty.".length());
            } else if (p.startsWith("tty.")) {
                p = "cu." + p.substring("tty.".length());
            }
            return p.startsWith("/") ? p : "/dev/" + p;
        }
        return (p.startsWith("/") || p.contains(":")) ? p : "/dev/" + p;
    }

    public synchronized boolean isConnected() {
        return serialPort != null && serialPort.isOpen() && iStream != null && oStream != null;
    }

    public Vector<String> findDevices() {
        Set<String> prioritizedPorts = new LinkedHashSet<>();
        boolean win = isWindows();
        boolean mac = isMac();

        for (SerialPort p : SerialPort.getCommPorts()) {
            String sys = p.getSystemPortName();
            String desc = p.getDescriptivePortName();
            String descLower = (desc != null) ? desc.toLowerCase(Locale.ROOT) : "";

            if (mac) {
                boolean looksLikeBitalino =
                        (sys != null && BITALINO_MAC_PORT.matcher(sys).matches())
                                || descLower.contains("bitalino");
                if (looksLikeBitalino && sys != null) {
                    prioritizedPorts.add(normalizePortPath(sys));
                }
            } else if (win) {
                boolean looksLikeBitalino =
                        descLower.contains("bitalino") || descLower.contains("bluetooth");
                if (looksLikeBitalino && sys != null) {
                    prioritizedPorts.add(sys);
                }
            } else {
                boolean looksLikeBitalino =
                        (sys != null && sys.toLowerCase(Locale.ROOT).contains("bitalino"))
                                || descLower.contains("bitalino");
                if (looksLikeBitalino) {
                    prioritizedPorts.add(sys != null ? sys : desc);
                }
            }
        }
        return new Vector<>(prioritizedPorts);
    }

    public synchronized void open(String portPath, int samplingRate) throws BITalinoException {
        int rateCode;
        switch (samplingRate) {
            case 1000: rateCode = 0x3; break;
            case 100:  rateCode = 0x2; break;
            case 10:   rateCode = 0x1; break;
            case 1:    rateCode = 0x0; break;
            default:
                throw new BITalinoException(BITalinoErrorTypes.SAMPLING_RATE_NOT_DEFINED);
        }
        samplingRateByte = (rateCode << 6) | 0x03;
        currentPortPath = normalizePortPath(portPath);

        long minCooldownMs = isMac() ? 2000L : 1000L;
        long sinceLastClose = System.currentTimeMillis() - lastClosedAtMs;
        if (sinceLastClose < minCooldownMs) {
            try {
                Thread.sleep(minCooldownMs - sinceLastClose);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new BITalinoException(BITalinoErrorTypes.BT_DEVICE_NOT_CONNECTED);
            }
        }

        // En macOS evitar múltiples ciclos seguidos de open/close que bloquean bluetoothd
        final int maxOpenCycles = isMac() ? 1 : 3;
        Exception lastError = null;

        for (int cycle = 1; cycle <= maxOpenCycles; cycle++) {
            if (Thread.currentThread().isInterrupted()) {
                break;
            }
            try {
                openPhysicalPort(currentPortPath);

                // Esperar negociación inicial RFCOMM
                Thread.sleep(isMac() ? 2200 : 1500);

                if (probeRfcommHandshake()) {
                    drainInputBuffer();
                    write(samplingRateByte);
                    return;
                }

                System.out.println("[BITALINO] Enlace RFCOMM dormido tras abrir (ciclo "
                        + cycle + "/" + maxOpenCycles + "), cerrando puerto serie...");
                closePhysicalPortOnly();
                if (cycle < maxOpenCycles) {
                    Thread.sleep(isMac() ? 2500 : 1200);
                }

            } catch (InterruptedException ie) {
                Thread.currentThread().interrupt();
                lastError = ie;
                closePhysicalPortOnly();
                break;
            } catch (Exception e) {
                lastError = e;
                System.err.println("[BITALINO DEBUG] Fallo en ciclo open() " + cycle + ": "
                        + e.getClass().getSimpleName() + " - " + e.getMessage());
                closePhysicalPortOnly();
                if (cycle < maxOpenCycles) {
                    try {
                        Thread.sleep(isMac() ? 2000 : 1000);
                    } catch (InterruptedException ie) {
                        Thread.currentThread().interrupt();
                        break;
                    }
                }
            }
        }

        try { close(); } catch (Exception ignored) {}
        if (lastError != null) {
            System.err.println("[BITALINO DEBUG] Error definitivo en open(): " + lastError.getMessage());
        }
        throw new BITalinoException(BITalinoErrorTypes.BT_DEVICE_NOT_CONNECTED);
    }

    private void openPhysicalPort(String portPath) throws IOException {
        serialPort = SerialPort.getCommPort(portPath);
        serialPort.setComPortParameters(115200, 8, SerialPort.ONE_STOP_BIT, SerialPort.NO_PARITY);
        serialPort.setFlowControl(SerialPort.FLOW_CONTROL_DISABLED);
        // Timeout acotado en lectura y escritura (2s) para que close() y logout nunca queden colgados
        serialPort.setComPortTimeouts(SerialPort.TIMEOUT_READ_BLOCKING, 2000, 2000);

        if (!serialPort.openPort(isMac() ? 1000 : 200)) {
            throw new IOException("Failed to open port: " + portPath);
        }

        // NO activar DTR/RTS: BITalino no usa control de flujo hardware y en macOS bloquea RFCOMM
        serialPort.flushIOBuffers();

        iStream = serialPort.getInputStream();
        oStream = serialPort.getOutputStream();

        registerShutdownHook();
    }

    private boolean probeRfcommHandshake() {
        try {
            if (oStream == null || iStream == null || serialPort == null) {
                return false;
            }

            // Enviar Idle (0x00) dos veces para sacar la placa de adquisición si quedó abierta antes
            for (int i = 0; i < 2; i++) {
                drainInputBuffer();
                oStream.write(0x00);
                oStream.flush();
                Thread.sleep(150);
            }
            drainInputBuffer();

            // Solicitar versión de firmware (0x07)
            oStream.write(0x07);
            oStream.flush();

            long deadline = System.currentTimeMillis() + 1500;
            while (System.currentTimeMillis() < deadline) {
                int avail = Math.max(iStream.available(), serialPort.bytesAvailable());
                if (avail > 0) {
                    byte[] resp = new byte[Math.min(avail, 64)];
                    int n = iStream.read(resp, 0, resp.length);
                    if (n > 0) {
                        String version = new String(resp, 0, n, StandardCharsets.US_ASCII).trim();
                        System.out.println("[BITALINO] Handshake OK (" + version + ")");
                        return true;
                    }
                }
                Thread.sleep(50);
            }
        } catch (Exception ignored) {}
        return false;
    }

    private void closePhysicalPortOnly() {
        try {
            if (oStream != null) {
                try { oStream.close(); } catch (Exception ignored) {}
            }
            if (iStream != null) {
                try { iStream.close(); } catch (Exception ignored) {}
            }
            if (serialPort != null && serialPort.isOpen()) {
                try { serialPort.flushIOBuffers(); } catch (Exception ignored) {}
                serialPort.closePort();
                lastClosedAtMs = System.currentTimeMillis();
            }
        } catch (Exception ignored) {
        } finally {
            serialPort = null;
            iStream = null;
            oStream = null;
        }
    }

    public synchronized void start(int[] anChannels) throws BITalinoException {
        analogChannels = anChannels;
        if (analogChannels.length > 6 || analogChannels.length == 0) {
            throw new BITalinoException(BITalinoErrorTypes.ANALOG_CHANNELS_NOT_VALID);
        }

        int bit = 1;
        for (int i : anChannels) {
            if (i < 0 || i > 5) {
                throw new BITalinoException(BITalinoErrorTypes.ANALOG_CHANNELS_NOT_VALID);
            }
            bit = bit | (1 << (2 + i));
        }

        int nChannels = analogChannels.length;
        if (nChannels <= 4) {
            number_bytes = (int) Math.ceil(((float) 12 + 10.0f * nChannels) / 8);
        } else {
            number_bytes = (int) Math.ceil(((float) 52 + 6.0f * (nChannels - 4)) / 8);
        }

        try {
            if (oStream == null || iStream == null || serialPort == null) {
                throw new IOException("Port streams not initialized");
            }

            final int maxAttempts = 5;
            for (int attempt = 1; attempt <= maxAttempts; attempt++) {
                drainInputBuffer();

                oStream.write(0x00);
                oStream.flush();
                Thread.sleep(100);

                oStream.write(samplingRateByte);
                oStream.flush();
                Thread.sleep(150);

                oStream.write(bit);
                oStream.flush();

                long waitDeadline = System.currentTimeMillis() + 1000;
                while (System.currentTimeMillis() < waitDeadline) {
                    int avail = Math.max(iStream.available(), serialPort.bytesAvailable());
                    if (avail >= number_bytes) {
                        System.out.println("[BITALINO] Transmisión confirmada en intento " + attempt);
                        return;
                    }
                    Thread.sleep(50);
                }

                System.out.println("[BITALINO] Sin respuesta en intento "
                        + attempt + "/" + maxAttempts + ", reintentando arranque...");
            }

            throw new IOException("BITalino no respondió tras " + maxAttempts
                    + " intentos de inicio (enlace RFCOMM inactivo)");

        } catch (Exception e) {
            System.err.println("[BITALINO DEBUG] Error en start(): "
                    + e.getClass().getSimpleName() + " - " + e.getMessage());
            throw new BITalinoException(BITalinoErrorTypes.LOST_COMMUNICATION);
        }
    }

    public synchronized void stop() throws BITalinoException {
        try {
            if (oStream == null) {
                throw new IOException("Port not open");
            }
            oStream.write(0x00);
            oStream.flush();
            Thread.sleep(150);
            drainInputBuffer();

            oStream.write(0x00);
            oStream.flush();
            Thread.sleep(150);
            drainInputBuffer();
        } catch (Exception e) {
            throw new BITalinoException(BITalinoErrorTypes.BT_DEVICE_NOT_CONNECTED);
        }
    }

    public synchronized void close() throws BITalinoException {
        unregisterShutdownHook();
        boolean wasOpen = (serialPort != null && serialPort.isOpen());
        try {
            if (wasOpen) {
                // 1. Asegurar que la placa deje de transmitir antes de cerrar RFCOMM
                if (oStream != null) {
                    for (int i = 0; i < 2; i++) {
                        try {
                            oStream.write(0x00);
                            oStream.flush();
                        } catch (Exception ignored) {}
                        try { Thread.sleep(150); } catch (InterruptedException ignored) {}
                        drainInputBuffer();
                    }
                }

                // 2. Vaciar buffers del sistema y cerrar explícitamente los streams
                try { serialPort.flushIOBuffers(); } catch (Exception ignored) {}
                if (oStream != null) {
                    try { oStream.close(); } catch (Exception ignored) {}
                }
                if (iStream != null) {
                    try { iStream.close(); } catch (Exception ignored) {}
                }

                // 3. Cerrar el puerto serie físico
                serialPort.closePort();
                lastClosedAtMs = System.currentTimeMillis();

                // 4. En macOS dar margen a bluetoothd para liberar el canal RFCOMM antes de System.exit(0)
                if (isMac()) {
                    try { Thread.sleep(1000); } catch (InterruptedException ignored) {}
                }
            }
        } catch (Exception e) {
            System.err.println("[BITALINO DEBUG] Error en close(): "
                    + e.getClass().getSimpleName() + " - " + e.getMessage());
            throw new BITalinoException(BITalinoErrorTypes.BT_DEVICE_NOT_CONNECTED);
        } finally {
            serialPort = null;
            iStream = null;
            oStream = null;
        }
    }

    private void registerShutdownHook() {
        unregisterShutdownHook();
        shutdownHook = new Thread(() -> {
            try {
                close();
            } catch (Exception ignored) {}
        }, "BITalinoShutdownHook");
        try {
            Runtime.getRuntime().addShutdownHook(shutdownHook);
        } catch (Exception ignored) {}
    }

    private void unregisterShutdownHook() {
        if (shutdownHook != null) {
            try {
                Runtime.getRuntime().removeShutdownHook(shutdownHook);
            } catch (IllegalStateException ignored) {
            } finally {
                shutdownHook = null;
            }
        }
    }

    private void drainInputBuffer() {
        try {
            if (iStream != null) {
                byte[] trash = new byte[256];
                while (iStream.available() > 0) {
                    int n = iStream.read(trash, 0, Math.min(trash.length, iStream.available()));
                    if (n <= 0) break;
                }
            }
        } catch (Exception ignored) {}
    }

    private void write(int data) throws BITalinoException {
        try {
            if (oStream == null) throw new IOException("Port not open");
            oStream.write(data);
            oStream.flush();
            Thread.sleep(250);
        } catch (Exception e) {
            System.err.println("[BITALINO DEBUG] Error en write(" + data + "): "
                    + e.getClass().getSimpleName() + " - " + e.getMessage());
            throw new BITalinoException(BITalinoErrorTypes.LOST_COMMUNICATION);
        }
    }

    private Frame[] decode(byte[] buffer) throws BITalinoException {
        try {
            Frame[] frames = new Frame[1];
            int j = number_bytes - 1;

            frames[0] = new Frame();
            frames[0].seq = (short) ((buffer[j] & 0xF0) >> 4) & 0x0F;
            frames[0].digital[0] = (short) ((buffer[j - 1] >> 7) & 0x01);
            frames[0].digital[1] = (short) ((buffer[j - 1] >> 6) & 0x01);
            frames[0].digital[2] = (short) ((buffer[j - 1] >> 5) & 0x01);
            frames[0].digital[3] = (short) ((buffer[j - 1] >> 4) & 0x01);

            switch (analogChannels.length - 1) {
                case 5: frames[0].analog[5] = (short) (buffer[j - 7] & 0x3F);
                case 4: frames[0].analog[4] = (short) ((((buffer[j - 6] & 0x0F) << 2) | ((buffer[j - 7] & 0xC0) >> 6)) & 0x3F);
                case 3: frames[0].analog[3] = (short) ((((buffer[j - 5] & 0x3F) << 4) | ((buffer[j - 6] & 0xF0) >> 4)) & 0x3FF);
                case 2: frames[0].analog[2] = (short) ((((buffer[j - 4] & 0xFF) << 2) | ((buffer[j - 5] & 0xC0) >> 6)) & 0x3FF);
                case 1: frames[0].analog[1] = (short) ((((buffer[j - 2] & 0x03) << 8) | (buffer[j - 3] & 0xFF)) & 0x3FF);
                case 0: frames[0].analog[0] = (short) ((((buffer[j - 1] & 0x0F) << 6) | ((buffer[j - 2] & 0xFC) >> 2)) & 0x3FF);
            }
            return frames;
        } catch (Exception e) {
            throw new BITalinoException(BITalinoErrorTypes.INCORRECT_DECODE);
        }
    }

    public Frame[] read(int nSamples) throws BITalinoException {
        try {
            if (!isConnected()) {
                throw new IOException("BITalino port is closed");
            }
            Frame[] frames = new Frame[nSamples];
            byte[] buffer = new byte[number_bytes];
            for (int i = 0; i < nSamples; i++) {
                int read = 0;
                while (read < number_bytes) {
                    int r = iStream.read(buffer, read, number_bytes - read);
                    if (r <= 0) {
                        throw new IOException("Timeout or EOF reached (Bluetooth link closed)");
                    }
                    read += r;
                }
                frames[i] = decode(buffer)[0];
            }
            return frames;
        } catch (Exception e) {
            System.err.println("[BITALINO DEBUG] Error en read(): "
                    + e.getClass().getSimpleName() + " - " + e.getMessage());
            throw new BITalinoException(BITalinoErrorTypes.LOST_COMMUNICATION);
        }
    }
}