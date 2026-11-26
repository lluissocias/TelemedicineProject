<div align="center">

# NeuroMonitor — User Manual
### Operating Guide for Patients & Healthcare Professionals

**Version 1.0 — Epilepsy Telemonitoring Prototype**

</div>

> **Important Notice:** NeuroMonitor is an academic telemedicine prototype. All physiological readings and risk classifications are intended for educational demonstration and must not be used for real medical emergencies or clinical diagnosis.

---

## Table of Contents
1. [Part I: Patient Portal (`PatientLogic`)](#part-i-patient-portal-patientgui)
2. [Part II: Doctor Clinical Dashboard (`DoctorLogic`)](#part-ii-doctor-clinical-dashboard-doctorgui)
3. [Part III: Troubleshooting Common User Issues](#part-iii-troubleshooting-common-user-issues)

---

## Part I: Patient Portal (`PatientLogic`)

The **Patient Portal** allows patients to log daily epilepsy triggers and stream live ECG and motion telemetry to the hospital server.

### 1.1 Patient Authentication
1. Launch `PatientLogic`.
2. On the **Patient Authentication** screen, enter your assigned numeric **Patient ID** (e.g., `1` or `01` for `PATIENT_01`, `2` or `02` for `PATIENT_02`).
3. Click **Access Portal** (or press `Enter`). Non-numeric inputs are automatically rejected.

> *[Insert Screenshot 1: PatientGUI Login Screen]*

### 1.2 Submitting the Daily Symptom Diary (Quantified Self)
In **Section 1 (Daily Symptom Diary)**:
1. **Pre-seizure Aura:** Check *"Felt warning signs (aura)"* if prodromal symptoms occurred.
2. **Sleep Duration (hours):** Select hours slept during the previous night (`0.0` to `16.0` h, step `0.5`).
3. **Stress Level (1 - 5):** Adjust the slider from `1` (very low) to `5` (severe stress).
4. **Notes / Triggers:** Enter optional free-text observations (e.g., missed medication, flashing lights, fatigue).
5. Click **Send Symptoms to Hospital**. A confirmation banner appears at the top of the window confirming storage under a unique journal code (`JRN_PATIENT_XX_NNN`).

### 1.3 Recording Live Biosignal Telemetry
In **Section 2 (Live Biosignal Telemetry & Auto-Emergency Detection)**:
1. **Select Acquisition Source:**
    * **Simulated: Normal Resting Baseline (~72 BPM):** Generates synthetic resting ECG complexes and baseline triaxial accelerometer noise (`50 Hz`).
    * **Simulated: Tonic-Clonic Seizure Event (~135 BPM):** Generates synthetic ictal tachycardia (`~135 BPM`) combined with `5 Hz` rhythmic clonic tremor oscillations.
    * **Real BITalino Device (Bluetooth):** Connects to a paired BITalino Revolution unit (ECG on `A1`, Triaxial ACC on `A4–A6`). Ensure the device is powered on via its internal LiPo battery before starting.
2. **Start Recording:** Click **Start Recording**.
    * A unique session identifier (`SES_PATIENT_XX_<timestamp>`) is registered on the server.
    * The elapsed timer starts (`MM:SS`), and the **Live Signal Chart** plots real-time **ECG (mV)** (top, red) and **Accelerometer SVM ($g$)** (bottom, sky-blue).
    * A **11-second minimum recording lock** prevents premature termination before the 10-second sliding clinical detection window completes.
3. **Automatic Emergency Dispatch:**
    * Every 1 second, the client evaluates the trailing 10-second window. If both ictal tachycardia ($\text{HR} > 110\text{ BPM}$) and convulsive motor activity ($\sigma_{\text{SVM}} > 0.35\,g$) occur simultaneously, an `EMERGENCY` alert is automatically dispatched to `HospitalServer` and a red alert banner appears.
4. **Stop & Save Session:** Once the stop button unlocks (`Stop & Save Session`), click it to record the session end timestamp and return to idle state.
5. **Automatic Maximum Duration Limit (5 Minutes / 300 Seconds):** To prevent unintended continuous streaming, Bluetooth battery drain, and excessive database growth if a patient forgets to stop a session, recording automatically terminates and saves all acquired biosignal data to the Hospital Server once the 5-minute threshold (`05:00`) is reached, displaying a confirmation banner on the portal.
6. **Cancel False Alarm (I'm OK):** Remains inactive during normal monitoring and lights up in amber whenever an automatic seizure alert is triggered. If the patient is conscious and the alert was caused by vigorous non-epileptic movement (e.g., agitation or exercise), clicking this button opens a confirmation prompt; once confirmed, it resets the patient alert state, applies a 10-second cooldown, and automatically attaches a timestamped `[PATIENT SELF-REPORT]` clinical note to the active session.
    * **Note on Session Control:** Cancelling a false alarm does **not** stop the ongoing recording—telemetry streaming continues normally so any subsequent event can still be detected. To end the current session, switch acquisition modes, or start a new recording, the user must still click **Stop & Save Session** first.
> *[Insert Screenshot 2: PatientGUI Active Recording & Live Waveforms]*

### 1.4 Exiting the Portal
Click **Exit Patient Portal** in the bottom-right corner. If a recording is active past the 11-second minimum window, the application prompts for confirmation to save the session cleanly before sending `LOGOUT` and closing.

---

## Part II: Doctor Clinical Dashboard (`DoctorLogic`)

The **Doctor Clinical Dashboard** (styled in **Deep Navy & Royal Blue**) provides clinicians with remote access to patient records, interactive waveform analysis, live emergency alerts, clinical annotations, and PDF report generation.

### 2.1 Loading Patient Records
1. Launch `DoctorLogic`.
2. Enter the patient's numeric ID (e.g., `01`) in the **Patient ID (Number)** field and click **Load Patient Records**.
3. Two tables populate automatically:
    * **Patient Daily Symptoms & Clinical Journal:** Displays date, aura presence (highlighted in red if `YES`), sleep hours, stress level, and notes.
    * **Recorded Telemetry Sessions:** Lists all stored `Session ID` entries with `Start Time` and `End Time`.

### 2.2 Live Emergency Dispatch Monitor
* At the top of the dashboard, the **Clinical Telemetry Monitor** banner continuously polls the server every 2 seconds (`POLL_ALERT`).
* When a patient portal detects a seizure (`HIGH` risk), the banner turns **crimson red**, emits an audible alert, displays the patient ID, session ID, heart rate ($\text{BPM}$), and movement $\sigma_{\text{SVM}}$ ($g$), and automatically loads that patient's records.
* Click **Acknowledge Alert** once the dispatch has been reviewed.

> *[Insert Screenshot 3: DoctorGUI Live Crimson Seizure Dispatch Banner]*

### 2.3 Interactive Session Analysis & Waveform Viewer
1. Select any row in the **Recorded Telemetry Sessions** table and click **Analyze Selected Session**.
2. **Clinical Risk Classification Banner & Summary:**
    * **LOW RISK (Green):** Normal resting baseline ($\text{HR} \le 110\text{ BPM}$ and $\sigma_{\text{SVM}} \le 0.35\,g$).
    * **MODERATE RISK (Amber):** Isolated tachycardia or isolated motor agitation without concurrent seizure signature.
    * **HIGH RISK (Red):** Concurrent ictal tachycardia and convulsive tremor consistent with generalized tonic-clonic seizure activity.
3. **Interactive Biosignal Viewer Controls:**
    * **Zoom In / Out:** Click **Zoom +**, **Zoom -**, or **Reset** in the chart toolbar, or scroll the **mouse wheel** directly over the waveform canvas.
    * **Pan / Scroll:** Drag the waveform horizontally with the mouse or use the **bottom horizontal scrollbar** to inspect specific time intervals.
    * **Sample Inspector:** Move the cursor across the traces to display a vertical crosshair and exact sample readout (`t` in seconds, `ECG` in $\text{mV}$, and `SVM` in $g$).

> *[Insert Screenshot 4: DoctorGUI Zoomed ECG/SVM Waveform & Crosshair Inspector]*

### 2.4 Adding Clinical Annotations & Exporting PDF Reports
1. **Add Clinical Annotation:** With a session selected, click **Add Clinical Annotation**, enter your medical observation, and confirm. Annotations are stored in `clinical_notes` with a timestamp without altering raw biosignal samples.
2. **Export Clinical Report (.pdf):** After analyzing a session, click **Export Clinical Report (.pdf)**, confirm medical authorization, and choose the destination file path to save a formatted `.pdf` report for the Electronic Health Record (EHR).

---

## Part III: Troubleshooting Common User Issues

| Symptom | Cause | Resolution |
| :--- | :--- | :--- |
| **"Cannot reach Hospital Server"** | `HospitalServer` is not running or `server.host`/`server.port` mismatch. | Start `HospitalServer` first and verify `config.properties`. |
| **"No paired BITalino device found"** | Bluetooth is off or BITalino is not paired with the OS. | Pair `BITalino-XX-XX` (PIN `1234`) in OS Bluetooth settings or use Simulated Mode. |
| **Stop button disabled during recording** | Minimum 11-second clinical detection window is active. | Wait until the countdown reaches `0s` so the 10-second sliding window completes. |
| **Patient ID rejected** | Letters or special symbols entered in ID field. | Enter numeric digits only (e.g., `01`, `02`, `15`). |