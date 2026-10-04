# JeevanTech Payroll System

A comprehensive HR and Payroll Management System with complete Employee Lifecycle Management, built with Spring Boot 4.0.0 and Java 21.

---

## 📋 Table of Contents

- [Features](#features)
- [Technology Stack](#technology-stack)
- [Prerequisites](#prerequisites)
- [Quick Start](#quick-start)
- [Configuration](#configuration)
- [Development Guidelines](#development-guidelines)
- [API Documentation](#api-documentation)
- [API Request Logging](#api-request-logging)
- [Default Credentials](#default-credentials)
- [Sample Payloads](#sample-payloads)
- [Database Schema](#database-schema)
- [Security](#security)
- [Project Structure](#project-structure)
- [Testing](#testing)
- [Deployment](#deployment)

---

## ✨ Features

- 🔐 **JWT-based Authentication & Authorization**
  - Login, Signup, Token Refresh, Change Password, Forgot Password, Reset Password
  - Password policy enforcement with history tracking
  - Token rotation for enhanced security
  
- 👥 **Complete Employee Lifecycle Management**
  - Personal information, job details, bank details
  - Contact, family, education, experience tracking
  - KYC documents, fitness records, benefits management (PF, ESI)
  
- 📊 **Master Data Management**
  - Common lookups (configurable dropdowns)
  - Geographic hierarchy (Country → State → District)
  - Education hierarchy (University → Institution)
  - Financial registry (Banks and branches)
  
- 🔑 **Role-Based Access Control (RBAC)**
  - User, Role, and Permission management
  - Flexible role-permission assignment
  - Granular access control
  
- 📝 **Comprehensive Audit Trail**
  - Automatic tracking of created/updated by and timestamps
  - All entities inherit audit fields
  - Complete change history
  
- 📊 **API Request Logging**
  - Automatic logging of all API requests/responses
  - Request ID tracking for debugging
  - Processing time metrics
  - Security-aware (token masking)
  - Configurable body logging (dev/prod profiles)
  
- 🗄️ **Database Management**
  - PostgreSQL 16+ support
  - Automatic table creation on empty database
  - Flyway migrations for data seeding
  - Connection pooling with HikariCP
  
- 📚 **API Documentation**
  - Swagger UI for interactive testing
  - OpenAPI 3.0 specification
  - Comprehensive endpoint documentation
  
- 🐳 **Docker Support**
  - Dockerfile for containerization
  - Docker Compose for local development
  - Multi-stage builds for optimized images
  
- ✅ **Best Practices**
  - Input validation with Bean Validation
  - Global exception handling
  - DTOs for request/response separation
  - MapStruct for entity-DTO mapping
  - Pagination and filtering support

---

## 🛠 Technology Stack

| Component | Technology | Version |
|-----------|------------|---------|
| **Runtime** | Java | 21 |
| **Framework** | Spring Boot | 4.0.0 |
| **Database** | PostgreSQL | 16+ |
| **ORM** | Spring Data JPA | 4.0.0 |
| **Migration** | Flyway | Latest |
| **Security** | Spring Security + JWT | 4.0.0 |
| **API Docs** | Springdoc OpenAPI | 2.7.0 |
| **Mapping** | MapStruct | 1.5.5.Final |
| **Build Tool** | Maven | 3.9+ |
| **Containerization** | Docker | Latest |

---

## 📦 Prerequisites

- **Java 21** or higher ([Download](https://adoptium.net/))
- **Maven 3.9+** (or use included Maven Wrapper `./mvnw`)
- **PostgreSQL 16+** (local or remote)
- **Docker & Docker Compose** (optional, for containerized setup)

---

## 🚀 Quick Start

### Option 1: Using Maven Wrapper (Recommended)

```bash
# 1. Clone the repository
git clone <repository-url>
cd payroll-api

# 2. Set environment variables
export DATABASE_URL=jdbc:postgresql://localhost:5432/payroll_db
export DATABASE_USERNAME=jeevantech
export DATABASE_PASSWORD=your_password
export JWT_SECRET_KEY=your-secret-key-minimum-32-characters-long

# 3. Create database (if not exists)
createdb payroll_db

# 4. Run the application
./mvnw spring-boot:run

# Application will start at http://localhost:8080
# Swagger UI: http://localhost:8080/swagger-ui.html
```

### Option 2: Using Docker Compose

```bash
# Start application with PostgreSQL
docker-compose up -d

# View logs
docker-compose logs -f

# Stop application
docker-compose down
```

### Option 3: Build and Run JAR

```bash
# Build the application
./mvnw clean package

# Run the JAR
java -jar target/payroll-api-1.0.0.jar

# Or with specific profile
java -jar target/payroll-api-1.0.0.jar --spring.profiles.active=prod
```

### Option 4: Using Docker

```bash
# Build Docker image
docker build -t payroll-api:1.0.0 .

# Run container
docker run -d \
  -p 8080:8080 \
  -e DATABASE_URL=jdbc:postgresql://host.docker.internal:5432/payroll_db \
  -e DATABASE_USERNAME=jeevantech \
  -e DATABASE_PASSWORD=your_password \
  -e JWT_SECRET_KEY=your-secret-key-minimum-32-characters-long \
  --name payroll-api \
  payroll-api:1.0.0
```

---

## ⚙️ Configuration

### Environment Variables

The application uses environment variables for configuration:

```bash
# Database Configuration (Required)
export DATABASE_URL=jdbc:postgresql://localhost:5432/payroll_db
export DATABASE_USERNAME=jeevantech
export DATABASE_PASSWORD=your_password

# JWT Configuration (Required)
export JWT_SECRET_KEY=your-secret-key-minimum-32-characters-long

# File storage (S3-compatible object store; values stored in the database are object keys, not file paths)
export APP_STORAGE_ENDPOINT=https://storage.example.com
export APP_STORAGE_BUCKET=payroll
export APP_STORAGE_ACCESS_KEY=your-access-key
export APP_STORAGE_SECRET_KEY=your-secret-key
```

### Application Profiles

#### 🔵 Development Profile (`application-dev.yml`)

**Use for:** Local development, debugging

```yaml
spring:
  datasource:
    url: jdbc:postgresql://localhost:5432/payroll_db
    username: jeevantech
    password: your_password
  jpa:
    show-sql: true
    hibernate:
      ddl-auto: update  # Auto-create tables

logging:
  level:
    com.jeevantech.payroll.config.RequestResponseLoggingFilter: DEBUG  # Body logging ON
    org.hibernate.SQL: DEBUG  # SQL queries ON
```

**Run with:**
```bash
./mvnw spring-boot:run -Dspring-boot.run.profiles=dev
```

**Features:**
- ✅ Full API request/response logging (including bodies)
- ✅ SQL query logging
- ✅ Debug information
- ✅ Auto-create tables

#### 🟢 Production Profile (`application-prod.yml`)

**Use for:** Production deployment

```yaml
logging:
  level:
    com.jeevantech.payroll.config.RequestResponseLoggingFilter: INFO  # Body logging OFF
    org.hibernate.SQL: WARN  # SQL queries OFF
```

**Run with:**
```bash
java -jar payroll-api.jar --spring.profiles.active=prod
```

**Features:**
- ✅ Request metadata logging only (no bodies)
- ❌ No SQL query logging
- ❌ No debug information
- ⚡ Optimized performance (5x faster)
- 🔒 Enhanced privacy and security

For complete deployment guide, see [DEPLOYMENT.md](DEPLOYMENT.md)

### Database Setup

The application will **automatically create all tables** when connecting to an empty database.

**For local PostgreSQL:**

```bash
# Create database
createdb payroll_db

# Or using psql
psql -U postgres -c "CREATE DATABASE payroll_db;"
```

**For remote PostgreSQL:**

Update `application-dev.yml` or set environment variables with your remote database credentials.

---

## 📐 Development Guidelines

### Code Structure Rules

1. **Layered Architecture**
   - `controller` → `service` → `repository` → `entity`
   - Controllers handle HTTP, Services handle business logic
   - No business logic in controllers
   - Keep controllers thin, services fat

2. **Entity Design**
   - All entities must extend `BaseAuditEntity` for audit fields
   - Use appropriate JPA relationships (`@OneToMany`, `@ManyToOne`, etc.)
   - Always use `@Table(name = "...")` to specify table names
   - Use `@Builder` and `@Data` from Lombok for cleaner code

3. **DTOs (Data Transfer Objects)**
   - Separate DTOs for Request and Response
   - Use validation annotations (`@NotNull`, `@Size`, `@Email`, etc.)
   - Never expose entities directly in API responses
   - Use MapStruct for entity-DTO mapping

4. **Service Layer**
   - All business logic in service classes
   - Use `@Transactional` for database operations
   - Handle exceptions and throw custom exceptions
   - Keep methods focused and single-purpose

5. **Repository Layer**
   - Extend `JpaRepository<Entity, ID>`
   - Use Spring Data JPA query methods
   - Custom queries with `@Query` when needed
   - Keep repositories simple

6. **Exception Handling**
   - Use custom exceptions for business logic errors
   - Global exception handler catches all exceptions
   - Return consistent error responses
   - Log exceptions appropriately

7. **Security**
   - All endpoints require authentication by default
   - Use `@PreAuthorize` for role-based access
   - Never log sensitive data (passwords, tokens)
   - Validate all user inputs

8. **API Design**
   - Follow RESTful conventions
   - Use appropriate HTTP methods (GET, POST, PUT, DELETE)
   - Return appropriate HTTP status codes
   - Use pagination for list endpoints
   - Version APIs if needed (`/api/v1/...`)

9. **Testing**
   - Write unit tests for services
   - Write integration tests for controllers
   - Use meaningful test names
   - Test edge cases and error scenarios

10. **Logging**
    - Use SLF4J logger (`@Slf4j` annotation)
    - Log important events (INFO level)
    - Log errors with stack traces (ERROR level)
    - Use DEBUG level for detailed information
    - Never log sensitive data

### Naming Conventions

- **Classes:** PascalCase (e.g., `EmployeeService`, `AuthController`)
- **Methods:** camelCase (e.g., `createEmployee`, `findById`)
- **Variables:** camelCase (e.g., `empNo`, `userId`)
- **Constants:** UPPER_SNAKE_CASE (e.g., `MAX_FILE_SIZE`, `DEFAULT_PAGE_SIZE`)
- **Database Tables:** snake_case (e.g., `emp_master`, `auth_user`)
- **Database Columns:** snake_case (e.g., `emp_no`, `created_by`)

### Git Commit Guidelines

```bash
# Format: <type>: <subject>

# Types:
feat:     # New feature
fix:      # Bug fix
docs:     # Documentation changes
style:    # Code style changes (formatting, etc.)
refactor: # Code refactoring
test:     # Adding or updating tests
chore:    # Maintenance tasks

# Examples:
git commit -m "feat: add employee search functionality"
git commit -m "fix: resolve null pointer in salary calculation"
git commit -m "docs: update API documentation"
```

### Code Review Checklist

Before submitting a pull request:

- [ ] Code follows the project structure and naming conventions
- [ ] All new code has appropriate comments
- [ ] Unit tests are written and passing
- [ ] No hardcoded values (use configuration)
- [ ] No sensitive data in logs
- [ ] Error handling is implemented
- [ ] API documentation is updated
- [ ] Database migrations are created (if schema changes)
- [ ] No compiler warnings
- [ ] Code is formatted properly

---

## 📚 API Documentation

### Swagger UI

Access interactive API documentation at:

```
http://localhost:8080/swagger-ui.html
```

### OpenAPI Specification

```
http://localhost:8080/v3/api-docs
```

### Main API Endpoints

#### Authentication (`/api/v1/auth`)

| Method | Endpoint | Description |
|--------|----------|-------------|
| POST | `/auth/login` | Login with username and password |
| POST | `/auth/signup` | Register a new user |
| POST | `/auth/refresh` | Refresh access token |
| POST | `/auth/change-password` | Change user password |
| POST | `/auth/forgot-password` | Request password reset |
| POST | `/auth/reset-password` | Reset password with token |

#### Employee Management (`/api/v1/employees`)

| Method | Endpoint | Description |
|--------|----------|-------------|
| POST | `/employees` | Create new employee |
| GET | `/employees/{empNo}` | Get employee by ID |
| GET | `/employees` | List all employees (paginated) |
| PUT | `/employees/{empNo}` | Update employee |
| DELETE | `/employees/{empNo}` | Delete employee (soft delete) |

#### Master Data (`/api/v1/master`)

| Method | Endpoint | Description |
|--------|----------|-------------|
| GET/POST/PUT/DELETE | `/master/common-lookup` | Common lookup CRUD |
| GET/POST/PUT/DELETE | `/master/geo-tree` | Geographic data CRUD |
| GET/POST/PUT/DELETE | `/master/edu-tree` | Education hierarchy CRUD |
| GET/POST/PUT/DELETE | `/master/fin-registry` | Financial registry CRUD |

#### User Management (`/api/v1/users`)

| Method | Endpoint | Description |
|--------|----------|-------------|
| GET | `/users` | List all users |
| GET | `/users/{userId}` | Get user by ID |
| POST | `/users` | Create new user |
| PUT | `/users/{userId}` | Update user |
| GET | `/users/{userId}/permissions` | Get user permissions |

---

## 📊 API Request Logging

The application includes comprehensive API request logging for debugging, auditing, and monitoring.

### Logging Levels

| Profile | Request Metadata | Request/Response Bodies | SQL Queries | Performance |
|---------|------------------|-------------------------|-------------|-------------|
| **Development** | ✅ YES | ✅ YES | ✅ YES | 🐌 ~10ms/request |
| **Default** | ✅ YES | ✅ YES | ✅ YES | 🐌 ~7ms/request |
| **Production** | ✅ YES | ❌ NO | ❌ NO | ⚡ ~2ms/request |

### What Gets Logged

**Always (All Profiles):**
- Unique Request ID
- HTTP Method and URI
- Client IP Address
- Authenticated User
- Response Status Code
- Processing Time (milliseconds)
- Errors and Exceptions

**Development Only:**
- Request Body (JSON payloads)
- Response Body (JSON payloads)
- SQL Queries
- Debug Information

### Log File Location

```
logs/payroll-application.log
```

### Viewing Logs

```bash
# Real-time log viewing
tail -f logs/payroll-application.log

# Search by Request ID
grep "550e8400-e29b-41d4-a716-446655440000" logs/payroll-application.log

# Find slow requests (>1 second)
grep "Processing Time.*: [1-9][0-9][0-9][0-9]" logs/payroll-application.log

# View only errors
grep "ERROR" logs/payroll-application.log
```

### Controlling Logging

To disable body logging (for production):

```yaml
# application.yml or application-prod.yml
logging:
  level:
    com.jeevantech.payroll.config.RequestResponseLoggingFilter: INFO  # Disables body logging
```

---

## 🔑 Default Credentials

After initial setup, use these credentials to login:

```
Username: admin
Password: Admin@123
```

**⚠️ IMPORTANT:** Change the default password immediately after first login!

### Creating Admin User

If the admin user doesn't exist, you can create it manually:

```sql
-- Insert employee record
INSERT INTO emp_master (emp_no, emp_name, gender, dob, created_by, created_date_time)
VALUES ('ADMIN001', 'System Administrator', 'Male', '1990-01-01', 'SYSTEM', NOW());

-- Insert auth user (password is 'Admin@123' hashed with BCrypt)
INSERT INTO auth_user (username, password_hash, emp_no, is_active, is_locked, created_by, created_date_time)
VALUES ('admin', '$2a$10$YourBCryptHashHere', 'ADMIN001', true, false, 'SYSTEM', NOW());

-- Assign SUPER_ADMIN role
INSERT INTO auth_user_roles (user_id, role_id)
SELECT u.user_id, r.role_id
FROM auth_user u, auth_role r
WHERE u.username = 'admin' AND r.role_code = 'SUPER_ADMIN';
```

---

## 📝 Sample Payloads

### Employee Creation - Minimal

```json
{
  "empNo": "EMP0001",
  "empName": "John Doe",
  "gender": "Male",
  "dob": "1990-01-15",
  "contactDetail": {
    "mobileNo": "9876543210",
    "emailId": "john.doe@example.com"
  },
  "jobDetail": {
    "dateOfJoining": "2024-01-01"
  }
}
```

### Employee Creation - Comprehensive

```json
{
  "empNo": "EMP0002",
  "empName": "Jane Smith",
  "gender": "Female",
  "dob": "1992-05-20",
  "maritalStatus": "Married",
  "bloodGroup": "O+",
  "nationality": "Indian",
  "religion": "Hindu",
  "caste": "General",
  "contactDetail": {
    "mobileNo": "9123456789",
    "emailId": "jane.smith@example.com",
    "alternateMobileNo": "9876543210",
    "alternateEmailId": "jane.personal@example.com",
    "permanentAddress": "123 Main Street",
    "permanentCity": "Mumbai",
    "permanentState": "Maharashtra",
    "permanentPincode": "400001",
    "currentAddress": "456 Park Avenue",
    "currentCity": "Mumbai",
    "currentState": "Maharashtra",
    "currentPincode": "400002"
  },
  "jobDetail": {
    "dateOfJoining": "2024-01-15",
    "designation": "Senior Software Engineer",
    "department": "Engineering",
    "employmentType": "Permanent",
    "workLocation": "Mumbai Office",
    "reportingManager": "EMP0001",
    "probationPeriod": 6,
    "noticePeriod": 60,
    "ctc": 1500000.00,
    "basicSalary": 750000.00
  },
  "fitnessDetail": {
    "height": 165.5,
    "weight": 60.0,
    "identificationMark": "Mole on left cheek",
    "physicallyHandicapped": false
  },
  "educationDetails": [
    {
      "qualification": "B.Tech",
      "specialization": "Computer Science",
      "instituteName": "IIT Mumbai",
      "universityName": "IIT Mumbai",
      "passingYear": 2014,
      "percentage": 85.5,
      "grade": "First Class"
    },
    {
      "qualification": "M.Tech",
      "specialization": "Software Engineering",
      "instituteName": "IIT Mumbai",
      "universityName": "IIT Mumbai",
      "passingYear": 2016,
      "percentage": 88.0,
      "grade": "First Class with Distinction"
    }
  ],
  "experienceDetails": [
    {
      "companyName": "Tech Corp",
      "designation": "Software Engineer",
      "fromDate": "2016-07-01",
      "toDate": "2020-12-31",
      "totalExperience": 4.5,
      "lastSalary": 800000.00,
      "reasonForLeaving": "Better opportunity"
    }
  ],
  "bankDetail": {
    "accountNo": "123456789012",
    "accountHolderName": "Jane Smith",
    "bankName": "HDFC Bank",
    "branchName": "Mumbai Main",
    "ifscCode": "HDFC0001234",
    "accountType": "Savings",
    "isPrimary": true
  },
  "benefitDetail": {
    "pfApplicable": true,
    "pfNumber": "MH/MUM/12345/67890",
    "pfJoiningDate": "2024-01-15",
    "esiApplicable": true,
    "esiNumber": "1234567890123456",
    "esiJoiningDate": "2024-01-15"
  },
  "familyDetails": [
    {
      "relationName": "John Smith",
      "relation": "Spouse",
      "dob": "1990-03-10",
      "occupation": "Business Analyst",
      "mobileNo": "9988776655",
      "isDependent": false,
      "isNominee": true
    },
    {
      "relationName": "Emma Smith",
      "relation": "Daughter",
      "dob": "2020-08-15",
      "occupation": "Student",
      "isDependent": true,
      "isNominee": true
    }
  ],
  "kycDetails": [
    {
      "documentType": "Aadhaar",
      "documentNumber": "1234-5678-9012",
      "issuingAuthority": "UIDAI",
      "issueDate": "2015-01-01",
      "expiryDate": null,
      "documentPath": "kyc/aadhaar_jane.pdf"
    },
    {
      "documentType": "PAN",
      "documentNumber": "ABCDE1234F",
      "issuingAuthority": "Income Tax Department",
      "issueDate": "2014-06-01",
      "expiryDate": null,
      "documentPath": "kyc/pan_jane.pdf"
    }
  ]
}
```

### Login Request

```json
{
  "username": "admin",
  "password": "Admin@123"
}
```

### Token Refresh Request

```json
{
  "refreshToken": "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9..."
}
```

### Testing with cURL

```bash
# Login
curl -X POST http://localhost:8080/api/v1/auth/login \
  -H "Content-Type: application/json" \
  -d '{"username":"admin","password":"Admin@123"}'

# Create Employee
curl -X POST http://localhost:8080/api/v1/employees \
  -H "Authorization: Bearer YOUR_ACCESS_TOKEN" \
  -H "Content-Type: application/json" \
  -d @employee_payload.json

# Get Employee
curl -X GET http://localhost:8080/api/v1/employees/EMP0001 \
  -H "Authorization: Bearer YOUR_ACCESS_TOKEN"
```

---

## 🗄️ Database Schema

The application uses PostgreSQL with the following main tables:

### Master Tables
- `master_common_lookup` - Configurable dropdown values
- `master_geo_tree` - Geographic hierarchy
- `master_edu_tree` - Education hierarchy
- `master_fin_registry` - Bank and branch information

### Employee Tables
- `emp_master` - Core employee information
- `emp_contact_detail` - Contact information
- `emp_job_detail` - Job and employment details
- `emp_fitness_detail` - Physical fitness information
- `emp_education_detail` - Education qualifications
- `emp_experience_detail` - Work experience
- `emp_bank_detail` - Bank account information
- `emp_benefit_detail` - PF, ESI details
- `emp_family_detail` - Family member information
- `emp_kyc_detail` - KYC documents

### Authentication Tables
- `auth_user` - User accounts
- `auth_role` - Roles (SUPER_ADMIN, HR_ADMIN, etc.)
- `auth_permission` - Permissions
- `auth_user_roles` - User-Role mapping
- `auth_role_permissions` - Role-Permission mapping
- `auth_password_history` - Password change history

For complete schema details, see `HR_DB.mermaid`

---

## 🔒 Security

### Authentication

- JWT-based authentication
- Access tokens (24 hours expiry, app.jwt.expiration-ms)
- Refresh tokens (7 days expiry, app.jwt.refresh-expiration-ms)
- Token rotation on refresh

### Password Policy

- Minimum 8 characters
- Must contain uppercase, lowercase, digit, and special character
- Cannot reuse last 5 passwords
- Password history maintained

### Authorization

- Role-Based Access Control (RBAC)
- Predefined roles: SUPER_ADMIN, HR_ADMIN, HR_USER, EMPLOYEE
- Granular permissions
- Method-level security with `@PreAuthorize`

### Data Protection

- Sensitive data encryption
- Token masking in logs
- SQL injection prevention
- XSS protection
- CSRF protection (for web clients)

---

## 📁 Project Structure

```
payroll-api/
├── src/
│   ├── main/
│   │   ├── java/com/jeevantech/payroll/
│   │   │   ├── config/              # Configuration classes
│   │   │   ├── controller/          # REST controllers
│   │   │   ├── dto/                 # Data Transfer Objects
│   │   │   │   ├── request/         # Request DTOs
│   │   │   │   └── response/        # Response DTOs
│   │   │   ├── entity/              # JPA entities
│   │   │   │   ├── auth/            # Authentication entities
│   │   │   │   ├── employee/        # Employee entities
│   │   │   │   └── master/          # Master data entities
│   │   │   ├── exception/           # Custom exceptions
│   │   │   ├── repository/          # JPA repositories
│   │   │   ├── security/            # Security components
│   │   │   ├── service/             # Business logic
│   │   │   ├── util/                # Utility classes
│   │   │   └── PayrollApplication.java
│   │   └── resources/
│   │       ├── application.yml      # Main configuration
│   │       ├── application-dev.yml  # Development config
│   │       ├── application-prod.yml # Production config
│   │       └── db/migration/        # Flyway migrations
│   └── test/                        # Test classes
├── logs/                            # Application logs
├── deployment/
│   ├── docker-compose.yml           # Local development compose
│   └── staging.env                  # Staging non-sensitive config
├── Dockerfile                       # Docker image config
├── pom.xml                          # Maven dependencies
├── HR_PRD.md                        # Product Requirements
├── HR_DB.mermaid                    # Database schema
├── README.md                        # This file
└── DEPLOYMENT.md                    # Deployment guide
```

---

## 🧪 Testing

### Run All Tests

```bash
./mvnw test
```

### Run Specific Test Class

```bash
./mvnw test -Dtest=EmployeeServiceTest
```

### Test Coverage

```bash
./mvnw verify
# Report in target/site/jacoco/index.html
```

---

## 🚀 Deployment

For production deployment instructions, see **[DEPLOYMENT.md](DEPLOYMENT.md)**

Covers:
- Production configuration
- Environment setup
- Database setup
- Docker deployment
- Kubernetes deployment
- Cloud deployment (AWS, Azure, GCP)
- SSL/TLS configuration
- Monitoring and logging
- Backup and recovery
- Security hardening

### Quick Production Deployment

```bash
# Build JAR
./mvnw clean package -DskipTests

# Run with production profile
java -jar target/payroll-api-1.0.0.jar --spring.profiles.active=prod
```

---

## 📋 Common Commands

```bash
# Development
./mvnw spring-boot:run                                    # Run in dev mode
./mvnw spring-boot:run -Dspring-boot.run.profiles=dev    # Run with dev profile
./mvnw clean package                                      # Build JAR
./mvnw test                                               # Run tests

# Production
java -jar payroll-api.jar --spring.profiles.active=prod  # Run in prod mode

# Docker
docker-compose up -d                                      # Start with Docker
docker-compose logs -f                                    # View logs
docker-compose down                                       # Stop containers

# Database
createdb payroll_db                                       # Create database
psql -U postgres -d payroll_db                           # Connect to database

# Logs
tail -f logs/payroll-application.log                     # View logs
grep "ERROR" logs/payroll-application.log                # Find errors
```

---

## 📝 License

This project is licensed under the Apache License 2.0.

---

## 🤝 Support

For support:
- Email: support@jeevantech.com
- Create an issue in the repository
- Check [DEPLOYMENT.md](DEPLOYMENT.md) for deployment help

---

## 📚 Additional Documentation

- **[HR_PRD.md](HR_PRD.md)** - Complete Product Requirements Document
- **[HR_DB.mermaid](HR_DB.mermaid)** - Database Schema Diagram
- **[DEPLOYMENT.md](DEPLOYMENT.md)** - Production Deployment Guide

---

**Last Updated:** November 29, 2025  
**Version:** 1.0.0  
**Built with ❤️ by JeevanTech**
