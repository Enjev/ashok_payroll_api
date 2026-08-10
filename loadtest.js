import http from 'k6/http';
import { check, sleep } from 'k6';
import { randomItem } from 'https://jslib.k6.io/k6-utils/1.2.0/index.js';

export const options = {
    stages: [
        { duration: '15s', target: 100 },  // Ramp up to 100 users
        { duration: '60s', target: 100 },  // Stay at 100 users for 60 seconds
        { duration: '15s', target: 0 },   // Ramp down
    ],
    thresholds: {
        http_req_failed: ['rate<0.05'], // http errors should be less than 5%
        http_req_duration: ['p(95)<1000'], // 95% of requests should be below 1s
    },
};

const BASE_URL = 'http://localhost:8080/api/v1';
const USERNAME = 'madhumitha@jeevantech.in';
const PASSWORD = 'Welcome@123';

const EMPLOYEES = [
    'A10000', 'JDTI011', 'JTD003', 'JTD00334',
    'JTDI008', 'JTDI009', 'JTDI010', 'JTDI03', 'JTIN404'
];

export function setup() {
    console.log('Logging in to get JWT token...');
    const loginRes = http.post(`${BASE_URL}/auth/login`, JSON.stringify({
        username: USERNAME,
        password: PASSWORD
    }), {
        headers: { 'Content-Type': 'application/json' },
    });

    if (loginRes.status !== 200) {
        console.error('Login failed! Status: ' + loginRes.status);
        console.error('Body: ' + loginRes.body);
    }

    const token = loginRes.json('data.accessToken');
    if (!token) {
        throw new Error('Could not get access token');
    }
    return { token: token };
}

export default function (data) {
    const token = data.token;
    const empNo = randomItem(EMPLOYEES);

    const headers = {
        'Authorization': `Bearer ${token}`,
        'Content-Type': 'application/json',
    };

    // 1. Employee Punch In
    const punchPayload = JSON.stringify({
        empNo: empNo,
        punchTime: "2026-08-03T09:00:00",
        punchDirection: "IN",
        branchId: 1,
        deviceId: "K6-TEST",
        latitude: 13.0827,
        longitude: 80.2707,
        accuracy: 10,
        batteryLevel: 90
    });

    let punchRes = http.post(`${BASE_URL}/attendance/punch`, punchPayload, { headers });
    check(punchRes, {
        'Punch successful (201 or 200)': (r) => r.status === 201 || r.status === 200,
    });

    sleep(1);

    // 2. Attendance Summary Processing (Cron calculation manually triggered)
    let processRes = http.post(`${BASE_URL}/attendance/summary/${empNo}/process?date=2026-08-03`, null, { headers });
    check(processRes, {
        'Process successful (200)': (r) => r.status === 200,
    });

    sleep(1);

    // 3. Salary Generation Endpoint
    let generateRes = http.post(`${BASE_URL}/payroll/automation/generate?year=2026&month=8`, null, { headers });
    check(generateRes, {
        'Generate payload trigger (200 or 429)': (r) => r.status === 200 || r.status === 429,
    });

    sleep(2);
}
