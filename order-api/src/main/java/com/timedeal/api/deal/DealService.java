package com.timedeal.api.deal;

import com.timedeal.api.support.ErrorCode;
import com.timedeal.api.support.TimedealException;
import com.timedeal.common.order.OrderRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class DealService {

    private final DealRepository dealRepository;
    private final OrderRepository orderRepository;

    public DealService(DealRepository dealRepository, OrderRepository orderRepository) {
        this.dealRepository = dealRepository;
        this.orderRepository = orderRepository;
    }

    @Transactional
    public long create(CreateDealRequest request) {
        Deal deal = new Deal(request.name(), request.price(), request.totalQuantity(), request.startAt());
        return dealRepository.save(deal).getId();
    }

    @Transactional(readOnly = true)
    public Deal get(long id) {
        return dealRepository.findById(id)
                .orElseThrow(() -> new TimedealException(ErrorCode.DEAL_NOT_FOUND));
    }

    @Transactional(readOnly = true)
    public DealStatsResponse stats(long id) {
        Deal deal = get(id);
        return new DealStatsResponse(deal.getTotalQuantity(), deal.getRemainingQuantity(),
                orderRepository.countByDealId(id), orderRepository.countDuplicateUsers(id));
    }
}
