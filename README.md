<div align="center">

# NeuroMonitor
### Remote Epilepsy Telemonitoring System (Client-Server Java Prototype)

**Decision Support Systems & Telemedicine Practice — Group 5 (Epilepsy)**  
*Universidad San Pablo CEU — Academic Year 2026/2027*

</div>

> **Educational & Clinical Disclaimer:**  
> This application is an academic and educational prototype developed solely for biomedical engineering coursework. It is **not** a certified medical device and is **not** intended for clinical diagnosis, therapeutic decision-making, or real patient management.

---

## 1. Project Overview

**NeuroMonitor** is a distributed, multi-threaded Java telemedicine prototype designed to support remote monitoring of patients affected by generalized tonic-clonic epilepsy. The system integrates subjective patient self-reporting (Quantified Self daily symptom diary) with real-time physiological biosignal acquisition from a **BITalino** wearable board (3-axis Accelerometer + Electrocardiogram) and an automated 10-second sliding-window seizure detection engine.

### Core Applications
1. **`HospitalServer` (`server.HospitalServer`)**: Multi-threaded TCP/IP server managing concurrent patient/physician connections, SQLite persistence (`hospital.db` in WAL mode), emergency dispatch queuing, and an authenticated administrator console (`SHA-256`).
2. **`PatientGUI` (`ui.PatientGUI`)**: Teal/Sky-Blue patient portal featuring numeric ID authentication, daily symptom logging (`JRN_PATIENT_XX_NNN`), live ECG & Accelerometer Signal Vector Magnitude ($\text{SVM}$) visualization, simulated normal/seizure signal generators, real BITalino Bluetooth streaming, and automatic emergency dispatch.
3. **`DoctorGUI` (`ui.DoctorGUI`)**: Deep-Navy clinical dashboard enabling physicians to inspect patient diaries, review recorded telemetry sessions, zoom/pan/measure biosignal waveforms, receive live emergency dispatch banners, append timestamped clinical annotations, and export official `.pdf` clinical reports.

---

## 2. System Requirements & Dependencies

* **Java Development Kit (JDK):** Java 17 or higher (tested on JDK 21 / JDK 27).
* **Build System:** Apache Maven (`pom.xml` included).
* **Operating Systems:** macOS, Windows, or Linux with Bluetooth Serial Port Profile (SPP) support for BITalino.
* **External Libraries (managed via Maven):**
    * `org.xerial:sqlite-jdbc:3.45.1.0` (Embedded SQLite database engine)
    * `com.fazecast:jSerialComm:2.11.2` (Cross-platform Bluetooth serial communication for BITalino)
    * `org.slf4j:slf4j-api:1.7.36` & `slf4j-simple:1.7.36` (Logging)
* **Hardware Configuration (BITalino Revolution):**
    * **Channel `A1` (index `0`):** Electrocardiogram (ECG) sensor ($\text{mV}$)
    * **Channels `A4, A5, A6` (indices `3, 4, 5`):** Triaxial Accelerometer ($X, Y, Z$ in $g$)
    * **Sampling Frequency:** `100 Hz` (configurable in `config.properties`; simulated mode runs at `50 Hz`).

---

## 3. Project Directory Structure

```text
TelemedicinePractice/
├── pom.xml                          # Maven dependencies and build configuration
├── config.properties                # External runtime configuration (no code edits required)
├── hospital.db                      # SQLite relational database (auto-generated on startup)
├── README.md                        # Project overview and quickstart guide
├── docs/
│   ├── User_Manual.md               # Patient & Doctor operating instructions
│   ├── Administrator_Manual.md      # Server configuration, console & maintenance guide
│   └── Technical_and_Acceptance_Report.md # Architecture, protocol & test verification
└── src/main/java/
    ├── hardware/                    # BITalino Java SDK & error definitions
    ├── processing/
    │   └── SignalProcessor.java     # ADC-to-physical conversion, SVM, BPM & risk engine
    ├── server/
    │   ├── ConfigLoader.java        # External properties & SHA-256 security loader
    │   ├── DatabaseManager.java     # SQLite schema & WAL concurrency manager
    │   └── HospitalServer.java      # Multi-threaded TCP server & Admin console
    ├── ui/
    │   ├── PatientGUI.java          # Patient telemonitoring desktop interface
    │   └── DoctorGUI.java           # Physician clinical analysis dashboard
    └── tests/
        ├── TestDatabase.java        # Standalone SQLite inspection utility
        └── TestAnalysis.java        # Standalone per-session clinical analysis utility