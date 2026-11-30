package com.timedeal.common.order;

import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.PostLoad;
import jakarta.persistence.PostPersist;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import org.springframework.data.domain.Persistable;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "orders")
public class Order implements Persistable<String> {

    @Id
    private String id;

    private long dealId;

    private long userId;

    @Enumerated(EnumType.STRING)
    private OrderStatus status;

    private Instant createdAt;

    // id를 직접 넣기 때문에, 이 표시가 없으면 save()가 신규 저장 전에 SELECT를 한 번 더 실행한다.
    @Transient
    private boolean isNew = true;

    protected Order() {
    }

    private Order(String id, long dealId, long userId, OrderStatus status, Instant createdAt) {
        this.id = id;
        this.dealId = dealId;
        this.userId = userId;
        this.status = status;
        this.createdAt = createdAt;
    }

    public static Order confirmed(long dealId, long userId, Instant createdAt) {
        return new Order(UUID.randomUUID().toString(), dealId, userId, OrderStatus.CONFIRMED, createdAt);
    }

    @PostLoad
    @PostPersist
    void markNotNew() {
        this.isNew = false;
    }

    @Override
    public boolean isNew() {
        return isNew;
    }

    @Override
    public String getId() {
        return id;
    }

    public long getDealId() {
        return dealId;
    }

    public long getUserId() {
        return userId;
    }

    public OrderStatus getStatus() {
        return status;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
