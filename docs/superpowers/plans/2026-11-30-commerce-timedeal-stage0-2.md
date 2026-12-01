# 커머스 타임딜 0~2단계 Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 선착순 타임딜 주문을 DB 단독(0단계) → Redis 원자 차감(1단계) → Kafka 비동기 확정(2단계)으로 발전시키며, 단계마다 같은 k6 시나리오로 수치를 남긴다.

**Architecture:** Gradle 멀티모듈(`common`, `order-api`, `order-consumer`). 0~1단계는 order-api 단독으로 동작하고, 2단계에서 order-api는 Redis 차감 + Kafka 발행만, order-consumer가 DB 저장·모의 결제·보상을 맡는다. 단계 완료 시 Git 태그(`stage-0`, `stage-1`, `stage-2`)로 보존한다.

**Tech Stack:** Java 21, Spring Boot 3.5.x, Spring Data JPA, MySQL 8.4, Spring Data Redis + Redisson, Spring Kafka, Kafka 3.9(KRaft), Testcontainers, k6

**Spec:** `docs/superpowers/specs/2026-11-30-commerce-timedeal-design.md` (3·4단계는 별도 계획으로 작성)

## Global Constraints

- Java 21, Spring Boot 3.x, Gradle 멀티모듈. 루트 패키지 `com.timedeal`
- 인프라는 `infra/docker-compose.yml` 하나로 실행: `mysql:8.4`, `redis:7.4`, `apache/kafka:3.9.0`(KRaft, 브로커 1대)
- 인증 없음. 사용자는 요청 헤더 `X-User-Id`(양의 정수)로 식별
- 규칙: 1인 1딜 1개(확정 기준), `now >= startAt`부터 주문 가능, 재고 0이면 즉시 품절 응답
- k6 공통 시나리오(모든 단계 동일): 재고 100, 사용자 3,000명, 총 5,000건 요청(`userId = floor(iteration × 3000 / 5000) + 1`, 같은 사용자의 요청이 연속으로 붙어 동시에 들어가게 한다)
- 통합 테스트는 Testcontainers로 실제 MySQL/Redis/Kafka 사용
- 커밋 메시지는 한국어로 기능을 설명한다
- 에러 응답 형식: `{"code": "<CODE>", "message": "<설명>"}`. 코드와 상태: `DEAL_NOT_FOUND`(404), `NOT_STARTED`(400), `SOLD_OUT`(409), `ALREADY_PURCHASED`(409), `INVALID_USER`(400), `ORDER_NOT_FOUND`(404), `PUBLISH_FAILED`(503)

## Review Focus

1. 존재하지 않는 dealId로 주문 → 500이 아니라 404 `DEAL_NOT_FOUND` (Task 2, Task 5 테스트)
2. `X-User-Id` 누락·숫자 아님·0 이하 → 400 `INVALID_USER` (Task 2 테스트)
3. 판매 시작 시각 경계: `startAt == now`이면 허용, 1ms 전이면 `NOT_STARTED` (Task 2, Task 5 테스트)
4. 결제 실패 메시지가 재전달됨(컨슈머 재시작 등) → 주문 1건, 재고 복원도 1회만 (Task 10 테스트)
5. 품절 후 누군가의 결제가 실패해 재고가 복원되면 → 다른 사용자가 다시 구매할 수 있고, 실패한 본인도 재구매 가능 (Task 10 테스트)

---

## 파일 구조

```
commerce-timedeal/
├─ settings.gradle.kts, build.gradle.kts
├─ infra/docker-compose.yml
├─ loadtest/scenario.js, loadtest/README.md
├─ README.md                                  단계별 문제 → 시도 → 결과 기록
├─ common/src/main/java/com/timedeal/common/
│   ├─ order/Order.java, OrderStatus.java, OrderRepository.java
│   └─ event/OrderRequestedEvent.java
├─ order-api/src/main/java/com/timedeal/api/
│   ├─ deal/Deal.java, DealRepository.java, DealController.java, DealService.java
│   ├─ order/OrderController.java, OrderService.java, PurchaseResult.java
│   ├─ stock/StockStrategy.java, DbStockStrategy.java, RedisLuaStockStrategy.java, RedisLockStockStrategy.java, RedisStockKeys.java
│   ├─ order/OrderPublisher.java, PendingOrderStore.java          (2단계)
│   └─ support/ErrorResponse.java, GlobalExceptionHandler.java, UserIdArgumentResolver.java
└─ order-consumer/src/main/java/com/timedeal/consumer/
    ├─ OrderRequestedListener.java, OrderConfirmService.java
    ├─ payment/PaymentGateway.java, MockPaymentGateway.java
    ├─ StockCompensator.java
    └─ config/KafkaConsumerConfig.java, DltListener.java
```

---

# 0단계 — 기준선

### Task 1: 프로젝트 골격, 인프라, 타임딜 생성·조회

**Files:**
- Create: `settings.gradle.kts`, `build.gradle.kts`, 각 모듈 `build.gradle.kts`, `infra/docker-compose.yml`, `.gitignore`
- Create: `order-api/.../deal/Deal.java`, `DealRepository.java`, `DealService.java`, `DealController.java`, `support/*`
- Test: `order-api/src/test/java/com/timedeal/api/deal/DealControllerTest.java`

**Interfaces:**
- Produces:
  - `Deal`(id Long auto, name String, price long, totalQuantity int, remainingQuantity int, startAt Instant)
  - `POST /deals` body `{name, price, totalQuantity, startAt}` → 201 `{id}`
  - `GET /deals/{id}` → 200 `{id, name, price, totalQuantity, remainingQuantity, startAt}`, 없으면 404 `DEAL_NOT_FOUND`
  - `DealService.create(CreateDealRequest) -> long`, `DealService.get(long id) -> Deal`
  - `GlobalExceptionHandler`가 `TimedealException(ErrorCode)`를 위 에러 형식으로 변환

- [ ] **Step 1:** `git init`, Gradle 멀티모듈 구성. `docker-compose.yml`에 MySQL(DB `timedeal`), Redis, Kafka(KRaft, 호스트 포트 9092) 정의
- [ ] **Step 2:** 실행 확인 — `docker compose -f infra/docker-compose.yml up -d` 후 `docker compose ps`에서 3개 모두 running
- [ ] **Step 3: 실패하는 테스트 작성**

```java
@Test void 타임딜_생성후_조회() {
    // POST /deals {name:"한정판", price:10000, totalQuantity:100, startAt:"2026-12-01T00:00:00Z"} → 201, id
    // GET /deals/{id} → remainingQuantity == 100, totalQuantity == 100
}
@Test void 없는_타임딜_조회시_404() { // GET /deals/999999 → 404, code == "DEAL_NOT_FOUND"
}
```
- [ ] **Step 4:** `./gradlew :order-api:test` → FAIL 확인
- [ ] **Step 5:** Deal 엔티티·서비스·컨트롤러·에러 처리 구현
- [ ] **Step 6:** `./gradlew :order-api:test` → PASS
- [ ] **Step 7:** 커밋 `프로젝트 골격과 타임딜 생성·조회 API 추가`

### Task 2: 0단계 주문 — DB 단독, 락 없음

**Files:**
- Create: `common/.../order/Order.java`, `OrderStatus.java`, `OrderRepository.java`
- Create: `order-api/.../order/OrderController.java`, `OrderService.java`, `PurchaseResult.java`, `stock/StockStrategy.java`, `stock/DbStockStrategy.java`, `support/UserIdArgumentResolver.java`
- Test: `order-api/src/test/java/com/timedeal/api/order/OrderApiTest.java`

**Interfaces:**
- Produces:
  - `Order`(id String = UUID 문자열, dealId long, userId long, status OrderStatus, createdAt Instant). 테이블 `orders`, `(deal_id, user_id)`에 unique 제약은 **두지 않는다** (0단계에서 중복을 측정해야 하므로)
  - `enum OrderStatus { PENDING, CONFIRMED, FAILED }`
  - `OrderRepository extends JpaRepository<Order, String>`: `long countByDealId(long)`, `boolean existsByDealIdAndUserId(long, long)`
  - `enum PurchaseResult { SUCCESS, SOLD_OUT, ALREADY_PURCHASED, NOT_STARTED, DEAL_NOT_FOUND }`
  - `interface StockStrategy { PurchaseResult tryPurchase(long dealId, long userId, Instant now); void restore(long dealId, long userId); }`
  - `POST /deals/{dealId}/orders` (헤더 `X-User-Id`) → 0·1단계: 201 `{orderId, status:"CONFIRMED"}`
  - `GET /deals/{id}/stats` → `{totalQuantity, remainingQuantity, orderCount, duplicateUserCount}` (측정용. `duplicateUserCount` = 같은 사용자의 주문이 2건 이상인 사용자 수)
  - 설정 `timedeal.stock-strategy` (0단계 값: `db`, `db-pessimistic`)

- [ ] **Step 1: 실패하는 테스트 작성**

```java
@Test void 주문_성공시_재고감소() { // 재고 100 → 주문 → 201, remainingQuantity == 99
}
@Test void 같은_사용자_두번째_주문은_409() { // code == "ALREADY_PURCHASED"
}
@Test void 재고0이면_409_SOLD_OUT() { // totalQuantity 1, 다른 사용자 2명 순차 주문 → 두 번째 SOLD_OUT
}
@Test void 시작시각_정각은_허용_1ms전은_거부() { // Clock 주입으로 now == startAt → 201, now == startAt-1ms → 400 NOT_STARTED
}
@Test void 없는_딜_주문시_404() { // code == "DEAL_NOT_FOUND"
}
@ParameterizedTest @ValueSource(strings = {"", "abc", "0", "-1"})
void 잘못된_사용자ID는_400(String header) { // 헤더 누락 케이스 포함, code == "INVALID_USER"
}
```
- [ ] **Step 2:** 테스트 실행 → FAIL 확인
- [ ] **Step 3:** `DbStockStrategy` 구현 — `findById` → 시작 시각 확인 → `existsByDealIdAndUserId` 확인 → `remainingQuantity` 확인 후 감소 → Order 저장(CONFIRMED). **락 없이** 조회 후 수정 (의도된 경쟁 상태). `Clock` 빈 주입
- [ ] **Step 4:** 테스트 실행 → PASS
- [ ] **Step 5:** 커밋 `0단계: DB 단독 선착순 주문 API 추가 (락 없음)`

### Task 3: 비관적 락 버전

**Files:**
- Modify: `order-api/.../deal/DealRepository.java` (`@Lock(PESSIMISTIC_WRITE) Optional<Deal> findForUpdate(long id)`)
- Modify: `order-api/.../stock/DbStockStrategy.java`
- Test: `order-api/src/test/java/com/timedeal/api/order/DbConcurrencyTest.java`

**Interfaces:**
- Consumes: Task 2의 `StockStrategy`, `timedeal.stock-strategy`
- Produces: `timedeal.stock-strategy=db-pessimistic`이면 `findForUpdate` 사용

- [ ] **Step 1: 실패하는 테스트 작성**

```java
@Test void 비관적락_동시요청시_초과판매_없음() {
    // stock-strategy=db-pessimistic, 재고 100, 서로 다른 사용자 200명이 32스레드로 동시 주문
    // → orderCount == 100, remainingQuantity == 0
}
```
- [ ] **Step 2:** 실행 → FAIL (락이 없어서 orderCount > 100이거나 lost update 발생)
- [ ] **Step 3:** `db-pessimistic`일 때 `findForUpdate`로 조회하도록 분기
- [ ] **Step 4:** 실행 → PASS
- [ ] **Step 5:** 커밋 `0단계: 비관적 락 재고 차감 방식 추가`

### Task 4: k6 시나리오와 0단계 측정

**Files:**
- Create: `loadtest/scenario.js`, `loadtest/README.md`, `README.md`

**Interfaces:**
- Consumes: `POST /deals`, `POST /deals/{id}/orders`, `GET /deals/{id}/stats`
- Produces: `k6 run -e BASE_URL=http://localhost:8080 loadtest/scenario.js` — setup에서 재고 100, `startAt=now`인 딜 생성 → `shared-iterations` executor로 5,000 iterations, VU 200 → teardown에서 stats를 출력

- [ ] **Step 1:** `scenario.js` 작성. userId는 `Math.floor(iterationInTest * 3000 / 5000) + 1`. 응답 코드별 카운터(201/202, 409 SOLD_OUT, 409 ALREADY_PURCHASED, 5xx) 출력
- [ ] **Step 2:** `db`, `db-pessimistic` 각각 실행해서 teardown 출력과 k6 요약(http_reqs/s, p95)을 확인한다. 기대: `db`는 orderCount > 100 또는 duplicateUserCount > 0, `db-pessimistic`은 orderCount == 100
- [ ] **Step 3:** README에 0단계 표 작성 (방식 / 초과판매 건수 / 중복 사용자 수 / TPS / p95) + 측정 환경(CPU, 메모리, 실행 횟수 3회 평균)
- [ ] **Step 4:** 커밋 `0단계 부하 테스트 시나리오와 측정 결과 기록` → `git tag stage-0`

---

# 1단계 — Redis 원자 차감

### Task 5: Redis Lua 원자 차감

**Files:**
- Create: `order-api/.../stock/RedisStockKeys.java`, `RedisLuaStockStrategy.java`, `order-api/src/main/resources/scripts/purchase.lua`
- Modify: `DealService.create` (딜 생성 시 Redis 초기화)
- Test: `order-api/src/test/java/com/timedeal/api/stock/RedisLuaStockStrategyTest.java`

**Interfaces:**
- Consumes: Task 2의 `StockStrategy`, `PurchaseResult`
- Produces:
  - 키: `deal:{id}:stock`(남은 수량), `deal:{id}:buyers`(Set, userId), `deal:{id}:startAt`(epoch millis)
  - `timedeal.stock-strategy=redis-lua`
  - `restore(dealId, userId)`: `SREM buyers` 결과가 1일 때만 `INCR stock` (중복 복원 방지)
  - Redis 전략일 때 DB의 `Deal.remainingQuantity`는 갱신하지 않는다. `GET /deals/{id}`와 stats의 `remainingQuantity`는 Redis `deal:{id}:stock` 값을 반환한다
  - 1단계에서는 Redis 성공 후 Order를 DB에 동기 저장한다. DB 저장이 예외로 실패하면 `restore` 후 예외를 다시 던진다

- [ ] **Step 1: 실패하는 테스트 작성**

```java
@Test void 동시_200명_재고100_정확히100건() { // orderCount == 100, Redis stock == 0
}
@Test void 같은사용자_동시_10회요청_1건만_성공() {}
@Test void 없는딜은_DEAL_NOT_FOUND() { // stock 키 없음 → 404
}
@Test void 시작전_NOT_STARTED_정각은_허용() {}
@Test void restore_두번_호출해도_재고는_1만_증가() {}
@Test void DB저장_실패시_Redis_재고와_구매자_복원() { // OrderRepository를 실패하도록 대체 → stock 원복, buyers에 없음
}
```
- [ ] **Step 2:** 실행 → FAIL
- [ ] **Step 3:** `purchase.lua` 작성 (KEYS: stock, buyers, startAt / ARGV: userId, nowMillis)

```lua
if redis.call('EXISTS', KEYS[1]) == 0 then return 'DEAL_NOT_FOUND' end
if tonumber(ARGV[2]) < tonumber(redis.call('GET', KEYS[3])) then return 'NOT_STARTED' end
if redis.call('SISMEMBER', KEYS[2], ARGV[1]) == 1 then return 'ALREADY_PURCHASED' end
if tonumber(redis.call('GET', KEYS[1])) <= 0 then return 'SOLD_OUT' end
redis.call('DECR', KEYS[1])
redis.call('SADD', KEYS[2], ARGV[1])
return 'SUCCESS'
```
  모든 키가 같은 슬롯에 놓이도록 키 이름에 해시 태그 `deal:{id}`를 그대로 사용한다.
- [ ] **Step 4:** `RedisLuaStockStrategy` 구현, `DealService.create`에서 세 키를 초기화
- [ ] **Step 5:** 실행 → PASS
- [ ] **Step 6:** 커밋 `1단계: Redis Lua 원자 재고 차감과 중복 구매 방지`

### Task 6: Redisson 분산락 비교 버전

**Files:**
- Create: `order-api/.../stock/RedisLockStockStrategy.java`
- Test: `order-api/src/test/java/com/timedeal/api/stock/RedisLockStockStrategyTest.java`

**Interfaces:**
- Consumes: Task 5의 키, `restore` 의미
- Produces: `timedeal.stock-strategy=redis-lock`. 락 키 `lock:deal:{id}`, `tryLock(waitTime 3s, leaseTime 1s)`. 락을 얻지 못하면 `SOLD_OUT`이 아니라 503 `LOCK_TIMEOUT`(에러 코드 추가)

- [ ] **Step 1:** Task 5의 동시성 테스트 두 개(`동시_200명...`, `같은사용자...`)를 `redis-lock`으로 실행하는 테스트 작성
- [ ] **Step 2:** 실행 → FAIL
- [ ] **Step 3:** 락 안에서 GET/SISMEMBER/DECR/SADD 순서로 구현
- [ ] **Step 4:** 실행 → PASS
- [ ] **Step 5:** 커밋 `1단계: Redisson 분산락 재고 차감 방식 추가 (비교용)`

### Task 7: 1단계 측정

- [ ] **Step 1:** `redis-lua`, `redis-lock` 각각 k6 시나리오 실행 (0단계와 같은 조건)
- [ ] **Step 2:** 기대: 둘 다 orderCount == 100, duplicateUserCount == 0. README에 1단계 표(0단계 `db-pessimistic` 대비 TPS, p95)와 "Lua와 락 중 무엇을 택했고 왜인가"를 기록
- [ ] **Step 3:** 커밋 `1단계 측정 결과 기록` → `git tag stage-1`

---

# 2단계 — Kafka 비동기 확정

### Task 8: 주문 접수 → PENDING 기록 → Kafka 발행

**Files:**
- Create: `common/.../event/OrderRequestedEvent.java`
- Create: `order-api/.../order/PendingOrderStore.java`, `OrderPublisher.java`
- Modify: `OrderService.java`, `OrderController.java`, `application.yml` (producer 설정)
- Test: `order-api/src/test/java/com/timedeal/api/order/OrderAcceptTest.java`, `OrderAcceptFailureTest.java`

**Interfaces:**
- Consumes: Task 5의 `StockStrategy.tryPurchase/restore`
- Produces:
  - `record OrderRequestedEvent(String orderId, long dealId, long userId, Instant requestedAt)`, JSON 직렬화
  - 토픽 `order-requested`, 파티션 3개, **메시지 키 = userId 문자열** (dealId를 키로 쓰면 한 딜의 주문이 파티션 하나에 몰려 컨슈머를 늘려도 처리량이 늘지 않는다. README에 기록)
  - Producer 설정: `acks=all`, `enable.idempotence=true`
  - `PendingOrderStore.save(String orderId)` → `order:{orderId}` = `PENDING`, TTL 1시간 / `delete(String orderId)` / `exists(String orderId) -> boolean`
  - `OrderPublisher.publish(OrderRequestedEvent)` — `timedeal.kafka.await-ack=true`(기본)이면 `send().get(3, SECONDS)`. false이면 기다리지 않음(실험용)
  - `POST /deals/{dealId}/orders` → **202** `{orderId, status:"PENDING"}`. order-api는 더 이상 orders 테이블에 쓰지 않는다
  - 발행 실패(예외/타임아웃) → `restore` + `PendingOrderStore.delete` → 503 `PUBLISH_FAILED`

- [ ] **Step 1: 실패하는 테스트 작성**

```java
// OrderAcceptTest (Testcontainers Kafka)
@Test void 주문접수시_202와_PENDING_이벤트발행() {
    // 응답 202, status == "PENDING"; 테스트 consumer로 order-requested에서 orderId가 같은 이벤트 1건 수신, key == userId
    // Redis order:{orderId} == "PENDING", orders 테이블 0건
}
// OrderAcceptFailureTest (OrderPublisher를 예외를 던지는 목으로 대체)
@Test void 발행실패시_503_재고와_구매자와_PENDING_복원() {
    // 응답 503 PUBLISH_FAILED; stock 원복, buyers에 userId 없음, order:{id} 키 없음
}
```
- [ ] **Step 2:** 실행 → FAIL
- [ ] **Step 3:** `OrderService` 흐름 변경: tryPurchase → UUID 생성 → `PendingOrderStore.save` → `publish` → 202
- [ ] **Step 4:** 실행 → PASS. 1단계 테스트 중 201을 기대하던 것은 202로 수정한다
- [ ] **Step 5:** 커밋 `2단계: 주문 접수 시 Kafka 이벤트 발행으로 전환`

### Task 9: 주문 상태 조회

**Files:**
- Modify: `order-api/.../order/OrderController.java`, `OrderService.java`
- Test: `order-api/src/test/java/com/timedeal/api/order/OrderQueryTest.java`

**Interfaces:**
- Consumes: `OrderRepository`(common), `PendingOrderStore.exists`
- Produces: `GET /orders/{id}` → DB에 있으면 `{orderId, dealId, userId, status}`, 없고 Redis PENDING이면 `{orderId, status:"PENDING"}`, 둘 다 없으면 404 `ORDER_NOT_FOUND`

- [ ] **Step 1:** 테스트 세 개 작성: DB에 CONFIRMED 저장 → CONFIRMED / PENDING 키만 존재 → PENDING / 둘 다 없음 → 404
- [ ] **Step 2:** 실행 → FAIL
- [ ] **Step 3:** 구현
- [ ] **Step 4:** 실행 → PASS
- [ ] **Step 5:** 커밋 `2단계: 주문 상태 조회 API 추가`

### Task 10: 컨슈머 — 주문 확정, 모의 결제, 보상

**Files:**
- Create: `order-consumer/.../OrderRequestedListener.java`, `OrderConfirmService.java`, `StockCompensator.java`, `payment/PaymentGateway.java`, `payment/MockPaymentGateway.java`, `config/KafkaConsumerConfig.java`, `application.yml`
- Test: `order-consumer/src/test/java/com/timedeal/consumer/OrderConfirmServiceTest.java`, `OrderRequestedListenerIT.java`

**Interfaces:**
- Consumes: `OrderRequestedEvent`, `Order`/`OrderRepository`, Redis 키(`deal:{id}:stock`, `deal:{id}:buyers`, `order:{orderId}`)
- Produces:
  - `interface PaymentGateway { boolean pay(String orderId, long userId); }` — `MockPaymentGateway`는 `timedeal.payment.failure-rate`(기본 0.1) 확률로 false
  - `StockCompensator.compensate(long dealId, long userId)` — `SREM buyers`가 1일 때만 `INCR stock`
  - `OrderConfirmService.confirm(OrderRequestedEvent)`:
    1. `existsById(orderId)`이면 아무것도 하지 않고 반환 (멱등)
    2. `pay` 결과에 따라 CONFIRMED 또는 FAILED로 Order 저장 (PK 중복 예외는 이미 처리된 것으로 보고 무시)
    3. FAILED이면 저장 **후** `compensate` (저장 전에 보상하면, 그 사이 장애로 재전달될 때 재고가 두 번 복원되어 초과 판매가 생긴다. 저장 후 보상은 최악의 경우 재고가 덜 풀리는 쪽이라 이 순서를 택한다. README에 기록)
    4. `order:{orderId}` 키 삭제
  - 리스너: group `order-consumer`, 수동 커밋(`AckMode.RECORD`)

- [ ] **Step 1: 실패하는 테스트 작성**

```java
@Test void 결제성공시_CONFIRMED_저장_PENDING삭제() {}
@Test void 결제실패시_FAILED_저장_재고와구매자_복원() {}
@Test void 같은_이벤트_두번_처리해도_주문1건_재고복원1회() { // 결제 실패 이벤트를 confirm 두 번 → orders 1건, stock은 +1만
}
@Test void 품절후_결제실패로_복원되면_다른사용자와_본인모두_재구매가능() {
    // 재고 1: userA 구매 → 결제 실패 처리 → userB 주문 성공(SUCCESS); 다시 재고 1로 같은 흐름에서 userA 재주문도 SUCCESS
}
// OrderRequestedListenerIT (Testcontainers Kafka): 이벤트 발행 → 10초 안에 orders에 1건
```
- [ ] **Step 2:** 실행 → FAIL
- [ ] **Step 3:** 구현 (`PaymentGateway`는 테스트에서 성공/실패 고정 구현으로 대체)
- [ ] **Step 4:** `./gradlew :order-consumer:test` → PASS
- [ ] **Step 5:** 커밋 `2단계: 주문 확정 컨슈머와 결제 실패 보상 처리 추가`

### Task 11: 재시도와 DLQ

**Files:**
- Modify: `order-consumer/.../config/KafkaConsumerConfig.java`
- Create: `order-consumer/.../config/DltListener.java`
- Test: `order-consumer/src/test/java/com/timedeal/consumer/RetryDltIT.java`

**Interfaces:**
- Produces: `DefaultErrorHandler(DeadLetterPublishingRecoverer, FixedBackOff(1000ms, 3회))` → 실패 메시지는 `order-requested.DLT`로 이동. `DltListener`는 orderId와 예외 메시지를 ERROR 로그로만 남긴다 (자동 재처리 없음). 결제 실패는 예외가 아니므로 재시도 대상이 아니다

- [ ] **Step 1:** 테스트 작성 — `OrderRepository.save`가 항상 예외를 던지게 대체 → 이벤트 발행 → `order-requested.DLT`에서 orderId가 같은 메시지 1건 수신, `confirm` 호출 횟수 == 4 (최초 1 + 재시도 3)
- [ ] **Step 2:** 실행 → FAIL
- [ ] **Step 3:** 에러 핸들러와 DLT 리스너 구현
- [ ] **Step 4:** 실행 → PASS
- [ ] **Step 5:** 커밋 `2단계: 컨슈머 재시도와 DLQ 처리 추가`

### Task 12: 2단계 측정과 장애 실험

- [ ] **Step 1:** k6 시나리오를 202 응답 기준으로 수정. teardown에서 orders가 100건이 될 때까지 최대 30초 동안 `GET /deals/{id}/stats`를 폴링
- [ ] **Step 2:** 측정 ① `await-ack=true` vs `false` 응답 시간 ② 컨슈머 인스턴스 1개 vs 3개일 때 5,000건 처리 완료 시간(`failure-rate=0`)
- [ ] **Step 3:** 장애 실험: k6 실행 중 컨슈머를 `kill -9` → 재시작 → 최종 `orders` 건수 + FAILED로 복원된 수량 == 100인지 확인(유실 0건)
- [ ] **Step 4:** README에 2단계 표와 설계 결정(파티션 키, 수동 커밋, 저장 후 보상 순서, `acks=all`) 기록
- [ ] **Step 5:** 커밋 `2단계 측정과 장애 실험 결과 기록` → `git tag stage-2`
