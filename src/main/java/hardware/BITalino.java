package hardware;

import com.fazecast.jSerialComm.SerialPort;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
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
    private static final Pattern BITALINO_TTY = Pattern.compile("^(\\/dev\\/)?(tty|cu)\\.BITalino.*");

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

    public synchronized boolean isConnected() {
        return serialPort != null && serialPort.isOpen() && iStream != null && oStream != null;
    }

    public Vector<String> findDevices() {
        Vector<String> ports = new Vector<>();
        for (SerialPort p : SerialPort.getCommPorts()) {
            String sys = p.getSystemPortName();
            String desc = p.getDescriptivePortName();
            boolean looksLikeBitalino = (sys != null && BITALINO_TTY.matcher(sys).matches()) ||
                    (desc != null && desc.toLowerCase().contains("bitalino"));
            if (looksLikeBitalino) {
                ports.add(sys != null ? sys : desc);
            }
        }
        return ports;
    }

    public void open(String portPath, int samplingRate) throws BITalinoException {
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
        currentPortPath = portPath;

        long sinceLastClose = System.currentTimeMillis() - lastClosedAtMs;
        if (sinceLastClose < 1500) {
            try {
                Thread.sleep(1500 - sinceLastClose);
            } catch (InterruptedException ignored) {}
        }

        // En macOS, tras reiniciar la app, bluetoothd puede requerir un ciclo close/open para despertar RFCOMM
        final int maxOpenCycles = 3;
        Exception lastError = null;

        for (int cycle = 1; cycle <= maxOpenCycles; cycle++) {
            try {
                openPhysicalPort(portPath);

                // Esperar negociación inicial RFCOMM
                Thread.sleep(2500);

                // Probar tráfico bidireccional pidiendo versión de firmware (0x07) en modo Idle (0x00)
                if (probeRfcommHandshake()) {
                    drainInputBuffer();
                    write(samplingRateByte);
                    return;
                }

                System.out.println("[BITALINO] Enlace RFCOMM dormido tras abrir (ciclo " + cycle + "/" + maxOpenCycles + "), reiniciando puerto serie...");
                closePhysicalPortOnly();
                Thread.sleep(1500);

            } catch (Exception e) {
                lastError = e;
                System.err.println("[BITALINO DEBUG] Fallo en ciclo open() " + cycle + ": " + e.getClass().getSimpleName() + " - " + e.getMessage());
                closePhysicalPortOnly();
                try { Thread.sleep(1000); } catch (InterruptedException ignored) {}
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
        serialPort.setComPortTimeouts(SerialPort.TIMEOUT_READ_BLOCKING, 5000, 0);

        if (!serialPort.openPort()) {
            throw new IOException("Failed to open port: " + portPath);
        }

        serialPort.setDTR();
        serialPort.setRTS();

        registerShutdownHook();

        iStream = serialPort.getInputStream();
        oStream = serialPort.getOutputStream();
    }

    private boolean probeRfcommHandshake() {
        try {
            if (oStream == null || iStream == null) return false;

            drainInputBuffer();

            // 1. Poner placa en modo Idle
            oStream.write(0x00);
            oStream.flush();
            Thread.sleep(150);
            drainInputBuffer();

            // 2. Solicitar cadena de versión (0x07); si RFCOMM está activo, BITalino responde con texto ASCII
            oStream.write(0x07);
            oStream.flush();

            long deadline = System.currentTimeMillis() + 1200;
            while (System.currentTimeMillis() < deadline) {
                int avail = iStream.available();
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
            if (serialPort != null && serialPort.isOpen()) {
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

    public void start(int[] anChannels) throws BITalinoException {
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
            if (oStream == null || iStream == null) {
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
                    if (iStream.available() >= number_bytes) {
                        System.out.println("[BITALINO] Transmisión confirmada en intento " + attempt);
                        return;
                    }
                    Thread.sleep(50);
                }

                System.out.println("[BITALINO] Sin respuesta en intento " + attempt + "/" + maxAttempts + ", reintentando arranque...");
            }

            throw new IOException("BITalino no respondió tras " + maxAttempts + " intentos de inicio (enlace RFCOMM inactivo)");

        } catch (Exception e) {
            System.err.println("[BITALINO DEBUG] Error en start(): " + e.getClass().getSimpleName() + " - " + e.getMessage());
            throw new BITalinoException(BITalinoErrorTypes.LOST_COMMUNICATION);
        }
    }

    public void stop() throws BITalinoException {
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
        try {
            if (serialPort != null && serialPort.isOpen()) {
                if (oStream != null) {
                    try {
                        oStream.write(0x00);
                        oStream.flush();
                    } catch (Exception ignored) {}
                }

                long drainDeadline = System.currentTimeMillis() + 250;
                while (System.currentTimeMillis() < drainDeadline) {
                    drainInputBuffer();
                    try { Thread.sleep(25); } catch (InterruptedException ignored) {}
                }

                serialPort.closePort();
                lastClosedAtMs = System.currentTimeMillis();
            }
        } catch (Exception e) {
            System.err.println("[BITALINO DEBUG] Error en close(): " + e.getClass().getSimpleName() + " - " + e.getMessage());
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
            System.err.println("[BITALINO DEBUG] Error en write(" + data + "): " + e.getClass().getSimpleName() + " - " + e.getMessage());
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
            Frame[] frames = new Frame[nSamples];
            byte[] buffer = new byte[number_bytes];
            for (int i = 0; i < nSamples; i++) {
                int read = 0;
                while (read < number_bytes) {
                    int r = iStream.read(buffer, read, number_bytes - read);
                    if (r < 0) throw new IOException("EOF reached (Bluetooth link closed)");
                    read += r;
                }
                frames[i] = decode(buffer)[0];
            }
            return frames;
        } catch (Exception e) {
            System.err.println("[BITALINO DEBUG] Error en read(): " + e.getClass().getSimpleName() + " - " + e.getMessage());
            throw new BITalinoException(BITalinoErrorTypes.LOST_COMMUNICATION);
        }
    }
}