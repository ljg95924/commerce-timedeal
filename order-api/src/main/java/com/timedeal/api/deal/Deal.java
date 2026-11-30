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

    public boolean isSoldOut() {
        return remainingQuantity <= 0;
    }

    public void decreaseQuantity() {
        remainingQuantity--;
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

    public int getRemainingQuantity() {
        return remainingQuantity;
    }

    public Instant getStartAt() {
        return startAt;
    }
}
