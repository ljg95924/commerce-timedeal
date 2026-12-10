package com.timedeal.api.deal;

import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;

import java.time.Instant;

@Entity
public class Deal {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private String name;

    private long price;

    private int totalQuantity;

    // 0단계(DB 전략)에서 쓰던 컬럼. 지금은 재고 원본이 Redis라 처음 값 그대로 남는다.
    // 필드를 지우면 기존 테이블의 NOT NULL 컬럼에 값이 안 들어가 INSERT가 실패하므로 남겨 둔다.
    private int remainingQuantity;

    private Instant startAt;

    protected Deal() {
    }

    public Deal(String name, long price, int totalQuantity, Instant startAt) {
        this.name = name;
        this.price = price;
        this.totalQuantity = totalQuantity;
        this.remainingQuantity = totalQuantity;
        this.startAt = startAt;
    }

    public boolean isStarted(Instant now) {
        return !now.isBefore(startAt);
    }

    public Long getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public long getPrice() {
        return price;
    }

    public int getTotalQuantity() {
        return totalQuantity;
    }

    public Instant getStartAt() {
        return startAt;
    }
}
