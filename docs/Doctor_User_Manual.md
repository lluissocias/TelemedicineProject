<div align="center">

# NeuroMonitor — Doctor User Manual
### Operating Guide for the Clinical Dashboard (`gui.DoctorGUI`)

**Version 1.0 — Epilepsy Telemonitoring Prototype**

</div>

> **Important Notice:** NeuroMonitor is an academic telemedicine prototype. All physiological readings and risk classifications are intended for educational demonstration and must not be used for real medical emergencies or clinical diagnosis.

---

## Table of Contents
1. [Loading Patient Records](#1-loading-patient-records)
2. [Live Emergency Dispatch Monitor](#2-live-emergency-dispatch-monitor)
3. [Interactive Session Analysis & Waveform Viewer](#3-interactive-session-analysis--waveform-viewer)
4. [Adding Clinical Annotations & Exporting PDF Reports](#4-adding-clinical-annotations--exporting-pdf-reports)
5. [Troubleshooting Clinical Dashboard Issues](#5-troubleshooting-clinical-dashboard-issues)

---

## 1. Loading Patient Records
1. Launch the Doctor Clinical Dashboard (`gui.DoctorGUI`).
2. Enter the patient's numeric ID (e.g., `01`) in the **Patient ID (Number)** field and click **Load Patient Records**.
3. Two tables populate automatically:
    - **Patient Daily Symptoms & Clinical Journal:** Displays date, aura presence (highlighted in red if `YES`), sleep hours, stress level, and notes.
    - **Recorded Telemetry Sessions:** Lists all stored `Session ID` entries with `Start Time` and `End Time`.

---

## 2. Live Emergency Dispatch Monitor
- At the top of the dashboard, the **Clinical Telemetry Monitor** banner continuously polls the server every 2 seconds (`POLL_ALERT`).
- When a patient portal detects a seizure (`HIGH` risk), the banner turns **red**, displays the patient ID, session ID, heart rate (`BPM`), and movement dispersion (`stdDevSvm` in `g`), and automatically loads that patient's records.
- Click **Acknowledge Alert** once the dispatch has been reviewed.

---

## 3. Interactive Session Analysis & Waveform Viewer
1. Select any row in the **Recorded Telemetry Sessions** table and click **Analyze Selected Session**.
2. **Clinical Risk Classification Banner & Summary:**
    - **LOW RISK (Green):** Normal resting baseline (`HR < 100 BPM` and `stdDevSvm <= 0.35 g`).
    - **MODERATE RISK (Amber):** Isolated tachycardia or isolated motor agitation without concurrent seizure signature.
    - **HIGH RISK (Red):** Concurrent ictal tachycardia and convulsive tremor consistent with generalized tonic-clonic seizure activity.
3. **Interactive Biosignal Viewer Controls:**
    - **Zoom In / Out:** Click **Zoom +**, **Zoom -**, or **Reset** in the chart toolbar, or scroll the **mouse wheel** directly over the waveform canvas.
    - **Pan / Scroll:** Drag the waveform horizontally with the mouse or use the **bottom horizontal scrollbar** to inspect specific time intervals.
    - **Sample Inspector:** Move the cursor across the traces to display a vertical crosshair and exact sample readout (`t` in seconds, `ECG` in `mV`, and `SVM` in `g`).

---

## 4. Adding Clinical Annotations & Exporting PDF Reports
1. **Add Clinical Annotation:** With a session selected, click **Add Clinical Annotation**, enter your medical observation, and confirm. Annotations are stored in `clinical_notes` with a timestamp without altering raw biosignal samples.
2. **Export Clinical Report (.pdf):** After analyzing a session, click **Export Clinical Report (.pdf)**, confirm medical authorization, and choose the destination file path to save a formatted `.pdf` report for the Electronic Health Record (EHR).

---

## 5. Troubleshooting Clinical Dashboard Issues

| Symptom | Cause | Resolution |
| :--- | :--- | :--- |
| **"Cannot reach Hospital Server"** | `HospitalServer` is not running or `server.host`/`server.port` mismatch. | Start `HospitalServer` first and verify `config.properties`. |
| **Patient ID rejected** | Letters or special symbols entered in ID field. | Enter numeric digits only (e.g., `01`, `02`, `15`). |
| **No records found for Patient ID** | Patient has not submitted any diary entries or telemetry sessions yet. | Verify the numeric ID or check available patients on the server. |
| **PDF export fails** | Destination directory is read-only or invalid file path selected. | Save to a writable directory (e.g., Desktop or Documents) with a valid filename. |