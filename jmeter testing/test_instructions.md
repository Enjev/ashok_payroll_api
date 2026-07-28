# Performance Test Execution Guide

I have successfully generated the JMeter stress test plan and the server monitoring script according to your manager's specifications.

Here is everything you need to execute the 1-hour test.

2. Copy the script to your staging server (`stagingaskpr.enjev.com`).
3. Make it executable:
   ```bash
   chmod +x monitor_staging.sh
   ```
4. Run it in the background using `nohup` so it survives SSH disconnects:
   ```bash
   nohup ./monitor_staging.sh &
   ```
   *The script will run for exactly 1 hour (3600 seconds) and log CPU, RAM, Disk, Network, Docker stats, and DB connections to a file named `performance_monitor_<timestamp>.log` every 10 seconds.*

## 2. Run the Apache JMeter Test
1. Download the generated JMX test plan from your local artifacts: [stress_test.jmx](file:///C:/Users/ADMIN/.gemini/antigravity-ide/brain/cd78abd0-edae-4148-92e3-683d78a21c1d/scratch/stress_test.jmx)
2. Open the file in the **JMeter GUI** first to verify the payloads (you may want to edit the `"empNos"` or the login `"email"` in the request bodies to match real staging data).
3. To achieve maximum throughput without UI overhead, run the test in **CLI Mode** on your local machine or a dedicated load-generator machine:
   ```cmd
   jmeter -n -t path\to\stress_test.jmx -l path\to\test_results.jtl -e -o path\to\jmeter_report_folder
   ```
   *This will run 100 concurrent users with a 5-minute ramp-up for 60 minutes, capped at 40 TPS.*

## 3. Generate the Final Report
Once the 1-hour test finishes:
1. Provide me with the **JMeter Summary Table** (or screenshots of the HTML report showing Average Response Time, 95th Percentile, TPS, and Error %).
2. Upload or paste the peaks from the **`performance_monitor.log`** file (e.g., Max CPU %, Max RAM GB).
3. I will instantly compile these numbers into the final, polished **Performance Report Markdown** that your manager requested!
