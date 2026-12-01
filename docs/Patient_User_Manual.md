<div align="center">

# NeuroMonitor — Patient User Manual
### Operating Guide for the Patient Portal (`gui.PatientGUI`)

**Version 1.0 — Epilepsy Telemonitoring Prototype**

</div>

> **Important Notice:** NeuroMonitor is an academic telemedicine prototype. All physiological readings and risk classifications are intended for educational demonstration and must not be used for real medical emergencies or clinical diagnosis.

---

## Table of Contents
1. [Patient Authentication](#1-patient-authentication)
2. [Submitting the Daily Symptom Diary (Quantified Self)](#2-submitting-the-daily-symptom-diary-quantified-self)
3. [Hardware Setup & ECG Electrode Placement](#3-hardware-setup--ecg-electrode-placement)
4. [Recording Live Biosignal Telemetry](#4-recording-live-biosignal-telemetry)
5. [Exiting the Portal](#5-exiting-the-portal)
6. [Troubleshooting Patient Portal Issues](#6-troubleshooting-patient-portal-issues)

---

## 1. Patient Authentication
1. Launch the Patient Portal (`gui.PatientGUI`).
2. On the **Patient Authentication** screen, enter your assigned numeric **Patient ID** (e.g., `1` or `01` for `PATIENT_01`, `2` or `02` for `PATIENT_02`).
3. Click **Access Portal** (or press `Enter`). Non-numeric inputs are automatically rejected.

---

## 2. Submitting the Daily Symptom Diary (Quantified Self)
In **Section 1 (Daily Symptom Diary)**:
1. **Pre-seizure Aura:** Check *"Felt warning signs (aura)"* if prodromal symptoms occurred.
2. **Sleep Duration (hours):** Select hours slept during the previous night (`0.0` to `16.0` h, step `0.5`).
3. **Stress Level (1 - 5):** Adjust the slider from `1` (very low) to `5` (severe stress).
4. **Notes / Triggers:** Enter optional free-text observations (e.g., missed medication, flashing lights, fatigue).
5. Click **Send Symptoms to Hospital**. A confirmation banner appears at the top of the window confirming storage under a unique journal code (`JRN_PATIENT_XX_NNN`).

---

## 3. Hardware Setup & ECG Electrode Placement
Before starting a real BITalino acquisition session, ensure the board is powered on via its internal LiPo battery and paired with your computer via Bluetooth. Place three pre-gelled Ag/AgCl electrodes on the patient's upper left chest in a tight triangular configuration (following official BITalino ECG guidelines to minimize motion artifacts):
- **I (White / `IN-`):** Negative electrode placed just below the left clavicle.
- **J (Black / `REF`):** Reference electrode placed near the lower-left sternal border.
- **K (Red / `IN+`):** Positive electrode placed below the left pectoral muscle.

![BITalino ECG Electrode Placement](images/ecg_electrode_placement.png)

---

## 4. Recording Live Biosignal Telemetry
In **Section 2 (Live Biosignal Telemetry & Auto-Emergency Detection)**:
1. **Select Acquisition Source:**
    - **Simulated: Normal Resting Baseline (~72 BPM):** Generates synthetic resting ECG complexes and baseline accelerometer noise (`50 Hz`).
    - **Simulated: Tonic-Clonic Seizure Event (~135 BPM):** Generates synthetic ictal tachycardia (`~135 BPM`) combined with `5 Hz` rhythmic clonic tremor oscillations.
    - **Real BITalino Device (Bluetooth):** Connects to a paired BITalino unit (`100 Hz`, ECG on channel `A2`, Accelerometer on channel `A5`).
2. **Start Recording:** Click **Start Recording**.
    - A unique session identifier (`SES_PATIENT_XX_<timestamp>`) is registered on the server.
    - The elapsed timer starts (`MM:SS`), and the **Live Signal Chart** plots real-time **ECG (mV)** (top, red) and **Accelerometer SVM (g)** (bottom, sky-blue).
    - An **11-second minimum recording lock** prevents premature termination before the 10-second sliding clinical detection window completes.
3. **Automatic Emergency Dispatch:**
    - Every 1 second, the client evaluates the trailing 10-second window. If both ictal tachycardia (`HR >= 100 BPM`) and convulsive motor activity (`stdDevSvm > 0.35 g`) occur simultaneously, an `EMERGENCY` alert is automatically dispatched to `HospitalServer` and a red alert banner appears.
4. **Stop & Save Session:** Once the stop button unlocks (**Stop & Save Session**), click it to record the session end timestamp and return to idle state.
5. **Automatic Maximum Duration Limit (5 Minutes / 300 Seconds):** To prevent unintended continuous streaming, Bluetooth battery drain, and excessive database growth if a patient forgets to stop a session, recording automatically terminates and saves all acquired biosignal data to the Hospital Server once the 5-minute threshold (`05:00`) is reached, displaying a confirmation banner on the portal.
6. **Cancel False Alarm (I'm OK):** Remains inactive during normal monitoring and lights up in amber whenever an automatic seizure alert is triggered. If the patient is conscious and the alert was caused by vigorous non-epileptic movement (e.g., agitation or exercise), clicking this button opens a confirmation prompt; once confirmed, it resets the patient alert state, applies a 10-second cooldown, and automatically attaches a timestamped `[PATIENT SELF-REPORT]` clinical note to the active session.
    - **Note on Session Control:** Cancelling a false alarm does **not** stop the ongoing recording—telemetry streaming continues normally so any subsequent event can still be detected. To end the current session, switch acquisition modes, or start a new recording, the user must still click **Stop & Save Session** first.
> **Note on Simulated Modes:** The *Simulated: Normal Resting Baseline* and *Simulated: Tonic-Clonic Seizure Event* options are included strictly for academic demonstration, multi-client concurrency testing, and seizure-alert verification without requiring physical hardware or inducing pathological states. In a real-world clinical deployment, only the physical wearable acquisition mode (`Real BITalino Device`) would be exposed to the patient.
---

## 5. Exiting the Portal
Click **Exit Patient Portal** in the bottom-right corner. If a recording is active past the 11-second minimum window, the application prompts for confirmation to save the session cleanly before sending `LOGOUT` and closing.

---

## 6. Troubleshooting Patient Portal Issues

| Symptom | Cause | Resolution |
| :--- | :--- | :--- |
| **"Cannot reach Hospital Server"** | `HospitalServer` is not running or `server.host`/`server.port` mismatch. | Start `HospitalServer` first and verify `config.properties`. |
| **"No paired BITalino device found"** | Bluetooth is off or BITalino is not paired with the OS. | Pair `BITalino-XX-XX` (PIN `1234`) in OS Bluetooth settings or use Simulated Mode. |
| **Stop button disabled during recording** | Minimum 11-second clinical detection window is active. | Wait until the countdown reaches `0s` so the 10-second sliding window completes. |
| **Patient ID rejected** | Letters or special symbols entered in ID field. | Enter numeric digits only (e.g., `01`, `02`, `15`). |