package com.timedeal.api.deal;

/** 부하 테스트 측정용. duplicateUserCount는 같은 딜에 주문이 2건 이상인 사용자 수. */
public record DealStatsResponse(int totalQuantity, int remainingQuantity, long orderCount, long duplicateUserCount) {
}
