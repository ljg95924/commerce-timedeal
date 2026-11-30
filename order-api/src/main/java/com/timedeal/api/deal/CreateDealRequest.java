package com.timedeal.api.deal;

import java.time.Instant;

public record CreateDealRequest(String name, long price, int totalQuantity, Instant startAt) {
}
