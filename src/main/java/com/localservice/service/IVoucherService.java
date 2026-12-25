package com.localservice.service;

import com.localservice.dto.Result;
import com.localservice.entity.Voucher;
import com.baomidou.mybatisplus.extension.service.IService;

public interface IVoucherService extends IService<Voucher> {

    Result queryVoucherOfShop(Long shopId);

    void addSeckillVoucher(Voucher voucher);

    Result queryVoucherDetail(Long voucherId);
}
