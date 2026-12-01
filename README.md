<div align="center">

# NeuroMonitor
### Distributed Java Telemedicine Prototype for Generalized Tonic-Clonic Epilepsy

**Course:** Telemedicine  
**Group 5:** Giada Ozzello, Lluís Socías Munar, Juan Gonzalez Gallego

</div>

> **Disclaimer:** NeuroMonitor is an academic telemedicine prototype intended strictly for educational demonstration and is not certified for clinical diagnosis or real medical emergencies.

---

## 1. Project Overview

**NeuroMonitor** is a distributed, multi-threaded Java telemedicine prototype designed to support remote monitoring of patients affected by generalized tonic-clonic epilepsy. The system integrates subjective patient self-reporting (Quantified Self daily symptom diary) with real-time physiological biosignal acquisition from a **BITalino** wearable board (On-board Accelerometer + Electrocardiogram) and an automated 10-second sliding-window seizure detection engine with post-alert false-positive cancellation.

### Core Applications
1. **`HospitalServer` (`server.HospitalServer`)**: Multi-threaded TCP/IP server managing concurrent patient/physician connections, SQLite persistence (`hospital.db` in WAL mode), emergency dispatch queuing, and an authenticated administrator console (`SHA-256`).
2. **`PatientGUI` (`gui.PatientGUI` / `logic.PatientLogic`)**: Patient portal featuring numeric ID authentication, daily symptom logging (`JRN_PATIENT_XX_NNN`), live ECG & Accelerometer Signal Vector Magnitude ($\text{SVM}$) visualization, simulated normal/seizure signal generators, real BITalino Bluetooth streaming, automatic emergency dispatch, and a confirmed **Cancel False Alarm (I'm OK)** control that logs a `[PATIENT SELF-REPORT]` clinical annotation if an alert was triggered by sudden non-ictal movement.
3. **`DoctorGUI` (`gui.DoctorGUI` / `logic.DoctorLogic`)**: Clinical dashboard enabling physicians to inspect patient diaries, review recorded telemetry sessions, zoom/pan/measure biosignal waveforms (including a dedicated Full-Screen Viewer), receive live emergency dispatch banners, append timestamped clinical annotations, and export official `.pdf` clinical reports.

---

## 2. System Requirements & Dependencies

- **Java Development Kit (JDK):** Java 17 or higher (tested on JDK 21 and JDK 27).
- **Build System:** Apache Maven (`pom.xml` included).
- **Operating Systems:** macOS, Windows, or Linux with Bluetooth Serial Port Profile (SPP) support for BITalino.
- **External Libraries (managed via Maven):**
  - `org.xerial:sqlite-jdbc:3.45.1.0` (Embedded SQLite database engine)
  - `com.fazecast:jSerialComm:2.11.2` (Cross-platform Bluetooth serial communication for BITalino)
  - `org.slf4j:slf4j-api:1.7.36` & `slf4j-simple:1.7.36` (Logging)
- **Hardware Configuration (BITalino Board Kit):**
  - **Channel `A2` (index `1`):** Electrocardiogram (ECG) sensor ($\text{mV}$)
  - **Channel `A5` (index `4`):** On-board Accelerometer ($\text{ACC}$ in $g$, mapped to $Z$-axis baseline in $\text{SVM}$)
  - **Sampling Frequency:** `100 Hz` (configurable in `config.properties`; simulated mode runs at `50 Hz`).

---

## 3. Build & Execution Instructions

All applications read their connection and hardware settings from `config.properties` in the project root directory without requiring source code modifications.

### 3.1 Compile the Project
```bash
mvn clean test-compile
```

### 3.2 Launch the Applications (in separate terminals)
1. **Start the Hospital Server first:**
   ```bash
   mvn exec:java -Dexec.mainClass="server.HospitalServer"
   ```
2. **Start one or more Patient Portals:**
   ```bash
   mvn exec:java -Dexec.mainClass="gui.PatientGUI"
   ```
3. **Start the Doctor Clinical Dashboard:**
   ```bash
   mvn exec:java -Dexec.mainClass="gui.DoctorGUI"
   ```

---

## 4. Documentation Index

- **[Patient User Manual](docs/Patient_User_Manual.md):** Operating instructions for patient authentication, daily symptom logging, BITalino ECG electrode placement, and live telemetry recording.
- **[Doctor User Manual](docs/Doctor_User_Manual.md):** Operating instructions for loading patient records, monitoring live emergency alerts, analyzing waveforms, adding annotations, and exporting PDF reports.
- **[Administrator Manual](docs/Administrator_Manual.md):** Server deployment, `config.properties` reference, SHA-256 password generation, and controlled shutdown procedures.
- **[Technical Documentation & Acceptance Test Report](docs/Technical_and_Acceptance_Report.md):** System architecture, TCP application protocol specification, database schema, and completed acceptance test results.