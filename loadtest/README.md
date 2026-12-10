# 부하 테스트

## 시나리오
- 재고 100개 딜을 새로 만들고, 사용자 3,000명이 총 5,000건을 요청한다(VU 200, `shared-iterations`).
- 연속된 요청 2~3건이 같은 사용자라서, 같은 사용자의 중복 요청이 거의 동시에 들어간다.
- 끝나면 `GET /deals/{id}/stats`로 주문 수, 초과 판매, 중복 구매 사용자 수를 출력한다.

## 실행
```bash
brew install k6                      # 처음 한 번
docker compose -f infra/docker-compose.yml up -d

# 터미널 1: 방식을 골라 앱 실행 (redis-lua | redis-lock)
# 0단계 방식(db, db-pessimistic)은 2단계에서 제거했다. 다시 재려면 git checkout stage-0 (또는 stage-1)
./gradlew :order-api:bootRun --args='--timedeal.stock-strategy=redis-lua'

# 터미널 2
k6 run -e BASE_URL=http://localhost:8080 loadtest/scenario.js
```

## 볼 값
- teardown 출력: 주문 수, 초과 판매, 중복 구매 사용자
- k6 요약: `http_reqs`의 초당 처리량(TPS), `http_req_duration{name:order}`의 `p(95)`
- 방식마다 3회 실행해서 평균을 기록한다.
