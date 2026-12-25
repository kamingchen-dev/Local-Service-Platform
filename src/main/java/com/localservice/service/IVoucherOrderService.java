package com.localservice.service;

import com.localservice.dto.Result;
import com.localservice.entity.VoucherOrder;
import com.baomidou.mybatisplus.extension.service.IService;

public interface IVoucherOrderService extends IService<VoucherOrder> {

    Result seckillVoucher(Long voucherId);

    Result claim(Long voucherId);

    Result status(Long id);

    Result myOrders(int current);



}
