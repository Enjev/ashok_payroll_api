# JeevanTech Payroll System - Setup Guide

## 🔐 Configuration Setup

This project requires configuration files that are **NOT included in the repository** for security reasons.

### Step 1: Create Configuration Files

Copy the template files and rename them:

```bash
cd src/main/resources/
cp application.yml.template application.yml
cp application-dev.yml.template application-dev.yml
cp application-prod.yml.template application-prod.yml
```

### Step 2: Update Configuration Values

Edit each file and replace the placeholder values with your actual credentials:

#### `application.yml`
- `DATABASE_URL`: Your PostgreSQL connection URL
- `DATABASE_USERNAME`: Your database username
- `DATABASE_PASSWORD`: Your database password
- `JWT_SECRET_KEY`: Generate a secure random key (minimum 256-bit)
- `MAIL_USERNAME`: Your email SMTP username (optional)
- `MAIL_PASSWORD`: Your email SMTP password (optional)
- `GCS_BUCKET_NAME`: Your Google Cloud Storage bucket (optional)
- `GCS_CREDENTIALS_PATH`: Path to GCS credentials JSON (optional)

#### `application-dev.yml`
- `url`: Development database URL
- `username`: Development database username
- `password`: Development database password

#### `application-prod.yml`
- Use environment variables for production credentials
- Never hardcode production credentials in files

### Step 3: Environment Variables (Recommended for Production)

Set these environment variables instead of hardcoding in files:

```bash
export DATABASE_URL=jdbc:postgresql://your-host:5432/your-db
export DATABASE_USERNAME=your-username
export DATABASE_PASSWORD=your-password
export JWT_SECRET_KEY=your-secret-key
export MAIL_USERNAME=your-email
export MAIL_PASSWORD=your-email-password
```

## 🚀 Running the Application

### Development Mode
```bash
./mvnw spring-boot:run -Dspring-boot.run.profiles=dev
```

### Production Mode
```bash
./mvnw spring-boot:run -Dspring-boot.run.profiles=prod
```

## 📊 Database Setup

The application uses Flyway for database migrations. On first run:

1. Ensure PostgreSQL is running
2. Create the database: `CREATE DATABASE payroll_db;`
3. Start the application - Flyway will automatically run migrations
4. Default admin user will be created:
   - Username: `admin`
   - Password: `Admin@123`

## 🔑 Default Credentials

**⚠️ IMPORTANT: Change these credentials immediately after first login!**

- **Admin User**: `admin` / `Admin@123`

## 📝 API Documentation

Once the application is running, access Swagger UI at:

```
http://localhost:8080/swagger-ui.html
```

## 🛡️ Security Notes

1. **Never commit** `application.yml`, `application-dev.yml`, or `application-prod.yml` to version control
2. **Always use** environment variables for production credentials
3. **Change default passwords** immediately
4. **Generate strong JWT secrets** (use at least 256-bit random keys)
5. **Enable HTTPS** in production
6. **Restrict database access** to specific IP addresses

## 📦 Master Data

The application includes comprehensive master data for:
- Blood Groups
- Nationalities
- Languages (Mother Tongues)
- Departments
- Designations
- Categories
- Divisions
- Qualifications
- KYC Types
- Relationship Types
- Geographic Data (Countries, States, Cities)
- Educational Institutions

All master data is automatically loaded via Flyway migrations.

## 🆘 Troubleshooting

### Database Connection Issues
- Verify PostgreSQL is running
- Check firewall rules
- Verify credentials in configuration files

### Flyway Migration Errors
- Ensure database is empty on first run
- Check `flyway_schema_history` table for migration status
- Use `./mvnw flyway:repair` if needed

### Port Already in Use
- Default port is 8080
- Change in `application.yml`: `server.port: 8081`
- Or kill existing process: `lsof -ti:8080 | xargs kill -9`

## 📧 Support

For issues or questions, contact the development team.

