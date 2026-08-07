import http from 'k6/http';
import { check } from 'k6';
import { randomItem } from 'https://jslib.k6.io/k6-utils/1.2.0/index.js';

export const options = {
    scenarios: {
        punch_spike: {
            executor: 'constant-arrival-rate',
            rate: 100, // 100 requests per...
            timeUnit: '1s', // ... second
            duration: '1m', // run for 1 minute
            preAllocatedVUs: 100,
            maxVUs: 500,
        },
    },
    thresholds: {
        http_req_failed: ['rate<0.05'], // http errors should be less than 5%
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

    // Employee Punch In ONLY (to test max throughput of this specific endpoint)
    const punchPayload = JSON.stringify({
        empNo: empNo,
        punchTime: new Date().toISOString(), // Use current time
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
}
