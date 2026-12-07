package com.timedeal.api.stock;

/**
 * Redis 재고 키 이름. 키 이름은 여기서만 만든다(오타로 엉뚱한 키가 생기는 것을 막는다).
 * 중괄호 {dealId}는 Redis Cluster 해시 태그다. 클러스터는 중괄호 안의 값으로만 슬롯을 정하므로
 * 한 딜의 키 세 개가 같은 노드에 놓이고, 세 키를 함께 쓰는 Lua 스크립트가 클러스터에서도 동작한다.
 */
public final class RedisStockKeys {

    private RedisStockKeys() {
    }

    /** 남은 수량 (String) */
    public static String stock(long dealId) {
        return "deal:{" + dealId + "}:stock";
    }

    /** 구매자 userId 집합 (Set) */
    public static String buyers(long dealId) {
        return "deal:{" + dealId + "}:buyers";
    }

    /** 판매 시작 시각, epoch millis (String) */
    public static String startAt(long dealId) {
        return "deal:{" + dealId + "}:startAt";
    }

    /** 분산락 (redis-lock 전략). 락은 재고 키들과 따로 잡혀도 되므로 해시 태그가 꼭 필요하진 않지만 형식을 맞췄다. */
    public static String lock(long dealId) {
        return "lock:deal:{" + dealId + "}";
    }
}
