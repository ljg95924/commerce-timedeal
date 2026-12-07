package com.timedeal.api.deal;

import java.time.Instant;

public record DealResponse(Long id, String name, long price, int totalQuantity, int remainingQuantity, Instant startAt) {

    public static DealResponse from(Deal deal, int remainingQuantity) {
        return new DealResponse(deal.getId(), deal.getName(), deal.getPrice(),
                deal.getTotalQuantity(), remainingQuantity, deal.getStartAt());
    }
}
