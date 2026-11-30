package com.timedeal.api.deal;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/deals")
public class DealController {

    private final DealService dealService;

    public DealController(DealService dealService) {
        this.dealService = dealService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String, Long> create(@RequestBody CreateDealRequest request) {
        return Map.of("id", dealService.create(request));
    }

    @GetMapping("/{id}")
    public DealResponse get(@PathVariable long id) {
        return DealResponse.from(dealService.get(id));
    }

    @GetMapping("/{id}/stats")
    public DealStatsResponse stats(@PathVariable long id) {
        return dealService.stats(id);
    }
}
