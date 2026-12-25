package com.localservice.controller;


import com.localservice.dto.Result;
import com.localservice.limiter.annotation.RateLimiter;
import com.localservice.service.IVoucherOrderService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import javax.annotation.Resource;


@RestController
@RequestMapping("/voucher-order")
public class VoucherOrderController {

    @Resource
    private IVoucherOrderService voucherOrderService;

    @PostMapping("seckill/{id}")
    @RateLimiter(
            key = "limit/seckill",
            window = 10,
            limit = 8,
            message = "The flash sale is busy. Please try again later.",
            type = RateLimiter.LimitType.USER
    )
    public Result seckillVoucher(@PathVariable("id") Long voucherId) {

        return voucherOrderService.seckillVoucher(voucherId);
    }

    @PostMapping("/claim/{id}")
    public Result claim(@PathVariable Long id) {
        return voucherOrderService.claim(id);
    }

    @GetMapping("/mine")
    public Result mine(@RequestParam(defaultValue = "1") int current) {
        return voucherOrderService.myOrders(current);
    }

    @GetMapping("/{id}")
    public Result status(@PathVariable Long id) {
        return voucherOrderService.status(id);
    }
}
