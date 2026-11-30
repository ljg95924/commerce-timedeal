package com.timedeal.api.deal;

import com.timedeal.api.support.ErrorCode;
import com.timedeal.api.support.TimedealException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class DealService {

    private final DealRepository dealRepository;

    public DealService(DealRepository dealRepository) {
        this.dealRepository = dealRepository;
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
}
