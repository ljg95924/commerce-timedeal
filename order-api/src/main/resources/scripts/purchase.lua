-- 타임딜 구매 판정과 차감을 한 번에 처리한다. Redis는 이 스크립트 전체를 명령 하나처럼 실행한다(중간에 다른 명령이 끼어들지 못함).
-- KEYS[1] 남은 재고 (String)   deal:{id}:stock
-- KEYS[2] 구매자 집합 (Set)    deal:{id}:buyers
-- KEYS[3] 판매 시작 시각 (String, epoch millis)  deal:{id}:startAt
-- ARGV[1] userId
-- ARGV[2] 현재 시각 (epoch millis)
-- 반환: PurchaseResult 이름 문자열

-- 1. 재고 키가 없으면 만든 적 없는 딜이다.
if redis.call('EXISTS', KEYS[1]) == 0 then
    return 'DEAL_NOT_FOUND'
end

-- 2. 판매 시작 전이면 거절한다. 시작 시각 정각(now == startAt)은 허용한다.
if tonumber(ARGV[2]) < tonumber(redis.call('GET', KEYS[3])) then
    return 'NOT_STARTED'
end

-- 3. 이미 산 사용자면 거절한다.
if redis.call('SISMEMBER', KEYS[2], ARGV[1]) == 1 then
    return 'ALREADY_PURCHASED'
end

-- 4. 재고가 없으면 거절한다. 확인을 통과한 뒤에만 차감하므로 재고가 음수가 되지 않는다.
if tonumber(redis.call('GET', KEYS[1])) <= 0 then
    return 'SOLD_OUT'
end

-- 5. 차감과 구매자 등록을 함께 한다.
redis.call('DECR', KEYS[1])
redis.call('SADD', KEYS[2], ARGV[1])
return 'SUCCESS'
