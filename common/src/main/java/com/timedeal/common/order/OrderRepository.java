package com.timedeal.common.order;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface OrderRepository extends JpaRepository<Order, String> {

    long countByDealId(long dealId);

    boolean existsByDealIdAndUserId(long dealId, long userId);

    @Query(value = """
            select count(*) from (
                select user_id from orders where deal_id = :dealId group by user_id having count(*) > 1
            ) duplicated
            """, nativeQuery = true)
    long countDuplicateUsers(@Param("dealId") long dealId);
}
