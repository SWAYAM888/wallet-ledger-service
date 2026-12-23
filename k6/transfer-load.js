// Load test for POST /api/v1/transfers.
// Run against the Docker Compose stack with the rate limit raised, for example:
//   RATE_LIMIT_TRANSFERS_PER_MINUTE=1000000 docker compose up -d --build
//   k6 run k6/transfer-load.js
import http from 'k6/http';
import { check } from 'k6';

const BASE_URL = __ENV.BASE_URL || 'http://localhost:8080';
const JSON_HEADERS = { 'Content-Type': 'application/json' };

export const options = {
  vus: Number(__ENV.VUS || 50),
  duration: __ENV.DURATION || '30s',
  thresholds: {
    http_req_failed: ['rate<0.01'],
  },
};

export function setup() {
  const ids = [];
  for (let i = 0; i < 20; i++) {
    const created = http.post(
      `${BASE_URL}/api/v1/accounts`,
      JSON.stringify({ ownerName: `Load test ${i}` }),
      { headers: JSON_HEADERS },
    );
    const id = created.json('id');
    http.post(
      `${BASE_URL}/api/v1/accounts/${id}/deposit`,
      JSON.stringify({ amount: 100000000 }),
      { headers: JSON_HEADERS },
    );
    ids.push(id);
  }
  return { ids };
}

export default function (data) {
  const from = data.ids[Math.floor(Math.random() * data.ids.length)];
  let to = from;
  while (to === from) {
    to = data.ids[Math.floor(Math.random() * data.ids.length)];
  }
  const response = http.post(
    `${BASE_URL}/api/v1/transfers`,
    JSON.stringify({ fromAccountId: from, toAccountId: to, amount: 100 }),
    { headers: { ...JSON_HEADERS, 'Idempotency-Key': `k6-${__VU}-${__ITER}-${Date.now()}` } },
  );
  check(response, { 'transfer created (201)': (r) => r.status === 201 });
}
