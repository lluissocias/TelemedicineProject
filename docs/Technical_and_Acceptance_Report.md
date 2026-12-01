# Technical Documentation & Acceptance Test Report

**Project:** NeuroMonitor — Remote Patient Monitoring System (Telemedicine Prototype)  
**Course:** Telemedicine

---

## 1. Clinical Scenario & System Overview

### 1.1 Selected Chronic Condition & Rationale
- **Selected Condition:** Generalized Tonic-Clonic Epilepsy.
- **Clinical & Technical Rationale:** Patients affected by generalized tonic-clonic epilepsy require continuous remote monitoring of both autonomic and motor parameters outside clinical facilities to detect acute ictal events and track prodromal triggers. Using a **BITalino** wearable board, NeuroMonitor acquires real-time Electrocardiogram (`ECG`) and Accelerometer (`ACC`) signals and evaluates them via a 10-second sliding-window detection engine (`SignalProcessor`, `SeizureReport`) alongside daily self-reported symptom diaries (aura presence, sleep hours, stress levels, and trigger notes) to support timely physician intervention and reduce false alarms.

### 1.2 System Requirements & Prerequisites
- **Java Version:** Java SE 17 or higher.
- **Build Tool:** Apache Maven 3.8+ (dependencies managed in `pom.xml`).
- **Database Engine:** SQLite 3 (`org.xerial:sqlite-jdbc:3.45.1.0`), persisted locally in `hospital.db` using Write-Ahead Logging (`WAL`) mode.
- **Serial Communication Library:** `com.fazecast:jSerialComm:2.11.2` for cross-platform Bluetooth Serial Port Profile (SPP) connectivity.
- **Hardware:** BITalino board connected via Bluetooth SPP (or built-in synthetic resting/seizure signal generators for multi-client testing).
- **Supported Operating Systems:** macOS, Windows 10/11, and Linux with Bluetooth SPP support.

---

## 2. System Architecture

The system implements a **multi-threaded Client-Server architecture** over TCP/IP sockets, organized into five cohesive Java packages:

```text
+-----------------------+       TCP/IP Socket       +---------------------------+
|    Patient Client     | <-----------------------> |      Hospital Server      |
|  (PatientGUI +        |     Newline-Delimited     |   (HospitalServer +       |
|   PatientLogic +      |   Application Protocol    |    ConfigLoader)          |
|   SignalProcessor +   |   (UTF-8, ';' separated)  |             |             |
|   BITalino)           |                           |             v             |
+-----------------------+                           |     DatabaseManager       |
                                                    |   (SQLite: hospital.db)   |
+-----------------------+       TCP/IP Socket       |             ^             |
|     Doctor Client     | <-----------------------> |             |             |
|  (DoctorGUI +         |                           +---------------------------+
|   DoctorLogic)        |
+-----------------------+
```

### 2.1 Package & Component Breakdown
- **`hardware` (`BITalino`, `Frame`, `BITalinoException`, `BITalinoErrorTypes`):** Low-level Bluetooth SPP driver responsible for discovering paired BITalino ports, opening serial connections at `115200` baud, configuring analog channels, setting sampling rates, and reading raw 10-bit ADC frames.
- **`processing` (`SignalProcessor`, `ProcessedSample`, `SeizureReport`):** Converts raw ADC counts into calibrated physical units (`mV` for ECG, `g` for triaxial acceleration and Signal Vector Magnitude `SVM`), detects R-peaks with a `300 ms` refractory period to estimate heart rate (`BPM`), computes movement dispersion (`stdDevSvm`), and classifies seizure risk (`LOW`, `MODERATE`, `HIGH`).
- **`logic` (`PatientLogic`, `DoctorLogic`):** Manages client-side business logic, numeric patient ID formatting (`PATIENT_XX`), 10-second sliding-window evaluation, session duration limits (`11 s` minimum lock, `300 s` maximum auto-stop), false-alarm cooldowns, PDF report generation, and TCP protocol serialization.
- **`gui` (`PatientGUI`, `DoctorGUI`):** Java Swing interfaces providing real-time dual-waveform plots (`LiveSignalChartPanel`), interactive zoom/pan/crosshair waveform inspection (`SignalChartPanel`), daily symptom forms, live emergency dispatch banners, and clinical annotation tools.
- **`server` (`HospitalServer`, `DatabaseManager`, `ConfigLoader`):** Multi-threaded TCP server using a cached thread pool (`ExecutorService`) to serve concurrent patient and physician sockets, an authenticated administrator console (`SHA-256`), and thread-safe SQLite persistence.

### 2.2 External Configuration (`config.properties`)
All deployment parameters are loaded externally by `ConfigLoader` from `config.properties` without requiring source code changes or recompilation:
- `server.host` / `server.port`: Server IP/hostname and TCP listening port (default `localhost:9000`).
- `db.path`: Path to the SQLite database file (default `hospital.db`).
- `bitalino.port` / `bitalino.sampling.hz`: Bluetooth serial port (`auto` for automatic discovery) and sampling frequency (`100` Hz).
- `admin.password.hash`: Lowercase hexadecimal **SHA-256** digest of the administrator shutdown password (never stored in plaintext or hardcoded in source code).

---

## 3. Application Communication Protocol

### 3.1 Transport & Framing Rules
- **Transport Layer:** TCP/IP (`java.net.ServerSocket` and `java.net.Socket`).
- **Character Encoding:** UTF-8 (`StandardCharsets.UTF_8`).
- **Message Boundaries:** **Newline-delimited (`\n`)** ASCII/UTF-8 text frames. Single-line requests receive either a single-line acknowledgment/error or a multi-line response terminated by an explicit end marker (`END_PATIENTS`, `END_JOURNALS`, `END_SESSIONS`, `END_SIGNALS`, `END_CLINICAL_NOTES`).
- **Field Delimiter & Sanitization:** Fields are separated by semicolons (`;`). Free-text fields (diary notes and clinical comments) are sanitized on the client (`;` replaced with `,`, line breaks replaced with spaces) to prevent frame corruption.

### 3.2 Supported Commands & Responses

| Direction | Command Format | Description | Server Response |
| :--- | :--- | :--- | :--- |
| **Patient -> Server** | `SYMPTOMS;patientId;entryDate;aura;sleepHours;stressLevel;notes` | Submits daily symptom diary entry | `ACK_SYMPTOMS;JRN_PATIENT_XX_NNN` |
| **Patient -> Server** | `START_SESSION;patientId;sessionId;startTime` | Registers a new telemetry session | `ACK_START_SESSION` |
| **Patient -> Server** | `DATA;patientId;sessionId;elapsedMs;seq;accX;accY;accZ;ecgRaw` | Streams one acquired biosignal sample | `ACK_DATA` |
| **Patient -> Server** | `END_SESSION;patientId;sessionId;endTime` | Records session termination timestamp | `ACK_END_SESSION` |
| **Patient -> Server** | `EMERGENCY;patientId;sessionId;alertTime;bpm;stdDevSvm` | Dispatches automatic high-risk seizure alert | `ACK_EMERGENCY` |
| **Patient -> Server** | `LOGOUT;patientId` | Logs graceful closure of patient portal | `ACK_LOGOUT` |
| **Doctor -> Server** | `GET_PATIENTS` | Lists all distinct patient IDs in database | `PATIENT_ROW;...` -> `END_PATIENTS` |
| **Doctor -> Server** | `GET_JOURNALS;patientId` | Retrieves symptom diary entries for patient | `JOURNAL_ROW;...` -> `END_JOURNALS` |
| **Doctor -> Server** | `GET_SESSIONS;patientId` | Retrieves telemetry sessions for patient | `SESSION_ROW;...` -> `END_SESSIONS` |
| **Doctor -> Server** | `GET_SIGNALS;sessionId` | Retrieves raw biosignal samples for session | `SIGNAL_ROW;...` -> `END_SIGNALS` |
| **Doctor / Patient -> Server** | `ADD_CLINICAL_NOTE;patientId;sessionId;noteTime;comment` | Appends timestamped clinical or false-alarm note | `ACK_CLINICAL_NOTE` |
| **Doctor -> Server** | `GET_CLINICAL_NOTES;sessionId` | Retrieves clinical annotations for session | `NOTE_ROW;...` -> `END_CLINICAL_NOTES` |
| **Doctor -> Server** | `POLL_ALERT` | Polls and acknowledges oldest pending alert | `ALERT_FOUND;...` or `NO_ALERT` |

### 3.3 Fault Tolerance & Error Handling
- **Malformed or Unsupported Messages:** Unrecognized commands or truncated payloads return `ERR_UNKNOWN_COMMAND` or specific format errors (`ERR_INVALID_SYMPTOMS_FORMAT`, `ERR_INVALID_DATA`, `ERR_MALFORMED_GET_*`) without closing valid connections or affecting other threads.
- **Unexpected Client Disconnection:** If a client terminates abruptly (`EOF` or `IOException`), `ClientHandler` catches the exception, decrements `activeClients`, closes the socket cleanly, and preserves all previously stored database records.
- **BITalino Disconnection:** If Bluetooth communication fails mid-session (`BITalinoException`), `PatientLogic` notifies the patient via a GUI banner, closes the serial port cleanly, and sends `END_SESSION` so previously streamed samples remain intact.

---

## 4. Data Acquisition & Persistence Model

### 4.1 Physiological Acquisition Strategy
- **Hardware Channels & Sampling Rate:**
    - **ECG (`A2`, channel index `1`):** Converted from 10-bit ADC (`0–1023`) to millivolts using `V_ECG = (((ADC / 1023) * 3.3 - 1.65) / 1100) * 1000 mV`.
    - **Accelerometer (`A5`, channel index `4`):** Converted to gravitational units (`g`) using `a_g = 2 * ((ADC - 408) / (616 - 408)) - 1`, from which the 3D Signal Vector Magnitude `SVM = sqrt(ax^2 + ay^2 + az^2)` is computed.
    - **Sampling Frequency:** `100 Hz` for real BITalino hardware (`50 Hz` in synthetic simulation mode).
- **Transmission & Storage Strategy:** Raw ADC values (`acc_x`, `acc_y`, `acc_z`, `ecg_raw`) are transmitted per sample with `sessionId`, sequence number (`seq`), and `elapsedMs` for lossless archival and offline doctor inspection, while real-time physical conversions and 10-second sliding-window seizure classification run locally on the client to trigger immediate `EMERGENCY` alerts when `HR >= 100 BPM` and `stdDevSvm > 0.35 g`.
- **Session Lifecycle:** Each session receives a unique identifier (`SES_PATIENT_XX_<timestamp>`). Sessions must run at least `11 s` so the 10-second sliding window completes, and automatically terminate and save at `300 s` (`5 minutes`) unless stopped earlier by the patient.

### 4.2 Relational Database Schema (`hospital.db`)
Managed by `DatabaseManager` in SQLite `WAL` mode with a `5000 ms` busy timeout and indexed foreign keys:

1. **`journals`:** Stores `id` (PK), `journal_code` (`JRN_PATIENT_XX_NNN`), `patient_id`, `entry_date`, `aura`, `sleep_hours`, `stress_level`, and `notes`.
2. **`sessions`:** Stores `session_id` (PK), `patient_id`, `start_time`, and `end_time`.
3. **`biosignals`:** Stores `id` (PK), `session_id` (FK), `elapsed_ms`, `seq`, `acc_x`, `acc_y`, `acc_z`, and `ecg_raw`.
4. **`alerts`:** Stores `id` (PK), `patient_id`, `session_id`, `alert_time`, `bpm`, `std_dev_svm`, and `acknowledged` flag (`0`/`1`).
5. **`clinical_notes`:** Stores `id` (PK), `patient_id`, `session_id`, `note_time`, and `doctor_comment` (kept separate from `biosignals` so raw clinical measurements remain immutable).

---

## 5. Minimum Required Acceptance Tests

All mandatory acceptance tests were verified using automated JUnit 5 test suites (`HospitalServerTest`, `DatabaseManagerTest`, `SignalProcessorTest`, `PatientLogicTest`, `DoctorLogicTest`, `ConfigLoaderTest`) and live end-to-end runs with the BITalino device.

| # | Test Scenario | Expected Behavior | Observed Result | Status |
| :-: | :--- | :--- | :--- | :-: |
| **1** | **Normal connection** | Patient client connects to the hospital server over TCP/IP and receives confirmation. | TCP socket connected to `localhost:9000`; server spawned `ClientHandler` thread and returned `ACK_*` responses. | **PASS** |
| **2** | **BITalino acquisition** | Approved signals are acquired from a real BITalino board with documented channels, frequency, and units. | BITalino connected via Bluetooth SPP at `100 Hz`; ECG (`mV`) and ACC (`g`) were acquired, calibrated, and plotted live. | **PASS** |
| **3** | **Data submission** | Self-reported symptoms and physiological measurements are transmitted and stored accurately. | `SYMPTOMS` and `DATA` frames were persisted in `journals` and `biosignals` with exact patient/session IDs and timestamps. | **PASS** |
| **4** | **Two patients simultaneous** | Two independent patient clients connect concurrently and exchange messages without interference. | `HospitalServer` handled both sockets concurrently on separate pool threads with zero locking or data collision. | **PASS** |
| **5** | **Client disconnects** | Disconnecting one patient client does not crash the server or interrupt other active sessions. | Server caught client socket disconnection, decremented `activeClients`, and continued serving active clients uninterrupted. | **PASS** |
| **6** | **Invalid patient input** | Invalid, empty, or out-of-range inputs are rejected with a clear error message. | Client rejected non-numeric patient IDs; server rejected malformed messages with `ERR_*` responses. | **PASS** |
| **7** | **BITalino disconnects** | Hardware disconnection is detected, reported to the user, and handled cleanly without data loss. | `BITalinoException` caught; GUI alerted the patient, stopped recording safely, and preserved previously saved samples. | **PASS** |
| **8** | **Server unavailable** | Launching or submitting from the patient client while the server is offline reports the error cleanly. | `IOException`/`ConnectException` caught; GUI displayed a clear `"Cannot reach Hospital Server"` error banner without crashing. | **PASS** |
| **9** | **Administrator shutdown** | Server verifies admin credentials, reports active client count, asks confirmation if clients remain, and shuts down cleanly. | Admin console validated SHA-256 password hash, displayed `activeClients`, requested `yes/no` confirmation, closed sockets, and exited. | **PASS** |
| **10** | **Application restart** | After restarting the server and clients, previously stored patient data and sessions remain accessible. | Upon restart, `DatabaseManager` reloaded `hospital.db`; `DoctorGUI` displayed all prior diaries, sessions, signals, and notes. | **PASS** |
| **11** | **Multiple-patient data separation** | Data submitted under different patient IDs remain strictly associated with the right patient and session. | Querying `PATIENT_01` and `PATIENT_02` via `DoctorGUI` and SQLite confirmed complete isolation between patient records. | **PASS** |

---

## 6. Known Limitations & Future Improvements

- **Transport Layer Encryption:** Communication currently uses standard TCP sockets; upgrading to TLS (`SSLSocket`) with certificate validation would secure patient telemetry over untrusted networks.
- **Automatic Bluetooth Reconnection:** If the BITalino device goes out of Bluetooth range, the current session closes cleanly rather than attempting automatic background reconnection.
- **Educational Scope:** In accordance with course guidelines, NeuroMonitor is an academic telemedicine prototype and is not intended for clinical diagnosis or real medical emergencies.
- **Built-in Signal Simulators:** The synthetic resting and seizure generators in `PatientGUI` are provided solely for reproducible acceptance testing (e.g., concurrent multi-patient simulation and threshold validation) and would be removed in a production patient release, leaving exclusively real-time hardware acquisition.