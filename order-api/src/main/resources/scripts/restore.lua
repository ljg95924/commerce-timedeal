-- 구매 성공을 되돌린다. 구매자 제거와 재고 증가를 한 번에 처리해서, 둘 사이에 장애가 나도 한쪽만 반영되는 일이 없다.
-- KEYS[1] 남은 재고 (String)   deal:{id}:stock
-- KEYS[2] 구매자 집합 (Set)    deal:{id}:buyers
-- ARGV[1] userId
-- 반환: 실제로 복원했으면 1, 이미 복원됐거나 구매자가 아니면 0

-- SREM이 1일 때(정말 목록에 있었을 때)만 재고를 늘린다. 같은 복원이 두 번 와도 재고는 한 번만 늘어난다.
if redis.call('SREM', KEYS[2], ARGV[1]) == 1 then
    redis.call('INCR', KEYS[1])
    return 1
end
return 0
