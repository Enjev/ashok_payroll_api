# Payroll API - Staging Deployment Guide

## Overview

- **API URL:** https://stagingaskprapi.enjev.com
- **Frontend URL:** https://stagingaskpr.enjev.com
- **Branch:** `staging`
- **Technology:** Java 21, Spring Boot 4.0, PostgreSQL

---

## Quick Start

### Deploy to Staging

```bash
# Create and push to staging branch
git checkout -b staging
git push origin staging
```

The GitHub Actions workflow will automatically:
1. Run tests
2. Build Docker image
3. Push to Docker Hub
4. Deploy to staging server
5. Run health checks
6. Rollback on failure

---

## GitHub Secrets Required

Go to: **GitHub Repository → Settings → Secrets and variables → Actions**

Add these secrets:

| Secret Name | Description | Example |
|-------------|-------------|---------|
| `DOCKER_USERNAME` | Docker Hub username | `yourusername` |
| `DOCKER_PASSWORD` | Docker Hub password/token | `dckr_pat_xxx` |
| `DATABASE_URL` | PostgreSQL connection URL | `jdbc:postgresql://host:5432/payroll_staging` |
| `DATABASE_USERNAME` | Database username | `payroll_user` |
| `DATABASE_PASSWORD` | Database password | `secure_password` |
| `JWT_SECRET_KEY` | JWT signing key (64+ chars) | `your-256-bit-secret-key...` |
| `MAIL_HOST` | SMTP server host | `smtp.gmail.com` |
| `MAIL_PORT` | SMTP server port | `587` |
| `MAIL_USERNAME` | SMTP username | `noreply@company.com` |
| `MAIL_PASSWORD` | SMTP password/app password | `app_password` |
| `GCS_BUCKET_NAME` | Google Cloud Storage bucket | `payroll-staging-bucket` |
| `GCS_CREDENTIALS_PATH` | GCS credentials file path | `/app/gcs-credentials.json` |
| `SLACK_WEBHOOK_URL` | (Optional) Slack notifications | `https://hooks.slack.com/...` |

---

## Server Setup (One-Time)

### 1. Install Docker & Dependencies

```bash
# Update system
apt update && apt upgrade -y

# Install Docker
curl -fsSL https://get.docker.com -o get-docker.sh
sh get-docker.sh

# Install Docker Compose
curl -L "https://github.com/docker/compose/releases/latest/download/docker-compose-$(uname -s)-$(uname -m)" -o /usr/local/bin/docker-compose
chmod +x /usr/local/bin/docker-compose

# Install Nginx & Certbot
apt install nginx certbot python3-certbot-nginx -y
```

### 2. Create Directory Structure

```bash
mkdir -p /opt/payroll-stack/staging
mkdir -p /opt/backups/payroll/staging
mkdir -p /var/log/payroll
```

### 3. Install GitHub Actions Runner

```bash
# Create runner directory
mkdir -p ~/actions-runner && cd ~/actions-runner

# Download runner (check GitHub for latest version)
curl -o actions-runner-linux-x64-2.311.0.tar.gz -L \
  https://github.com/actions/runner/releases/download/v2.311.0/actions-runner-linux-x64-2.311.0.tar.gz
tar xzf ./actions-runner-linux-x64-2.311.0.tar.gz

# Configure (get token from GitHub: Repo → Settings → Actions → Runners)
./config.sh --url https://github.com/YOUR_ORG/payroll-api --token YOUR_TOKEN

# Install as service
sudo ./svc.sh install
sudo ./svc.sh start

# Grant Docker permissions
sudo usermod -aG docker runner
```

### 4. Configure Nginx

```bash
# Copy nginx config
sudo cp nginx/staging-payroll-api.conf /etc/nginx/sites-available/

# Enable site
sudo ln -s /etc/nginx/sites-available/staging-payroll-api.conf /etc/nginx/sites-enabled/

# Test and reload
sudo nginx -t
sudo systemctl reload nginx
```

### 5. Setup SSL Certificate

```bash
# Get SSL certificate
sudo certbot --nginx -d stagingaskprapi.enjev.com

# Test auto-renewal
sudo certbot renew --dry-run
```

---

## Database Setup

### PostgreSQL Setup

```sql
-- Create staging database
CREATE DATABASE payroll_staging;

-- Create user
CREATE USER payroll_user WITH ENCRYPTED PASSWORD 'secure_password';

-- Grant privileges
GRANT ALL PRIVILEGES ON DATABASE payroll_staging TO payroll_user;

-- Grant schema privileges
\c payroll_staging
GRANT ALL ON SCHEMA public TO payroll_user;
```

---

## Environment Variables

The application uses these environment variables:

| Variable | Description | Required |
|----------|-------------|----------|
| `SPRING_PROFILES_ACTIVE` | Active profile (`staging`) | Yes |
| `DATABASE_URL` | JDBC connection URL | Yes |
| `DATABASE_USERNAME` | Database username | Yes |
| `DATABASE_PASSWORD` | Database password | Yes |
| `JWT_SECRET_KEY` | JWT signing secret | Yes |
| `CORS_ALLOWED_ORIGINS` | Allowed frontend URLs | Yes |
| `MAIL_HOST` | SMTP host | Optional |
| `MAIL_PORT` | SMTP port | Optional |
| `MAIL_USERNAME` | SMTP username | Optional |
| `MAIL_PASSWORD` | SMTP password | Optional |
| `GCS_BUCKET_NAME` | GCS bucket name | Optional |
| `GCS_CREDENTIALS_PATH` | GCS credentials path | Optional |

---

## API Endpoints

### Health Check
```
GET https://stagingaskprapi.enjev.com/actuator/health
```

### Swagger UI
```
https://stagingaskprapi.enjev.com/swagger-ui.html
```

### API Documentation
```
https://stagingaskprapi.enjev.com/v3/api-docs
```

---

## Monitoring Commands

### Check Container Status
```bash
docker ps | grep payroll
```

### View Logs
```bash
docker logs payroll_api_staging --tail 100 -f
```

### Check Health
```bash
curl http://localhost:6210/actuator/health
```

### Restart Container
```bash
cd /opt/payroll-stack/staging
docker compose -p payroll-staging restart
```

---

## Troubleshooting

### Container Won't Start
```bash
# Check logs
docker logs payroll_api_staging --tail 200

# Check if port is in use
netstat -tlnp | grep 6210

# Check Docker status
docker ps -a | grep payroll
```

### Database Connection Issues
```bash
# Test database connectivity from host
curl http://localhost:6210/actuator/health

# Check from inside container (internal port is still 8080)
docker exec -it payroll_api_staging sh
# Inside container:
wget -qO- http://localhost:8080/actuator/health
```

### SSL Certificate Issues
```bash
# Check certificate status
sudo certbot certificates

# Renew certificate
sudo certbot renew

# Check Nginx config
sudo nginx -t
```

### Rollback to Previous Version
```bash
cd /opt/payroll-stack/staging
BACKUP_DIR="/opt/backups/payroll/staging"

# Check available backups
ls -la $BACKUP_DIR

# Get last known good image
cat $BACKUP_DIR/last_known_good_image.txt

# Manual rollback
ROLLBACK_IMAGE=$(cat $BACKUP_DIR/last_known_good_image.txt)
sed -i "s|image: .*payroll-api.*|image: $ROLLBACK_IMAGE|g" docker-compose.yml
docker compose -p payroll-staging down
docker compose -p payroll-staging up -d
```

---

## CORS Configuration

The staging API is configured to accept requests from:
- `https://stagingaskpr.enjev.com`

Production uses `https://ashokpayroll.enjev.com` (API: `https://ashokpayrollapi.enjev.com/api/v1/`). Local development origins (`http://localhost:3000`, etc.) belong in local `.env` only.

To add more origins, update the `CORS_ALLOWED_ORIGINS` environment variable in the deployment workflow (comma-separated).

---

## Security Notes

1. **JWT Secret:** Use a strong, unique 256-bit key
2. **Database:** Use strong passwords, restrict network access
3. **SSL:** Ensure certificates auto-renew
4. **Firewall:** Only expose ports 80, 443, and 22
5. **Docker:** Run containers as non-root user

---

## Support

- **Logs Location:** `/var/log/payroll/`
- **Backups Location:** `/opt/backups/payroll/staging/`
- **Docker Compose:** `/opt/payroll-stack/staging/docker-compose.yml`

---

**Last Updated:** February 2026
