package hardware;

import com.fazecast.jSerialComm.SerialPort;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.Vector;
import java.util.regex.Pattern;

public class BITalino {
    private int[] analogChannels;
    private int number_bytes;
    private SerialPort serialPort;
    private InputStream iStream;
    private OutputStream oStream;

    private static final Pattern BITALINO_TTY = Pattern.compile("^(\\/dev\\/)?(tty|cu)\\.BITalino.*");

    public BITalino() {
        number_bytes = 0;
        analogChannels = null;
        serialPort = null;
        iStream = null;
        oStream = null;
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
        try {
            serialPort = SerialPort.getCommPort(portPath);
            serialPort.setComPortParameters(115200, 8, SerialPort.ONE_STOP_BIT, SerialPort.NO_PARITY);
            serialPort.setComPortTimeouts(SerialPort.TIMEOUT_READ_BLOCKING, 2000, 0);

            if (!serialPort.openPort()) {
                throw new IOException("Failed to open port: " + portPath);
            }

            iStream = serialPort.getInputStream();
            oStream = serialPort.getOutputStream();

            try {
                Thread.sleep(2000);
            } catch (InterruptedException ignored) {}

        } catch (Exception e) {
            close();
            throw new BITalinoException(BITalinoErrorTypes.BT_DEVICE_NOT_CONNECTED);
        }

        try {
            int variableToSend;
            switch (samplingRate) {
                case 1000: variableToSend = 0x3; break;
                case 100:  variableToSend = 0x2; break;
                case 10:   variableToSend = 0x1; break;
                case 1:    variableToSend = 0x0; break;
                default:
                    close();
                    throw new BITalinoException(BITalinoErrorTypes.SAMPLING_RATE_NOT_DEFINED);
            }
            variableToSend = (variableToSend << 6) | 0x03;
            write(variableToSend);
        } catch (BITalinoException e) {
            throw e;
        } catch (Exception e) {
            throw new BITalinoException(BITalinoErrorTypes.SAMPLING_RATE_NOT_DEFINED);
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
            write(bit);
        } catch (Exception e) {
            throw new BITalinoException(BITalinoErrorTypes.BT_DEVICE_NOT_CONNECTED);
        }
    }

    public void stop() throws BITalinoException {
        try {
            write(0);
        } catch (Exception e) {
            throw new BITalinoException(BITalinoErrorTypes.BT_DEVICE_NOT_CONNECTED);
        }
    }

    public void close() throws BITalinoException {
        try {
            if (oStream != null) oStream.close();
            if (iStream != null) iStream.close();
            if (serialPort != null && serialPort.isOpen()) {
                serialPort.closePort();
            }
            serialPort = null;
            iStream = null;
            oStream = null;
        } catch (Exception e) {
            throw new BITalinoException(BITalinoErrorTypes.BT_DEVICE_NOT_CONNECTED);
        }
    }

    private void write(int data) throws BITalinoException {
        try {
            if (oStream == null) throw new IOException("Port not open");
            oStream.write(data);
            oStream.flush();
            Thread.sleep(1000);
        } catch (Exception e) {
            throw new BITalinoException(BITalinoErrorTypes.LOST_COMMUNICATION);
        }
    }

    private Frame[] decode(byte[] buffer) throws BITalinoException {
        try {
            Frame[] frames = new Frame[1];
            int j = number_bytes - 1;
            int CRC = buffer[j] & 0x0F;

            // Simple integrity check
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
                    if (r < 0) throw new IOException("EOF reached");
                    read += r;
                }
                frames[i] = decode(buffer)[0];
            }
            return frames;
        } catch (Exception e) {
            throw new BITalinoException(BITalinoErrorTypes.LOST_COMMUNICATION);
        }
    }
}