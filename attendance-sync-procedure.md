# Attendance Data Sync — Procedure for Dev Team

**Goal:** Automatically pull fingerprint punch records (entry/exit times) from the eSSL eTimeTrackLite server and send them to our cloud payroll system, safely, without duplicates, running all the time in the background.

---

## 1. The Big Picture (how data will flow)

1. Employee scans finger on the eSSL device.
2. The device sends that punch to the eSSL eTimeTrackLite server (already running on our office network).
3. Our script asks that eSSL server, on a schedule, "give me all punches since the last time I asked."
4. Our script checks which of those punches we haven't sent yet.
5. Our script sends only the new ones to our cloud payroll API.
6. Our script keeps a local record of what it already sent, so it never sends the same punch twice.
7. Our script shows a simple status webpage so anyone can check "is this working, and when did it last run."

---

## 2. Step-by-Step Logic the Script Must Follow

1. **Remember where we left off** — keep a saved timestamp locally (call it the "watermark") of the last punch we successfully sent.
2. **Ask the eSSL server for new records** — request all punches between (watermark minus a small safety buffer, e.g. 15 minutes) and right now. The safety buffer protects against punches that arrive slightly late or out of order.
3. **Go through the records returned** one by one.
4. **Build a unique ID for each record** — combine employee code + device serial number + punch time into one unique string. This ID is how we recognize "have I seen this exact punch before."
5. **Check against our local "already sent" list** — skip any record whose unique ID is already there.
6. **Collect only the new, unseen records.**
7. **Send the new records to the cloud API** in one request (or split into smaller batches if there are a lot at once).
8. **If sending succeeds:**
   - Add all sent records' unique IDs to the local "already sent" list.
   - Move the watermark forward to the latest punch time we just sent.
9. **If sending fails** (e.g. internet is down):
   - Do NOT update the watermark.
   - Do NOT mark anything as sent.
   - Leave everything as-is — the next scheduled run will naturally retry the same batch.
10. **Wait a few minutes** (e.g. 5), then repeat from step 1. This runs forever, in a loop, as a background process.

---

## 3. Duplicate Prevention — the Core Rule

> **A record only counts as "sent" once its unique ID (employee + device + punch time) is confirmed saved in our local ledger, and only after the cloud API confirms it received the data successfully.**

This means:
- If the script crashes mid-run, nothing was marked as sent, so nothing is lost — it just retries.
- If the same time window gets checked twice (normal, because of the 15-minute safety buffer), the duplicate check silently skips anything already sent.
- We never trust "I think I sent it" — we only trust "I have proof, saved locally, that this exact record was sent."

---

## 4. Making Sure It Always Runs (Startup Behavior)

- **Do not** use the Windows "Startup folder" approach — it only works if someone is logged into the server, and if it crashes, it just stops silently.
- **Install it as a proper Windows Service** instead (a small free tool called NSSM makes this easy — it wraps any script into a real Windows Service without needing to write extra code for that part).
- Configure the service to:
  - **Start automatically** every time the server boots — no one needs to log in or manually launch anything.
  - **Restart itself automatically** if it ever crashes or is accidentally closed.
- **Test this properly**: reboot the server once after setup and confirm the service comes back on its own, with no manual steps.

---

## 5. Monitoring — the Status Page

The script should also run a very small built-in webpage (just for us, only visible inside the office network) that shows:
- The last time it successfully ran.
- Whether that run succeeded or failed, and why (if it failed).
- How many records it found, how many were new, and how many were actually sent.
- A list of the last 20 records that were sent, with their timestamps.

This means anyone on the team can just open a browser, go to that page, and immediately see "yes, this is healthy" or "this hasn't run since X — something's wrong" — without needing to dig through log files.

---

## 6. Testing Checklist Before Going Live

- [ ] Run it manually once, confirm it fetches records and the status page shows them correctly.
- [ ] Run it a second time immediately after — confirm **zero** duplicate records appear on the cloud side.
- [ ] Temporarily disconnect the server from the internet, let it try to sync, confirm it does **not** lose or skip records — it should just retry once the connection is back.
- [ ] Reboot the server, confirm the sync starts automatically without anyone logging in.
- [ ] Confirm the status page is reachable from a browser after reboot, with no manual restart needed.
- [ ] Let it run for a full day untouched, then manually cross-check a sample of punches against the cloud records to confirm accuracy.

---

## 7. Open Items — Confirm With eSSL Vendor Before Building

- The exact format eSSL returns punch data in (need to make one real test call and inspect the raw response — the public documentation doesn't spell this out precisely).
- Whether we can request "all devices" in one call, or whether we need to loop through each device's serial number separately.
- What authentication is expected in production (the demo uses a simple username/password — confirm if production needs something stronger, like an API key).

---

## 8. Ownership

- **This document** describes the required behavior and logic.
- **The dev team** owns turning this into a working script, in whatever language/tooling they're most comfortable with, following the logic above exactly (especially the duplicate-prevention rule — that part is non-negotiable).
