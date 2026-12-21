package com.hmdp.controller;


import com.hmdp.dto.Result;
import com.hmdp.utils.PublicEndpoint;
import com.hmdp.utils.ManagerEndpoint;
import com.hmdp.entity.Voucher;
import com.hmdp.service.IVoucherService;
import org.springframework.web.bind.annotation.*;

import javax.annotation.Resource;

@RestController
@RequestMapping("/voucher")
public class VoucherController {

    @Resource
    private IVoucherService voucherService;

    @ManagerEndpoint
    @PostMapping
    public Result addVoucher(@RequestBody Voucher voucher) {
        if (!valid(voucher)) {
            return Result.fail("Enter a shop, voucher title and valid amounts.");
        }
        voucher.setId(null).setType(0).setStatus(1);
        voucherService.save(voucher);
        return Result.ok(voucher.getId());
    }

    @ManagerEndpoint
    @PostMapping("seckill")
    public Result addSeckillVoucher(@RequestBody Voucher voucher) {
        if (!valid(voucher)) {
            return Result.fail("Enter a shop, voucher title and valid amounts.");
        }
        voucher.setId(null);
        voucherService.addSeckillVoucher(voucher);
        return Result.ok(voucher.getId());
    }

    @PublicEndpoint
    @GetMapping("/list/{shopId}")
    public Result queryVoucherOfShop(@PathVariable("shopId") Long shopId) {
       return voucherService.queryVoucherOfShop(shopId);
    }

    @PublicEndpoint
    @GetMapping("/detail/{voucherId}")
    public Result queryVoucherDetail(@PathVariable("voucherId") Long voucherId){
        return voucherService.queryVoucherDetail(voucherId);
    }
    private boolean valid(Voucher voucher) {
        return voucher.getShopId() != null && voucher.getTitle() != null && !voucher.getTitle().trim().isEmpty()
                && voucher.getPayValue() != null && voucher.getPayValue() >= 0
                && voucher.getActualValue() != null && voucher.getActualValue() >= voucher.getPayValue();
    }
}
