# Frontend Team - Backend Permission Updates

## Overview
We have successfully implemented role-based access control (RBAC) for the new **Dashboard** and **HR Overview** pages. The backend is now live and ready for frontend integration.

---

## New Permission Entities

### 1. DASHBOARD
- **Purpose**: Employee dashboard showing personal metrics
- **Permission Code**: `DASHBOARD:VIEW_ALL`
- **Operation**: `VIEW_ALL` (view dashboard data)

### 2. HR_OVERVIEW
- **Purpose**: HR manager/admin dashboard with organization-wide metrics
- **Permission Code**: `HR_OVERVIEW:VIEW_ALL`
- **Operation**: `VIEW_ALL` (view all HR data)

---

## Role-Based Access Matrix

| Role | DASHBOARD | HR_OVERVIEW | Purpose |
|------|-----------|-------------|---------|
| **EMPLOYEE** | ✅ VIEW_ALL | ❌ | View own dashboard only |
| **HR_MANAGER** | ✅ VIEW_ALL | ✅ VIEW_ALL | View personal + HR overview |
| **HR_ADMIN** | ✅ VIEW_ALL | ✅ VIEW_ALL | Full dashboard access |
| **PAYROLL_ADMIN** | ✅ VIEW_ALL | ✅ VIEW_ALL | View reports & dashboards |
| **SUPER_ADMIN** | ✅ VIEW_ALL | ✅ VIEW_ALL | Full system access |
| **FINANCE_MANAGER** | ✅ VIEW_ALL | ❌ | View reports only |

---

## API Endpoints

### Dashboard Endpoints
Base URL: `/api/v1/dashboard`

```
GET /employee/{empNo}
├─ Permission: DASHBOARD:VIEW_ALL
├─ Description: Get dashboard for specific employee
└─ Parameters: year (optional), month (optional)

GET /employee/current
├─ Permission: DASHBOARD:VIEW_ALL
├─ Description: Get current logged-in employee's dashboard
└─ Response: DashboardResponse
```

### HR Overview Endpoints
Base URL: `/api/v1/hr-overview`

```
GET /summary
├─ Permission: HR_OVERVIEW:VIEW_ALL
├─ Description: Get organization-wide HR overview
└─ Parameters: year (optional), month (optional)

GET /summary/current
├─ Permission: HR_OVERVIEW:VIEW_ALL
├─ Description: Get current HR overview (current month/year)
└─ Response: HrOverviewResponse

GET /department
├─ Permission: HR_OVERVIEW:VIEW_ALL
├─ Description: Get department-wise summaries
└─ Parameters: year (optional), month (optional)
└─ Response: List<HrDepartmentSummaryResponse>

GET /admin-stats
├─ Permission: HR_OVERVIEW:VIEW_ALL
├─ Description: Get admin statistics (detailed analytics)
└─ Response: Admin statistics object
```

---

## Response Models

### DashboardResponse
```json
{
  "empNo": "EMP001",
  "empName": "John Doe",
  "designation": "Software Engineer",
  "department": "IT",
  "reportingMonth": "2024-05",
  
  "totalWorkingDays": 22,
  "daysPresent": 21,
  "daysAbsent": 1,
  "leavesTaken": 2,
  "pendingApprovals": 0,
  "attendancePercentage": 95.5,
  
  "totalLeaveBalance": 12,
  "casualLeaveBalance": 4,
  "sickLeaveBalance": 3,
  "earnedLeaveBalance": 5,
  "pendingLeaveRequests": 1,
  
  "ctc": 600000,
  "baseSalary": 400000,
  "ytdEarnings": 2400000,
  "lastPayslipDate": "2024-05-31",
  "nextSalaryDate": "2024-06-30"
}
```

### HrOverviewResponse
```json
{
  "reportingMonth": "2024-05",
  "reportingYear": 2024,
  
  "totalEmployees": 250,
  "newJoiners": 3,
  "separations": 1,
  "maleEmployees": 150,
  "femaleEmployees": 100,
  
  "employeesPresent": 235,
  "employeesAbsent": 10,
  "employeesOnLeave": 5,
  "averageAttendancePercentage": 94.0,
  "pendingPunchConfirmations": 2,
  
  "pendingLeaveRequests": 5,
  "approvedLeaves": 45,
  "rejectedLeaves": 2,
  
  "totalSalaryCost": 150000000,
  "salaryProcessingStatus": 85,
  "payslipsGenerated": 245,
  "pendingPayslips": 5,
  
  "totalDepartments": 8,
  "departmentSummaries": [...]
}
```

### HrDepartmentSummaryResponse
```json
{
  "departmentId": 1,
  "departmentName": "IT",
  "departmentCode": "IT-001",
  
  "totalEmployees": 45,
  "employeesPresent": 42,
  "employeesAbsent": 2,
  "employeesOnLeave": 1,
  "attendancePercentage": 93.3,
  
  "departmentSalaryCost": 18000000,
  "pendingLeaveRequests": 2
}
```

---

## Implementation Checklist for Frontend

### Authentication
- [ ] Verify JWT token is sent with each request
- [ ] Implement token refresh if needed
- [ ] Handle 403 Forbidden responses (insufficient permissions)

### Dashboard Page
- [ ] Create `/dashboard` route
- [ ] Call `GET /api/v1/dashboard/employee/current` on load
- [ ] Display employee personal metrics:
  - [ ] Attendance summary
  - [ ] Leave balance summary
  - [ ] Salary information
- [ ] Add year/month filter (optional)
- [ ] Handle loading and error states

### HR Overview Page
- [ ] Create `/hr-overview` route (restricted to HR_MANAGER+)
- [ ] Call `GET /api/v1/hr-overview/summary/current` on load
- [ ] Display organization metrics:
  - [ ] Employee counts
  - [ ] Attendance metrics
  - [ ] Leave summary
  - [ ] Payroll status
- [ ] Tab/Section for department summaries:
  - [ ] Call `GET /api/v1/hr-overview/department`
  - [ ] Display per-department metrics
- [ ] Add year/month filter (optional)
- [ ] Handle loading and error states

### Permission Checks
- [ ] Check user permissions before showing pages
- [ ] Hide HR Overview for non-authorized roles
- [ ] Show appropriate error message for 403 responses
- [ ] Redirect to dashboard if user lacks HR_OVERVIEW permission

### Error Handling
```javascript
// Example: Handle permission error
if (response.status === 403) {
  // User doesn't have DASHBOARD:VIEW_ALL or HR_OVERVIEW:VIEW_ALL
  showErrorMessage("You don't have permission to view this page");
  redirectToDashboard();
}
```

---

## Database Migrations

Two migrations have been applied:
- `V1_102__insert_dashboard_hr_overview_rbac_permissions.sql` - Creates entities and operations
- `V1_103__assign_dashboard_hr_overview_role_permissions.sql` - Assigns role permissions

**No additional setup needed** - migrations run automatically on application startup.

---

## Testing the API

### Using Curl/Postman

```bash
# Get employee dashboard
curl -H "Authorization: Bearer <JWT_TOKEN>" \
  http://localhost:8080/api/v1/dashboard/employee/current

# Get HR overview
curl -H "Authorization: Bearer <JWT_TOKEN>" \
  http://localhost:8080/api/v1/hr-overview/summary/current

# Get department summaries
curl -H "Authorization: Bearer <JWT_TOKEN>" \
  http://localhost:8080/api/v1/hr-overview/department?year=2024&month=5
```

### Testing Permissions
- Use tokens from different roles (EMPLOYEE, HR_MANAGER, HR_ADMIN)
- Verify that EMPLOYEE role can only access DASHBOARD
- Verify that HR_MANAGER+ can access both DASHBOARD and HR_OVERVIEW
- Test that missing permissions return 403

---

## Next Steps

1. **Frontend Development**: Start implementing dashboard UI components
2. **Integration Testing**: Test API with actual JWT tokens from auth service
3. **API Documentation**: Review Swagger/OpenAPI docs at `/swagger-ui.html`
4. **Performance**: Monitor API response times with different data volumes

---

## Questions or Issues?

Contact backend team if you encounter:
- 401 Unauthorized (authentication issue)
- 403 Forbidden (permission issue)
- 500 Internal Server Error
- Missing or incorrect data in responses

**Backend Team** | Payroll API v1.0.0 | May 22, 2026
