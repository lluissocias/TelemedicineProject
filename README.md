## 1. Project Overview

**NeuroMonitor** is a distributed, multi-threaded Java telemedicine prototype designed to support remote monitoring of patients affected by generalized tonic-clonic epilepsy. The system integrates subjective patient self-reporting (Quantified Self daily symptom diary) with real-time physiological biosignal acquisition from a **BITalino** wearable board (On-board Accelerometer + Electrocardiogram) and an automated 10-second sliding-window seizure detection engine with post-alert false-positive cancellation.

### Core Applications
1. **`HospitalServer` (`server.HospitalServer`)**: Multi-threaded TCP/IP server managing concurrent patient/physician connections, SQLite persistence (`hospital.db` in WAL mode), emergency dispatch queuing, and an authenticated administrator console (`SHA-256`).
2. **`PatientGUI` (`ui.PatientGUI`)**: Patient portal featuring numeric ID authentication, daily symptom logging (`JRN_PATIENT_XX_NNN`), live ECG & Accelerometer Signal Vector Magnitude ($\text{SVM}$) visualization, simulated normal/seizure signal generators, real BITalino Bluetooth streaming, automatic emergency dispatch, and a confirmed **Cancel False Alarm (I'm OK)** control that logs a `[PATIENT SELF-REPORT]` clinical annotation if an alert was triggered by sudden non-ictal movement.
3. **`DoctorGUI` (`ui.DoctorGUI`)**: Clinical dashboard enabling physicians to inspect patient diaries, review recorded telemetry sessions, zoom/pan/measure biosignal waveforms (including a dedicated Full-Screen Viewer), receive live emergency dispatch banners, append timestamped clinical annotations, and export official `.pdf` clinical reports.

---

## 2. System Requirements & Dependencies

- **Java Development Kit (JDK):** Java 17 or higher.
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