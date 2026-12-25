package com.localservice.controller;

import com.localservice.limiter.annotation.RateLimiter;
import com.localservice.utils.PublicEndpoint;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/coupon")
public class TestCouponController {
    @PublicEndpoint
    @GetMapping("seckill")
    @RateLimiter(
            key = "coupon:seckill:global",
            window = 100,
            limit = 2,
            message = "The flash sale is busy. Please try again later.",
            type = RateLimiter.LimitType.METHOD
    )
    public String seckillCoupon() {
        return "Flash-sale purchase succeeded";
    }

    @GetMapping("claim")
    @RateLimiter(
            key = "coupon:claim:",
            window = 60,
            limit = 3,
            message = "Coupon claims are too frequent. Please try again later.",
            type = RateLimiter.LimitType.USER
    )
    public String claimCoupon() {
        return "Coupon claimed successfully";
    }

    @PublicEndpoint
    @GetMapping("merchant")
    @RateLimiter(
            key = "merchant:info:",
            window = 100,
            limit = 5,
            message = "Too many requests. Please try again later.",
            type = RateLimiter.LimitType.IP
    )
    public String getMerchantInfo() {
        return "Merchant information";
    }
}
