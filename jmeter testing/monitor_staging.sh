#!/bin/bash
# Staging Server Performance Monitoring Script
# Run this on your staging server during the JMeter test.
# Usage: ./monitor_staging.sh

LOG_FILE="performance_monitor_$(date +%F_%H-%M-%S).log"
DURATION_SECONDS=3600
INTERVAL=10

echo "Starting Performance Monitoring for $DURATION_SECONDS seconds..."
echo "Logs will be written to $LOG_FILE"
echo "------------------------------------------------------------" > "$LOG_FILE"
echo "Performance Monitoring Log - $(date)" >> "$LOG_FILE"
echo "------------------------------------------------------------" >> "$LOG_FILE"

END_TIME=$((SECONDS + DURATION_SECONDS))

while [ $SECONDS -lt $END_TIME ]; do
    echo "--- Timestamp: $(date) ---" >> "$LOG_FILE"
    
    # CPU and Memory
    echo "[SYSTEM RESOURCES]" >> "$LOG_FILE"
    top -b -n 1 | head -n 15 >> "$LOG_FILE"
    echo "" >> "$LOG_FILE"
    
    echo "[MEMORY]" >> "$LOG_FILE"
    free -m >> "$LOG_FILE"
    echo "" >> "$LOG_FILE"
    
    # Disk I/O
    if command -v iostat >/dev/null 2>&1; then
        echo "[DISK I/O]" >> "$LOG_FILE"
        iostat -dx 1 1 >> "$LOG_FILE"
        echo "" >> "$LOG_FILE"
    fi
    
    # Database Activity
    if command -v psql >/dev/null 2>&1; then
        echo "[DATABASE CONNECTIONS]" >> "$LOG_FILE"
        # Adjust connection string based on your DB setup
        psql -U postgres -d postgres -c "SELECT state, count(*) FROM pg_stat_activity GROUP BY state;" >> "$LOG_FILE" 2>/dev/null
        echo "" >> "$LOG_FILE"
    fi
    
    # Docker Stats
    if command -v docker >/dev/null 2>&1; then
        echo "[DOCKER STATS]" >> "$LOG_FILE"
        docker stats --no-stream >> "$LOG_FILE"
        echo "" >> "$LOG_FILE"
    fi
    
    sleep $INTERVAL
done

echo "Monitoring complete. Please share $LOG_FILE"
