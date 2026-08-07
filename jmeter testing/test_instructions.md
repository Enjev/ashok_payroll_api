# Performance Test Execution Guide

## Prerequisites

- Apache JMeter 5.6+ installed locally
- Access to the staging environment
- Valid test credentials (obtain from DevOps/admin — do **not** commit credentials to source control)

## Configuration

Before running any JMX test plan, set the following JMeter user-defined variables:

| Variable | Description | Example |
|---|---|---|
| `LOGIN_EMAIL` | Test account email | `testuser@example.com` |
| `LOGIN_PASSWORD` | Test account password | *(from secrets manager)* |
| `BASE_URL` | Target base URL | `https://stagingaskpr.enjev.com` |

> **Security**: Never hard-code real credentials into JMX files. Use JMeter properties files or environment variables.

## Running Tests

### GUI Mode (plan inspection / debug only)
```bash
jmeter -t path/to/test.jmx
```

### CLI Mode (load testing — recommended)
```bash
jmeter -n -t path/to/stress_test.jmx \
       -Jlogin_email=$LOGIN_EMAIL \
       -Jlogin_password=$LOGIN_PASSWORD \
       -l results.jtl -e -o report_folder/
```

## Server Monitoring

Copy `monitor_staging.sh` to the staging server and run:
```bash
chmod +x monitor_staging.sh
nohup ./monitor_staging.sh &
```

The script logs CPU, RAM, Disk, Network, Docker stats, and DB connections every 10 seconds.

## Test Plans

| File | Description |
|---|---|
| `stress_test.jmx` | 100 concurrent users, 5-min ramp-up, 60 min, capped at 40 TPS |
| `test1–5.jmx` | Targeted endpoint tests |

## Reporting

Collect from `results.jtl`: Average Response Time, P95 latency, TPS, Error %.
