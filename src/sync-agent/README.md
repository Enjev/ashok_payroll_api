# eSSL Attendance Sync Agent — Setup Guide

> **Who is this for?** The IT person at the customer site who manages the Windows server running eSSL eTimeTrackLite.

---

## What This Does

This agent runs in the background on the **same Windows server as your eSSL eTimeTrackLite software**. Every 5 minutes it:

1. Asks the eSSL system for any new finger-punch records
2. Sends only the new ones to the cloud payroll system
3. Never sends the same punch twice

Once installed it starts automatically whenever the server boots — no one needs to log in or manually launch anything.

---

## Prerequisites

| Requirement | Notes |
|---|---|
| Windows Server (2012 R2 or later) | The machine running eTimeTrackLite |
| eSSL eTimeTrackLite **Web API** enabled | Contact eSSL support if unsure |
| Internet access from this server | To reach the cloud payroll API |
| Python 3.11+ *(only for dev/build machine)* | Not needed on the server if using the pre-built .exe |
| **NSSM** (Non-Sucking Service Manager) | Free download — see below |

---

## Quick Start (Using Pre-Built .exe)

> Skip to **"Build from Source"** if you need to compile the agent yourself.

### Step 1 — Download NSSM

1. Go to **https://nssm.cc/download**
2. Download the latest zip
3. Extract **`nssm.exe`** (from the `win64/` folder) and place it next to `install_service.bat`

### Step 2 — Edit config.ini

Open `config.ini` in Notepad and fill in:

```ini
[api]
payroll_url     = https://your-actual-payroll-url.com   ← from your dev team
sync_agent_key  = YOUR_SECRET_KEY_HERE                  ← from your dev team
agent_id        = AGENT-SITE-NAME                       ← pick a name for this site

[essl]
host     = 192.168.1.100   ← IP of the eTimeTrackLite server (usually this same machine)
port     = 8080            ← eTimeTrackLite web port
username = admin           ← eTimeTrackLite login
password = admin           ← eTimeTrackLite password
```

> **Don't change** anything else unless the dev team tells you to.

### Step 3 — Install the Service

1. Right-click `install_service.bat` → **Run as Administrator**
2. Wait for it to finish
3. You should see `STATE: RUNNING` near the end

### Step 4 — Verify

Open a browser on this server and go to:

```
http://localhost:9090/
```

You should see the **Sync Agent Status Page** showing the last run time and record counts. If it says "Never" — wait 5 minutes and refresh.

### Step 5 — Reboot Test

Reboot the server. After it comes back up, go to `http://localhost:9090/` again and confirm the service resumed automatically — **without you logging in or doing anything**.

---

## Build from Source

If you received the Python source files instead of a pre-built `.exe`:

1. Install Python 3.11+ on a **Windows build machine** (not the server)
2. Open a command prompt in this folder
3. Run:
   ```
   build_exe.bat
   ```
4. The built agent will be at `dist\sync_agent\sync_agent.exe`
5. Copy the entire `dist\sync_agent\` folder to the server
6. Follow **Quick Start** steps from Step 1 onwards, using the copied folder

---

## Day-to-Day Monitoring

| Task | How |
|---|---|
| Check if it's running | `http://SERVER-IP:9090/` |
| View logs | `C:\ProgramData\EsslSyncAgent\logs\` |
| Restart the service | Open Services → right-click `eSSL Attendance Sync Agent` → Restart |
| Stop the service | Open Services → right-click → Stop |
| Uninstall | Run `install_service.bat` again — it will remove and re-register cleanly |

---

## Troubleshooting

| Symptom | Likely Cause | Fix |
|---|---|---|
| Status page shows `ESSL_FETCH_FAILED` | Cannot reach eTimeTrackLite | Check `host`/`port` in config.ini; confirm eTimeTrackLite Web API is enabled |
| Status page shows `API_SEND_FAILED` | No internet or wrong API key | Check internet connection; confirm `payroll_url` and `sync_agent_key` in config.ini |
| Service not starting after reboot | Service not set to Auto | Re-run `install_service.bat` as Administrator |
| Status page not reachable | Firewall blocking port 9090 | Allow port 9090 in Windows Firewall (local network only) |
| Duplicate punches on cloud | Dedup ledger deleted | Do **not** delete `sync_ledger.db` — it prevents duplicates |

---

## Security Notes

- The status page (`http://...:9090/`) is **HTTP only** — keep it accessible only within the office network
- The `sync_agent_key` in `config.ini` is a secret — do not share it outside the IT team
- The `sync_ledger.db` file contains the sent-punch history — back it up along with the config

---

## Contact

For setup help or API key issues, contact your **payroll system dev team**.
