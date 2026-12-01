<div align="center">

# NeuroMonitor — Administrator Manual
### Server Deployment, Configuration, Monitoring & Security Guide

**Version 2.0 — Hospital Server Administration (`gui.ServerGUI` / `server.HospitalServer`)**

</div>

---

## 1. System Prerequisites & Runtime Environment

To deploy and operate the **HospitalServer** backend and client nodes:

- **Java Runtime:** JDK 17 or higher (tested on JDK 21 and JDK 27).
    - *Note for JDK 24+:* Pass `--enable-native-access=ALL-UNNAMED` as a JVM flag when launching applications using `sqlite-jdbc` or `jSerialComm` to suppress restricted JNI warnings.
- **Network Requirements:** Bidirectional TCP/IP connectivity on the configured server port (default `TCP 9000`). Ensure local firewalls allow incoming Java socket traffic when running clients on separate machines.
- **Persistence Engine:** Embedded SQLite 3 (`hospital.db`) operating in **Write-Ahead Logging (`WAL`)** mode with a `5000 ms` busy timeout to support concurrent multi-client writes and real-time diagnostic reads without database locking.

---

## 2. External Configuration (`config.properties`)

All runtime parameters are loaded at startup by `server.ConfigLoader`. Resolution follows a three-tier fallback order so the server works seamlessly from an IDE, CLI, or double-clicked executable JAR:

1. **Current working directory** (`./config.properties`).
2. **Executable JAR directory** (next to the `.jar` file).
3. **Embedded JAR resource** (`/config.properties` bundled inside the `.jar` if external access is unavailable).

Relative `db.path` values are resolved against the directory where `config.properties` (or the `.jar`) resides. **No Java source code modification is required to change environment settings.**

| Key | Default Value | Description |
| :--- | :--- | :--- |
| `server.host` | `localhost` | IPv4 address or hostname used by `PatientLogic` and `DoctorLogic` to reach `HospitalServer`. |
| `server.port` | `9000` | TCP listening port bound by `HospitalServer`. |
| `db.path` | `hospital.db` | File path for the SQLite relational database. |
| `bitalino.port` | `auto` | Bluetooth serial port identifier (e.g., `/dev/cu.BITalino-XX-XX` on macOS, `COM5` on Windows, or `auto` for automatic discovery). |
| `bitalino.sampling.hz` | `100` | Hardware sampling frequency in $\text{Hz}$ for real BITalino acquisition. |
| `admin.password.hash` | `6051fc84...` | Hexadecimal **SHA-256** digest of the administrator login password (**`admin2026`**). |

### 2.1 Administrator Password (`admin2026`)
> **Default Administrator Password:** `admin2026`

Credentials are **never** hardcoded in Java source code or stored in plaintext. To change the default password (`admin2026`):

1. Compute the lowercase SHA-256 hash of your chosen password using any of the following methods:
    - **Built-in Utility:** Run `server.ConfigLoader` (`main` method) and enter the new password when prompted.
    - **macOS / Linux:** `printf "NewSecurePass" | shasum -a 256`
    - **Windows (PowerShell):** `[BitConverter]::ToString((New-Object Security.Cryptography.SHA256Managed).ComputeHash([Text.Encoding]::UTF8.GetBytes("NewSecurePass"))).Replace("-","").ToLower()`
2. Replace the value of `admin.password.hash` in `config.properties`.
3. Restart `ServerGUI` (and rebuild the JAR artifact if relying on the embedded fallback).

---

## 3. Starting the Server

`server.HospitalServer` is managed exclusively through the graphical administration console **`gui.ServerGUI`** and cannot be executed directly on its own.

### 3.1 From Executable JAR (Recommended)
- **macOS / Windows (GUI Launch):** Double-click `EpilepsyTelemedicine.jar` (located in `out/artifacts/EpilepsyTelemedicineServer_jar/`).
- **Command Line:**
  ```bash
  java -jar EpilepsyTelemedicine.jar