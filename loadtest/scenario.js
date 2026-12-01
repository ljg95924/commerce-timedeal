// 타임딜 공통 부하 시나리오 (모든 단계에서 동일하게 사용)
// 재고 100개 딜에 사용자 3,000명이 총 5,000건을 동시에 요청한다.
// 실행: k6 run -e BASE_URL=http://localhost:8080 loadtest/scenario.js
import http from 'k6/http';
import exec from 'k6/execution';
import { Counter } from 'k6/metrics';

const BASE_URL = __ENV.BASE_URL || 'http://localhost:8080';
const STOCK = 100;
const USERS = 3000;
const REQUESTS = 5000;

export const options = {
  scenarios: {
    timedeal: {
      executor: 'shared-iterations',
      vus: 200,
      iterations: REQUESTS,
      maxDuration: '2m',
    },
  },
  // 항상 통과하는 기준이다. 요약에 주문 요청(setup·teardown 제외)의 응답 시간이 따로 나오게 하려고 넣었다.
  thresholds: {
    'http_req_duration{name:order}': ['p(95)>=0'],
  },
};

const created = new Counter('order_created');            // 201 주문 성공
const soldOut = new Counter('order_sold_out');           // 409 SOLD_OUT
const alreadyPurchased = new Counter('order_already_purchased'); // 409 ALREADY_PURCHASED
const serverError = new Counter('order_server_error');   // 5xx
const other = new Counter('order_other');                // 그 밖의 응답

export function setup() {
  const res = http.post(`${BASE_URL}/deals`, JSON.stringify({
    name: '부하테스트 딜',
    price: 10000,
    totalQuantity: STOCK,
    startAt: new Date().toISOString(),
  }), { headers: { 'Content-Type': 'application/json' } });
  if (res.status !== 201) {
    throw new Error(`딜 생성 실패: ${res.status} ${res.body}`);
  }
  return { dealId: res.json('id') };
}

export default function (data) {
  // 연속된 iteration 2~3건이 같은 사용자가 되도록 묶는다. (5,000건 / 3,000명)
  // 같은 사용자의 요청이 거의 동시에 들어가야 중복 구매 경쟁 상태가 재현된다.
  const i = exec.scenario.iterationInTest;
  const userId = Math.floor(i * USERS / REQUESTS) + 1;

  const res = http.post(`${BASE_URL}/deals/${data.dealId}/orders`, null, {
    headers: { 'X-User-Id': String(userId) },
    tags: { name: 'order' },
  });

  if (res.status === 201 || res.status === 202) {
    created.add(1);
  } else if (res.status === 409) {
    const code = res.json('code');
    if (code === 'SOLD_OUT') soldOut.add(1);
    else if (code === 'ALREADY_PURCHASED') alreadyPurchased.add(1);
    else other.add(1);
  } else if (res.status >= 500) {
    serverError.add(1);
  } else {
    other.add(1);
  }
}

export function teardown(data) {
  const stats = http.get(`${BASE_URL}/deals/${data.dealId}/stats`).json();
  const oversold = Math.max(0, stats.orderCount - stats.totalQuantity);
  console.log(`
===== 딜 ${data.dealId} 결과 =====
재고            : ${stats.totalQuantity}
남은 재고       : ${stats.remainingQuantity}
주문 수         : ${stats.orderCount}
초과 판매       : ${oversold}
중복 구매 사용자: ${stats.duplicateUserCount}
==================================`);
}
