# JeevanTech Payroll System - Technical Architecture Document

> **Version:** 2.0.0  
> **Last Updated:** December 30, 2025  
> **Purpose:** Complete technical reference for developers and maintainers

---

## Table of Contents

1. [Executive Summary](#1-executive-summary)
2. [Technology Stack](#2-technology-stack)
3. [Application Architecture](#3-application-architecture)
4. [Project Structure](#4-project-structure)
5. [Database Design](#5-database-design)
6. [Security Architecture](#6-security-architecture)
7. [API Reference](#7-api-reference)
8. [Entity Relationships](#8-entity-relationships)
9. [Service Layer Details](#9-service-layer-details)
10. [Configuration Guide](#10-configuration-guide)
11. [Development Guidelines](#11-development-guidelines)
12. [Deployment Reference](#12-deployment-reference)
13. [Application Improvements](#13-application-improvements)

---

## 1. Executive Summary

### 1.1 What is this Application?

**JeevanTech Payroll System** is an enterprise-grade HR Payroll Management System that provides:

- **Complete Employee Lifecycle Management** - From onboarding to exit
- **Time & Attendance Management (TAMS)** - Shift management, attendance tracking, leave management
- **Role-Based Access Control (RBAC)** - Granular permissions system
- **Master Data Management** - Configurable lookups and hierarchies
- **JWT-Based Authentication** - Secure stateless authentication
- **Comprehensive Audit Trail** - Track all data changes with Hibernate Envers

### 1.2 Key Business Capabilities

| Module | Description |
|--------|-------------|
| **Employee Management** | Create, update, view, and manage employee profiles with all related details |
| **Authentication** | Login, signup, password management, token refresh |
| **User Management** | Create users, assign roles, manage permissions |
| **Master Data** | Manage lookups, geographic hierarchy, education institutions, bank branches |
| **Shift Management** | Define and manage work shifts with grace times |
| **Attendance Tracking** | Raw punch recording, daily summary processing |
| **Leave Management** | Leave types, policies, balances, and request workflows |
| **Permission/On-Duty** | Short-term permission and on-duty request handling |

### 1.3 Quick Facts

| Aspect | Details |
|--------|---------|
| **Language** | Java 21 |
| **Framework** | Spring Boot 4.0.0 |
| **Database** | PostgreSQL 16+ |
| **API Style** | RESTful with OpenAPI 3.0 |
| **Authentication** | JWT (Access + Refresh tokens) |
| **Caching** | Caffeine (in-memory) |
| **Auditing** | Hibernate Envers |
| **Default Port** | 8080 |
| **Swagger UI** | http://localhost:8080/swagger-ui.html |

---

## 2. Technology Stack

### 2.1 Core Technologies

```
┌─────────────────────────────────────────────────────────────────┐
│                         PRESENTATION                             │
│  ┌─────────────┐  ┌─────────────┐  ┌─────────────────────────┐  │
│  │ REST APIs   │  │ Swagger UI  │  │ OpenAPI 3.0 Docs        │  │
│  └─────────────┘  └─────────────┘  └─────────────────────────┘  │
├─────────────────────────────────────────────────────────────────┤
│                          SECURITY                                │
│  ┌─────────────┐  ┌─────────────┐  ┌─────────────────────────┐  │
│  │ Spring Sec  │  │ JWT Tokens  │  │ BCrypt + Rate Limiting  │  │
│  └─────────────┘  └─────────────┘  └─────────────────────────┘  │
├─────────────────────────────────────────────────────────────────┤
│                       BUSINESS LOGIC                             │
│  ┌─────────────┐  ┌─────────────┐  ┌─────────────────────────┐  │
│  │ Services    │  │ MapStruct   │  │ Exception Handling      │  │
│  └─────────────┘  └─────────────┘  └─────────────────────────┘  │
├─────────────────────────────────────────────────────────────────┤
│                       DATA ACCESS                                │
│  ┌─────────────┐  ┌─────────────┐  ┌─────────────────────────┐  │
│  │ JPA/Hibern  │  │ Flyway      │  │ Caffeine Cache          │  │
│  │ + Envers    │  │             │  │                         │  │
│  └─────────────┘  └─────────────┘  └─────────────────────────┘  │
├─────────────────────────────────────────────────────────────────┤
│                        DATABASE                                  │
│  ┌─────────────────────────────────────────────────────────────┐│
│  │                    PostgreSQL 16+                           ││
│  └─────────────────────────────────────────────────────────────┘│
└─────────────────────────────────────────────────────────────────┘
```

### 2.2 Dependencies Overview

| Category | Library | Version | Purpose |
|----------|---------|---------|---------|
| **Core** | Spring Boot | 4.0.0 | Application framework |
| **Web** | Spring Web | 4.0.0 | REST API support |
| **Security** | Spring Security | 4.0.0 | Authentication & Authorization |
| **Data** | Spring Data JPA | 4.0.0 | Database access |
| **Auditing** | Hibernate Envers | 6.x | Entity revision tracking |
| **Database** | PostgreSQL Driver | Latest | Database connectivity |
| **Migration** | Flyway | Latest | Database versioning |
| **JWT** | jjwt-api | 0.12.3 | Token generation/validation |
| **Mapping** | MapStruct | 1.5.5.Final | DTO-Entity mapping |
| **Caching** | Caffeine | 3.x | In-memory caching |
| **Rate Limiting** | Bucket4j | 8.x | API rate limiting |
| **Docs** | Springdoc OpenAPI | 2.7.0 | API documentation |
| **Utility** | Lombok | 1.18.30 | Boilerplate reduction |
| **Monitoring** | Spring Actuator | 4.0.0 | Health & metrics endpoints |
| **PDF** | Apache PDFBox | 3.0.1 | PDF generation |
| **Cloud** | Google Cloud Storage | 2.30.0 | File storage |
| **Testing** | Testcontainers | 1.19.3 | Integration testing |

---

## 3. Application Architecture

### 3.1 Layered Architecture Pattern

```
┌────────────────────────────────────────────────────────────────┐
│                       CLIENT LAYER                              │
│            (Web Browser, Mobile App, API Client)                │
└─────────────────────────────┬──────────────────────────────────┘
                              │ HTTP/HTTPS
                              ▼
┌────────────────────────────────────────────────────────────────┐
│                    CONTROLLER LAYER                             │
│  ┌──────────────┐ ┌──────────────┐ ┌──────────────────────────┐│
│  │AuthController│ │EmployeeCntrl│ │AttendanceController      ││
│  └──────────────┘ └──────────────┘ └──────────────────────────┘│
│  • REST endpoints (@RestController)                             │
│  • Request validation (@Valid)                                  │
│  • Authorization (@PreAuthorize)                                │
│  • Response wrapping (ApiResponse<T>)                           │
└─────────────────────────────┬──────────────────────────────────┘
                              │
                              ▼
┌────────────────────────────────────────────────────────────────┐
│                     SERVICE LAYER                               │
│  ┌──────────────┐ ┌──────────────┐ ┌──────────────────────────┐│
│  │ AuthService  │ │EmployeeSvc  │ │AttendanceService         ││
│  │              │ │+ SubServices│ │LeaveManagementService    ││
│  └──────────────┘ └──────────────┘ └──────────────────────────┘│
│  • Business logic                                               │
│  • Transaction management (@Transactional)                      │
│  • MapStruct DTO conversion                                     │
│  • Caching (@Cacheable)                                         │
└─────────────────────────────┬──────────────────────────────────┘
                              │
                              ▼
┌────────────────────────────────────────────────────────────────┐
│                   REPOSITORY LAYER                              │
│  ┌──────────────┐ ┌──────────────┐ ┌──────────────────────────┐│
│  │AuthUserRepo  │ │EmpMasterRepo│ │TAMS Repositories         ││
│  │              │ │+ EntityGraph│ │                          ││
│  └──────────────┘ └──────────────┘ └──────────────────────────┘│
│  • JpaRepository<Entity, ID>                                    │
│  • @EntityGraph for N+1 prevention                              │
│  • Custom queries with @Query                                   │
└─────────────────────────────┬──────────────────────────────────┘
                              │
                              ▼
┌────────────────────────────────────────────────────────────────┐
│                     ENTITY LAYER                                │
│  ┌──────────────┐ ┌──────────────┐ ┌──────────────────────────┐│
│  │ AuthUser     │ │ EmpMaster   │ │TAMS Entities             ││
│  │              │ │ @Audited    │ │                          ││
│  └──────────────┘ └──────────────┘ └──────────────────────────┘│
│  • JPA entities (@Entity)                                       │
│  • Extends BaseAuditEntity                                      │
│  • Hibernate Envers (@Audited)                                  │
└─────────────────────────────┬──────────────────────────────────┘
                              │
                              ▼
┌────────────────────────────────────────────────────────────────┐
│                     DATABASE LAYER                              │
│                      PostgreSQL 16+                             │
│  • Tables with foreign key constraints                          │
│  • Audit tables (*_AUD) for Envers                              │
│  • Indexes for performance                                      │
└────────────────────────────────────────────────────────────────┘
```

### 3.2 Request Flow

```
1. Client Request
       │
       ▼
2. Rate Limiting Filter (Bucket4j)
   └── Check rate limits for auth endpoints
       │
       ▼
3. JwtAuthenticationFilter
   ├── Extract JWT from Authorization header
   ├── Validate token signature & expiry
   └── Set SecurityContext with UserPrincipal
       │
       ▼
4. Controller
   ├── @PreAuthorize checks permissions
   ├── @Valid validates request body
   └── Delegates to Service
       │
       ▼
5. Service
   ├── Check cache (@Cacheable)
   ├── Business logic execution
   ├── Entity operations via Repository
   ├── MapStruct DTO conversion
   └── Returns Response DTO
       │
       ▼
6. Controller wraps in ApiResponse<T>
       │
       ▼
7. JSON Response to Client
```

---

## 4. Project Structure

### 4.1 Directory Layout

```
payroll-api/
├── src/
│   └── main/
│       ├── java/com/jeevantech/payroll/
│       │   ├── PayrollApplication.java          # Entry point
│       │   │
│       │   ├── config/                          # Configuration
│       │   │   ├── SecurityConfig.java          # Spring Security setup
│       │   │   ├── AuditConfig.java             # JPA Auditing
│       │   │   ├── CacheConfig.java             # Caffeine cache setup
│       │   │   ├── EnversConfig.java            # Hibernate Envers
│       │   │   ├── PaginationConfig.java        # Pagination defaults
│       │   │   ├── RateLimitConfig.java         # Bucket4j rate limiting
│       │   │   ├── OpenApiConfig.java           # Swagger config
│       │   │   └── WebMvcConfig.java            # MVC configuration
│       │   │
│       │   ├── controller/                      # REST Controllers
│       │   │   ├── AuthController.java          # /api/v1/auth/*
│       │   │   ├── EmployeeController.java      # /api/v1/employees/*
│       │   │   ├── MasterDataController.java    # /api/v1/master/*
│       │   │   ├── MasterShiftController.java   # /api/v1/shifts/*
│       │   │   ├── AttendanceController.java    # /api/v1/attendance/*
│       │   │   ├── LeaveController.java         # /api/v1/leave/*
│       │   │   ├── PermissionController.java    # /api/v1/permission/*
│       │   │   └── UserManagementController.java # /api/v1/users/*
│       │   │
│       │   ├── service/                         # Business Logic
│       │   │   ├── AuthService.java
│       │   │   ├── EmployeeService.java         # Orchestrator
│       │   │   ├── employee/                    # Employee sub-services
│       │   │   │   ├── EmployeeContactService.java
│       │   │   │   ├── EmployeeBankService.java
│       │   │   │   ├── EmployeeEducationService.java
│       │   │   │   ├── EmployeeExperienceService.java
│       │   │   │   ├── EmployeeFamilyService.java
│       │   │   │   ├── EmployeeKycService.java
│       │   │   │   ├── EmployeeFitnessService.java
│       │   │   │   ├── EmployeeJobService.java
│       │   │   │   └── EmployeeBenefitService.java
│       │   │   ├── MasterDataService.java       # Cached master data
│       │   │   ├── MasterShiftService.java
│       │   │   ├── AttendanceService.java
│       │   │   ├── LeaveManagementService.java
│       │   │   ├── PermissionService.java
│       │   │   └── UserManagementService.java
│       │   │
│       │   ├── mapper/                          # MapStruct Mappers
│       │   │   ├── ContactMapper.java
│       │   │   ├── BankMapper.java
│       │   │   ├── EducationMapper.java
│       │   │   ├── ExperienceMapper.java
│       │   │   ├── FamilyMapper.java
│       │   │   ├── KycMapper.java
│       │   │   ├── FitnessMapper.java
│       │   │   ├── JobMapper.java
│       │   │   ├── BenefitMapper.java
│       │   │   ├── EmployeeMapper.java
│       │   │   └── MasterDataMapper.java
│       │   │
│       │   ├── repository/                      # Data Access
│       │   │   ├── auth/                        # Auth repositories
│       │   │   ├── employee/                    # Employee repositories
│       │   │   ├── master/                      # Master data repositories
│       │   │   └── tams/                        # TAMS repositories
│       │   │
│       │   ├── entity/                          # JPA Entities
│       │   │   ├── BaseAuditEntity.java         # Base class with audit fields
│       │   │   ├── auth/                        # Auth entities
│       │   │   ├── employee/                    # Employee entities (@Audited)
│       │   │   ├── master/                      # Master entities
│       │   │   └── tams/                        # TAMS entities
│       │   │
│       │   ├── dto/                             # Data Transfer Objects
│       │   │   ├── request/                     # Request DTOs
│       │   │   └── response/                    # Response DTOs
│       │   │
│       │   ├── exception/                       # Exception Handling
│       │   │   └── GlobalExceptionHandler.java  # @ControllerAdvice
│       │   │
│       │   ├── security/                        # Security Components
│       │   │   ├── JwtTokenProvider.java
│       │   │   ├── JwtAuthenticationFilter.java
│       │   │   └── CustomUserDetailsService.java
│       │   │
│       │   ├── filter/                          # Request Filters
│       │   │   └── RequestLoggingFilter.java
│       │   │
│       │   └── util/                            # Utilities
│       │       ├── PasswordValidator.java
│       │       └── PiiMasker.java               # PII masking utility
│       │
│       └── resources/
│           ├── application.yml                  # Main config
│           ├── application-dev.yml              # Dev profile
│           ├── application-prod.yml             # Prod profile
│           ├── logback-spring.xml               # Structured logging config
│           └── db/migration/                    # Flyway migrations (36+ files)
│               ├── V1_001__create_master_tables.sql
│               ├── V1_002__create_employee_tables.sql
│               ├── ...
│               └── V1_036__update_shift_grace_and_duration.sql
│
├── pom.xml                                      # Maven dependencies
├── Dockerfile                                   # Docker image
├── deployment/docker-compose.yml              # Local development
├── README.md                                    # Quick start guide
├── ARCHITECTURE.md                              # This document
├── APPLICATION_IMPROVEMENTS.md                  # Improvement details
├── TAMS_IMPLEMENTATION_SUMMARY.md               # TAMS feature details
├── HR_MASTER_SCHEMA.mermaid                     # Complete database ERD
└── TAMS_SCHEMA.mermaid                          # TAMS-specific ERD
```

### 4.2 Package Responsibilities

| Package | Responsibility |
|---------|----------------|
| `config` | Application configuration, security, caching, rate limiting |
| `controller` | REST endpoints, request handling, response formatting |
| `service` | Business logic, transactions, caching, orchestration |
| `service/employee` | Domain-specific employee detail services |
| `mapper` | MapStruct entity-DTO conversions |
| `repository` | Database access, EntityGraph queries |
| `entity` | JPA entities, table mappings, Envers auditing |
| `dto.request` | Input validation, API contracts |
| `dto.response` | Output formatting, API contracts |
| `exception` | Custom exceptions, global error handling |
| `security` | JWT handling, authentication, authorization |
| `filter` | Request logging, correlation IDs |
| `util` | Helper utilities, PII masking |

---

## 5. Database Design

### 5.1 Schema Overview

The database consists of **4 major domains**:

```
┌─────────────────────────────────────────────────────────────────┐
│                      MASTER DATA DOMAIN                          │
│  ┌─────────────────┐ ┌─────────────────┐ ┌───────────────────┐  │
│  │master_common_   │ │master_geo_tree  │ │master_edu_tree    │  │
│  │lookup           │ │(Country/State/  │ │(University/       │  │
│  │(Categories)     │ │District)        │ │Institution)       │  │
│  └─────────────────┘ └─────────────────┘ └───────────────────┘  │
│  ┌─────────────────┐ ┌─────────────────┐ ┌───────────────────┐  │
│  │master_fin_      │ │master_shift     │ │master_company     │  │
│  │registry (Banks) │ │(Work Shifts)    │ │master_branch      │  │
│  └─────────────────┘ └─────────────────┘ └───────────────────┘  │
└─────────────────────────────────────────────────────────────────┘
                              │
                              │ Referenced by
                              ▼
┌─────────────────────────────────────────────────────────────────┐
│                      EMPLOYEE DOMAIN                             │
│  ┌─────────────────────────────────────────────────────────────┐│
│  │                      emp_master (PK: emp_no)                ││
│  │                      + emp_master_AUD (Envers)              ││
│  └─────────────────────────────────────────────────────────────┘│
│           │                                                      │
│           │ One-to-One / One-to-Many                            │
│           ▼                                                      │
│  ┌───────────────┐ ┌───────────────┐ ┌───────────────────────┐  │
│  │emp_fitness_   │ │emp_contact_   │ │emp_job_detail         │  │
│  │detail         │ │detail (1:N)   │ │+ branch_id FK         │  │
│  └───────────────┘ └───────────────┘ └───────────────────────┘  │
│  ┌───────────────┐ ┌───────────────┐ ┌───────────────────────┐  │
│  │emp_bank_      │ │emp_benefit_   │ │emp_education_detail   │  │
│  │detail (1:N)   │ │detail         │ │(1:N)                  │  │
│  └───────────────┘ └───────────────┘ └───────────────────────┘  │
│  ┌───────────────┐ ┌───────────────┐ ┌───────────────────────┐  │
│  │emp_experience_│ │emp_family_    │ │emp_kyc_detail         │  │
│  │detail (1:N)   │ │detail (1:N)   │ │(1:N)                  │  │
│  └───────────────┘ └───────────────┘ └───────────────────────┘  │
└─────────────────────────────────────────────────────────────────┘
                              │
                              │ Linked via emp_no
                              ▼
┌─────────────────────────────────────────────────────────────────┐
│                   AUTHENTICATION DOMAIN                          │
│  ┌─────────────────────────────────────────────────────────────┐│
│  │                 auth_user (FK: emp_no)                      ││
│  └─────────────────────────────────────────────────────────────┘│
│           │                                                      │
│           │ Many-to-Many                                        │
│           ▼                                                      │
│  ┌───────────────┐          ┌───────────────────────────────┐   │
│  │ auth_role     │──────────│ auth_role_permission          │   │
│  └───────────────┘          └───────────────────────────────┘   │
│           │                          │                           │
│           ▼                          ▼                           │
│  ┌───────────────┐          ┌───────────────────────────────┐   │
│  │auth_user_role │          │ auth_permission               │   │
│  └───────────────┘          └───────────────────────────────┘   │
│  ┌───────────────┐ ┌───────────────┐ ┌───────────────────────┐  │
│  │auth_entity    │ │auth_operation │ │auth_entity_operation  │  │
│  └───────────────┘ └───────────────┘ └───────────────────────┘  │
│  ┌───────────────────────────────────────────────────────────┐  │
│  │                 auth_access_role                          │  │
│  └───────────────────────────────────────────────────────────┘  │
└─────────────────────────────────────────────────────────────────┘
                              │
                              │ Employee attendance
                              ▼
┌─────────────────────────────────────────────────────────────────┐
│                   TAMS DOMAIN (Time & Attendance)                │
│  ┌───────────────┐ ┌───────────────┐ ┌───────────────────────┐  │
│  │emp_shift_     │ │emp_attend_    │ │emp_attend_daily_      │  │
│  │roster         │ │raw_punch      │ │summary                │  │
│  └───────────────┘ └───────────────┘ └───────────────────────┘  │
│  ┌───────────────┐ ┌───────────────┐ ┌───────────────────────┐  │
│  │emp_overtime   │ │emp_leave_     │ │emp_leave_req_header   │  │
│  │               │ │balance        │ │emp_leave_req_detail   │  │
│  └───────────────┘ └───────────────┘ └───────────────────────┘  │
│  ┌───────────────┐ ┌───────────────┐ ┌───────────────────────┐  │
│  │emp_permission │ │master_leave_  │ │master_holiday         │  │
│  │               │ │type           │ │                       │  │
│  └───────────────┘ └───────────────┘ └───────────────────────┘  │
└─────────────────────────────────────────────────────────────────┘
```

### 5.2 Master Shift Table (Updated Schema)

The `master_shift` table has been updated to use time-based grace periods:

| Column | Type | Description |
|--------|------|-------------|
| `shift_id` | INTEGER PK | Primary key |
| `shift_code` | VARCHAR(20) | Unique shift code |
| `shift_name` | VARCHAR(100) | Shift name |
| `start_time` | TIME | Shift start time |
| `end_time` | TIME | Shift end time |
| `grace_in_time` | TIME | Grace time for late entry (e.g., 09:15 if shift starts at 09:00) |
| `grace_out_time` | TIME | Grace time for early exit (e.g., 17:45 if shift ends at 18:00) |
| `work_duration_mins` | INTEGER | Expected work duration in minutes |
| `break_duration_mins` | INTEGER | Break duration in minutes |
| `is_active` | BOOLEAN | Active status |

### 5.3 Audit Tables (Hibernate Envers)

All `@Audited` entities have corresponding audit tables:

| Entity Table | Audit Table | Purpose |
|--------------|-------------|---------|
| `emp_master` | `emp_master_AUD` | Employee master history |
| `emp_job_detail` | `emp_job_detail_AUD` | Job detail history |
| `emp_contact_detail` | `emp_contact_detail_AUD` | Contact history |
| ... | ... | Other audited entities |
| `REVINFO` | - | Revision metadata (ID, timestamp, user) |

### 5.4 Flyway Migrations

Migrations use zero-padded naming convention (`V1_XXX__`) for correct ordering:

```
V1_001__create_master_tables.sql
V1_002__create_employee_tables.sql
V1_003__create_auth_tables.sql
...
V1_035__create_envers_audit_tables.sql
V1_036__update_shift_grace_and_duration.sql
```

---

## 6. Security Architecture

### 6.1 Authentication Flow

```
┌─────────────────────────────────────────────────────────────────┐
│                      LOGIN FLOW                                  │
└─────────────────────────────────────────────────────────────────┘

1. POST /api/v1/auth/login
   Request: { "username": "admin", "password": "Admin@123" }
                              │
                              ▼
2. Rate Limit Check (Bucket4j)
   └── 5 attempts per minute per IP
                              │
                              ▼
3. AuthenticationManager.authenticate()
   └── CustomUserDetailsService.loadUserByUsername()
       └── AuthUserRepository.findByUsername()
                              │
                              ▼
4. Password Verification (BCrypt)
   └── PasswordEncoder.matches(rawPassword, encodedPassword)
                              │
                              ▼
5. Generate Tokens (JwtTokenProvider)
   ├── Access Token (1 hour expiry)
   │   Claims: userId, empNo, username, authorities, type="access"
   └── Refresh Token (24 hours expiry)
       Claims: userId, username, type="refresh"
                              │
                              ▼
6. Response:
   {
     "accessToken": "eyJhbG...",
     "refreshToken": "eyJhbG...",
     "tokenType": "Bearer",
     "expiresIn": 3600,
     "user": { "userId": 1, "username": "admin", "roles": ["SUPER_ADMIN"] }
   }
```

### 6.2 Rate Limiting

| Endpoint | Limit | Window | Per |
|----------|-------|--------|-----|
| `/api/v1/auth/login` | 5 requests | 1 minute | IP address |
| `/api/v1/auth/signup` | 3 requests | 1 minute | IP address |
| `/api/v1/auth/forgot-password` | 3 requests | 1 minute | IP address |
| `/api/v1/auth/reset-password` | 3 requests | 1 minute | IP address |

### 6.3 Actuator Security

| Endpoint | Access | Purpose |
|----------|--------|---------|
| `/actuator/health` | Public | Load balancer health checks |
| `/actuator/health/**` | Public | Detailed health (shows details when authorized) |
| `/actuator/info` | Public | Application info |
| `/actuator/metrics` | ADMIN | Performance metrics |
| `/actuator/caches` | ADMIN | Cache statistics |

### 6.4 Roles and Permissions

| Role | Description | Permissions |
|------|-------------|-------------|
| `SUPER_ADMIN` | Full system access | All permissions |
| `HR_ADMIN` | HR Administrator | Employee CRUD, Master CRUD, User management, Reports |
| `HR_MANAGER` | HR Manager | Employee CRUD (no delete), Master read, Reports |
| `EMPLOYEE` | Regular Employee | Read own data only |
| `PAYROLL_ADMIN` | Payroll Administrator | Employee read, Payroll CRUD, Reports |
| `FINANCE_MANAGER` | Finance Manager | Employee read, Payroll read/process, Reports |

---

## 7. API Reference

### 7.1 API Response Format

#### Success Response

```json
{
  "status": "success",
  "message": "Operation completed successfully",
  "data": { /* Response payload */ },
  "timestamp": "2025-12-30T10:30:00"
}
```

#### Error Response

```json
{
  "status": "error",
  "message": "User-friendly error message",
  "errors": [
    { "field": "empName", "message": "Employee name is required" }
  ],
  "timestamp": "2025-12-30T10:30:00",
  "path": "/api/v1/employees"
}
```

### 7.2 Endpoint Summary

| Module | Base Path | Key Endpoints |
|--------|-----------|---------------|
| **Auth** | `/api/v1/auth` | login, signup, refresh, change-password |
| **Employee** | `/api/v1/employees` | CRUD, search, pagination |
| **Master Data** | `/api/v1/master` | lookups, geo-tree, edu-tree, fin-registry |
| **Shifts** | `/api/v1/shifts` | CRUD, active shifts |
| **Attendance** | `/api/v1/attendance` | punch, daily-summary, monthly-report |
| **Leave** | `/api/v1/leave` | types, balance, requests, approval |
| **Permission** | `/api/v1/permission` | requests, approval |
| **Users** | `/api/v1/users` | CRUD, role assignment |

---

## 8. Entity Relationships

### 8.1 BaseAuditEntity

All entities extend this base class for automatic audit tracking:

```java
@MappedSuperclass
@EntityListeners(AuditingEntityListener.class)
public abstract class BaseAuditEntity {
    
    @CreatedBy
    @Column(name = "created_by", updatable = false)
    private String createdBy;
    
    @CreatedDate
    @Column(name = "created_date_time", updatable = false)
    private LocalDateTime createdDateTime;
    
    @LastModifiedBy
    @Column(name = "updated_by")
    private String updatedBy;
    
    @LastModifiedDate
    @Column(name = "updated_date_time")
    private LocalDateTime updatedDateTime;
}
```

### 8.2 EmpMaster Entity (Central Entity)

```java
@Entity
@Audited  // Hibernate Envers
@Table(name = "emp_master")
public class EmpMaster extends BaseAuditEntity {
    
    @Id
    @Column(name = "emp_no", length = 10)
    private String empNo;
    
    // Lookup references with Envers handling
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "nationality_fk")
    @Audited(targetAuditMode = RelationTargetAuditMode.NOT_AUDITED)
    private MasterCommonLookup nationality;
    
    // One-to-One relationships
    @OneToOne(mappedBy = "employee", cascade = CascadeType.ALL, orphanRemoval = true)
    private EmpFitnessDetail fitnessDetail;
    
    // One-to-Many relationships
    @OneToMany(mappedBy = "employee", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<EmpContactDetail> contactDetails;
    
    @OneToMany(mappedBy = "employee", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<EmpBankDetail> bankDetails;
    
    // ... other relationships
}
```

---

## 9. Service Layer Details

### 9.1 Employee Service Architecture

The original `EmployeeService` (1279 lines) was refactored into focused services:

```
EmployeeService (Orchestrator)
    ├── EmployeeContactService
    ├── EmployeeBankService
    ├── EmployeeEducationService
    ├── EmployeeExperienceService
    ├── EmployeeFamilyService
    ├── EmployeeKycService
    ├── EmployeeFitnessService
    ├── EmployeeJobService
    └── EmployeeBenefitService
```

### 9.2 Caching Strategy

`MasterDataService` uses Caffeine cache with Spring's `@Cacheable`:

| Cache Name | Purpose | TTL |
|------------|---------|-----|
| `lookups` | Individual lookup entries | 30 min |
| `lookupsByCategory` | Lookups grouped by category | 30 min |
| `geoTree` | Geographic hierarchy | 30 min |
| `eduTree` | Education hierarchy | 30 min |
| `finRegistry` | Bank/IFSC registry | 30 min |
| `companies` | Company master data | 30 min |
| `branches` | Branch master data | 30 min |
| `shifts` | Shift definitions | 30 min |
| `leaveTypes` | Leave type definitions | 30 min |
| `holidays` | Holiday calendar | 30 min |

### 9.3 EntityGraph Performance

`EmpMasterRepository` uses `@EntityGraph` to prevent N+1 queries:

```java
@EntityGraph(attributePaths = {
    "jobDetail",
    "jobDetail.category",
    "jobDetail.department",
    "jobDetail.designation",
    "jobDetail.branch",
    "fitnessDetail",
    "benefitDetail",
    "nationality",
    "nativeStateGeo",
    "motherTongue"
})
@Query("SELECT e FROM EmpMaster e WHERE e.empNo = :empNo")
Optional<EmpMaster> findByIdWithAllDetails(@Param("empNo") String empNo);
```

**Performance Impact:**
- Full employee fetch: 15+ queries → 3-4 queries
- Employee list (20 items): 300+ queries → 1 query

---

## 10. Configuration Guide

### 10.1 Environment Variables

| Variable | Description | Required | Default |
|----------|-------------|----------|---------|
| `DATABASE_URL` | PostgreSQL connection URL | Yes | - |
| `DATABASE_USERNAME` | Database username | Yes | - |
| `DATABASE_PASSWORD` | Database password | Yes | - |
| `JWT_SECRET_KEY` | JWT signing secret (min 32 chars) | Yes | - |
| `SPRING_PROFILES_ACTIVE` | Active profile (dev/prod) | No | default |
| `FILE_UPLOAD_DIR` | File upload directory | No | /uploads |

### 10.2 Application Profiles

#### Development Profile (application-dev.yml)

```yaml
spring:
  jpa:
    show-sql: true
    hibernate:
      ddl-auto: update

logging:
  level:
    com.jeevantech.payroll: DEBUG
    org.hibernate.SQL: DEBUG
```

#### Production Profile (application-prod.yml)

```yaml
spring:
  jpa:
    hibernate:
      ddl-auto: validate
    show-sql: false

logging:
  level:
    com.jeevantech.payroll: INFO
    org.hibernate.SQL: WARN
```

---

## 11. Development Guidelines

### 11.1 Code Standards

| Type | Convention | Example |
|------|------------|---------|
| Classes | PascalCase | `EmployeeService`, `AuthController` |
| Methods | camelCase | `createEmployee`, `findById` |
| Variables | camelCase | `empNo`, `userId` |
| Constants | UPPER_SNAKE_CASE | `MAX_PAGE_SIZE`, `CACHE_LOOKUPS` |
| Database Tables | snake_case | `emp_master`, `auth_user` |
| Database Columns | snake_case | `emp_no`, `created_by` |

### 11.2 Layer Rules

1. **Controllers** - HTTP concerns only, use `@Valid`, `@PreAuthorize`, return `ApiResponse<T>`
2. **Services** - Business logic, `@Transactional`, `@Cacheable`, MapStruct conversions
3. **Repositories** - `JpaRepository`, `@EntityGraph`, custom `@Query`
4. **Entities** - Extend `BaseAuditEntity`, `@Audited` for Envers, never expose in API
5. **DTOs** - Separate Request/Response, validation annotations

---

## 12. Deployment Reference

### 12.1 Quick Start

```bash
# Clone and navigate
git clone <repository-url>
cd payroll-api

# Set environment variables
export DATABASE_URL=jdbc:postgresql://localhost:5432/payroll_db
export DATABASE_USERNAME=jeevantech
export DATABASE_PASSWORD=your_password
export JWT_SECRET_KEY=your-secret-key-minimum-32-characters-long

# Create database
createdb payroll_db

# Run application
./mvnw spring-boot:run -Dspring-boot.run.profiles=dev

# Access
# Application: http://localhost:8080
# Swagger UI: http://localhost:8080/swagger-ui.html
# Health: http://localhost:8080/actuator/health
```

### 12.2 Docker Deployment

```bash
# Build image
docker build -t payroll-api:2.0.0 .

# Run with Docker Compose
docker-compose up -d

# View logs
docker-compose logs -f
```

### 12.3 Production Checklist

- [ ] Set `spring.profiles.active=prod`
- [ ] Use `hibernate.ddl-auto=validate`
- [ ] Configure strong JWT secret (32+ chars)
- [ ] Set up SSL/TLS
- [ ] Configure database connection pool
- [ ] Set up log rotation
- [ ] Configure backup schedule
- [ ] Enable monitoring (Prometheus/Grafana)
- [ ] Set up health checks
- [ ] Review rate limiting configuration
- [ ] Verify Envers audit tables created

### 12.4 Default Credentials

```
Username: admin
Password: Admin@123
```

⚠️ **Change immediately after first login!**

---

## 13. Application Improvements

### Recent Improvements (v2.0.0)

| Improvement | Impact |
|-------------|--------|
| **God Class Refactoring** | EmployeeService split into 9 focused services |
| **Logging** | System.out → SLF4J with structured logging |
| **Caching** | Caffeine cache for master data (30 min TTL) |
| **MapStruct** | Compile-time DTO mapping |
| **Flyway Naming** | Zero-padded migration names (V1_XXX__) |
| **Actuator Security** | Role-based access (health/info public, others ADMIN) |
| **Pagination** | Centralized config (default 20, max 100) |
| **Rate Limiting** | Bucket4j for auth endpoints (5 req/min) |
| **EntityGraph** | N+1 prevention (90%+ query reduction) |
| **PII Masking** | Email, phone, Aadhaar masking in logs |
| **Envers Auditing** | Complete entity revision tracking |
| **Shift Schema Update** | Time-based grace periods, work/break durations |

For detailed information, see [APPLICATION_IMPROVEMENTS.md](APPLICATION_IMPROVEMENTS.md).

---

## Appendix A: HTTP Status Codes

| Code | Meaning | When Used |
|------|---------|-----------|
| 200 | OK | Successful GET, PUT |
| 201 | Created | Successful POST |
| 204 | No Content | Successful DELETE |
| 400 | Bad Request | Validation errors |
| 401 | Unauthorized | Authentication failed |
| 403 | Forbidden | Authorization failed |
| 404 | Not Found | Resource not found |
| 409 | Conflict | Duplicate entry |
| 429 | Too Many Requests | Rate limit exceeded |
| 500 | Internal Server Error | Unexpected errors |

---

## Appendix B: Related Documentation

- **[README.md](README.md)** - Quick start guide
- **[APPLICATION_IMPROVEMENTS.md](APPLICATION_IMPROVEMENTS.md)** - Detailed improvement docs
- **[TAMS_IMPLEMENTATION_SUMMARY.md](TAMS_IMPLEMENTATION_SUMMARY.md)** - TAMS feature details
- **[HR_MASTER_SCHEMA.mermaid](HR_MASTER_SCHEMA.mermaid)** - Complete database ERD
- **[TAMS_SCHEMA.mermaid](TAMS_SCHEMA.mermaid)** - TAMS-specific ERD

---

**Document Version:** 2.0.0  
**Created:** December 26, 2025  
**Last Updated:** December 30, 2025  
**Maintained by:** JeevanTech Development Team
