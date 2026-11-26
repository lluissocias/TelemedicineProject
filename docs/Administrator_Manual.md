<div align="center">

# NeuroMonitor — Administrator Manual
### Server Deployment, Configuration, Monitoring & Security Guide

**Version 1.0 — Hospital Server Administration (`server.HospitalServer`)**

</div>

---

## 1. System Prerequisites & Runtime Environment

To deploy and operate the **HospitalServer** backend and client nodes:

* **Java Runtime:** JDK 17 or higher (tested on JDK 21 and JDK 27).
    * *Note for JDK 24+:* Pass `--enable-native-access=ALL-UNNAMED` as a JVM flag when launching applications using `sqlite-jdbc` or `jSerialComm` to suppress restricted JNI warnings.
* **Network Requirements:** Bidirectional TCP/IP connectivity on the configured server port (default `TCP 9000`). Ensure local firewalls allow incoming Java socket traffic when running clients on separate machines.
* **Persistence Engine:** Embedded SQLite 3 (`hospital.db`) operating in **Write-Ahead Logging (`WAL`)** mode with a `5000 ms` busy timeout to support concurrent multi-client writes and real-time diagnostic reads without database locking.

---

## 2. External Configuration (`config.properties`)

All runtime parameters are loaded at startup by `server.ConfigLoader` from `config.properties` in the working directory. **No Java source code modification or recompilation is required to change environment settings.**

| Key | Default Value | Description |
| :--- | :--- | :--- |
| `server.host` | `127.0.0.1` | IPv4 address or hostname used by `PatientLogic` and `DoctorLogic` to reach `HospitalServer`. |
| `server.port` | `9000` | TCP listening port bound by `HospitalServer`. |
| `db.path` | `hospital.db` | File path for the SQLite relational database. |
| `bitalino.port` | `auto` | Bluetooth serial port identifier (e.g., `/dev/cu.BITalino-XX-XX` on macOS, `COM5` on Windows, or `auto` for automatic discovery). |
| `bitalino.sampling.hz` | `100` | Hardware sampling frequency in $\text{Hz}$ for real BITalino acquisition. |
| `admin.password.hash` | `3b612c75...` | Hexadecimal **SHA-256** digest of the administrator shutdown password. |

### 2.1 Changing the Administrator Password
Credentials are **never** hardcoded in Java source code or stored in plaintext. To update the administrator password:
1. Compute the lowercase SHA-256 hash of your chosen password:
    * **macOS / Linux:** `echo -n "NewSecurePass" | shasum -a 256`
    * **Windows (PowerShell):** `[BitConverter]::ToString((New-Object Security.Cryptography.SHA256Managed).ComputeHash([Text.Encoding]::UTF8.GetBytes("NewSecurePass"))).Replace("-","").ToLower()`
2. Replace the value of `admin.password.hash` in `config.properties`.
3. Restart `HospitalServer` to apply the new credential. *(Default factory password: `admin2026`)*

---

## 3. Starting the Server

### 3.1 From Maven CLI
```bash
mvn compile exec:java -Dexec.mainClass="server.HospitalServer"