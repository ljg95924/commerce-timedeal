package com.timedeal.api.deal;

import com.timedeal.api.stock.StockStrategy;
import com.timedeal.api.support.ErrorCode;
import com.timedeal.api.support.TimedealException;
import com.timedeal.common.order.OrderRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class DealService {

    private final DealRepository dealRepository;
    private final OrderRepository orderRepository;
    private final StockStrategy stockStrategy;

    public DealService(DealRepository dealRepository, OrderRepository orderRepository, StockStrategy stockStrategy) {
        this.dealRepository = dealRepository;
        this.orderRepository = orderRepository;
        this.stockStrategy = stockStrategy;
    }

    /** 재고 준비(initialize)가 실패하면 예외로 DB 저장까지 롤백되어 딜이 생기지 않는다. */
    @Transactional
    public long create(CreateDealRequest request) {
        Deal deal = dealRepository.save(
                new Deal(request.name(), request.price(), request.totalQuantity(), request.startAt()));
        stockStrategy.initialize(deal);
        return deal.getId();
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
