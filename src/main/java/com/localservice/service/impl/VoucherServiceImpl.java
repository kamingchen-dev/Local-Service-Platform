package com.localservice.service.impl;

import cn.hutool.core.util.StrUtil;
import cn.hutool.json.JSONUtil;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.benmanes.caffeine.cache.Cache;
import com.localservice.dto.Result;
import com.localservice.entity.Voucher;
import com.localservice.mapper.VoucherMapper;
import com.localservice.entity.SeckillVoucher;
import com.localservice.service.ISeckillVoucherService;
import com.localservice.service.IVoucherService;
import com.localservice.utils.RedisConstants;
import com.localservice.utils.SystemConstants;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import javax.annotation.Resource;
import java.util.List;
import java.util.concurrent.TimeUnit;

import static com.localservice.utils.RedisConstants.SECKILL_STOCK_KEY;

@Service
@Slf4j
public class VoucherServiceImpl extends ServiceImpl<VoucherMapper, Voucher> implements IVoucherService {

    @Resource
    private ISeckillVoucherService seckillVoucherService;

    @Resource
    private StringRedisTemplate stringRedisTemplate;

    @Resource
    private Cache cache;

    @Override
    public Result queryVoucherOfShop(Long shopId) {
        List<Voucher> vouchers = getBaseMapper().queryVoucherOfShop(shopId);
        return Result.ok(vouchers);
    }

    @Override
    @Transactional
    public void addSeckillVoucher(Voucher voucher) {
        if (voucher.getStock() == null || voucher.getStock() < 1 || voucher.getBeginTime() == null
                || voucher.getEndTime() == null || !voucher.getEndTime().isAfter(voucher.getBeginTime())) {
            throw new IllegalArgumentException("Enter positive stock and a valid flash-sale time range.");
        }
        voucher.setType(1).setStatus(1);
        save(voucher);
        SeckillVoucher seckillVoucher = new SeckillVoucher();
        seckillVoucher.setVoucherId(voucher.getId());
        seckillVoucher.setStock(voucher.getStock());
        seckillVoucher.setBeginTime(voucher.getBeginTime());
        seckillVoucher.setEndTime(voucher.getEndTime());
        seckillVoucherService.save(seckillVoucher);


    }

    @Override
    public Result queryVoucherDetail(Long voucherId) {

        String key = RedisConstants.CACHE_VOUCHER_DETAIL + voucherId;

        // Resolve through the local cache, Redis, and finally the database.
        Voucher v = (Voucher) cache.get(key,
                k -> {
                    String json = stringRedisTemplate.opsForValue().get(key);
                    if(StrUtil.isNotBlank(json)) {
                        log.debug("Voucher cache hit in Redis, voucherId={}", voucherId);
                        return JSONUtil.toBean(json, Voucher.class);
                    }
                    Voucher voucher = getById(voucherId);
                    if (voucher == null || !Integer.valueOf(0).equals(voucher.getType())
                            || !Integer.valueOf(1).equals(voucher.getStatus())) {
                        return null;
                    }
                    log.debug("Voucher loaded from database, voucherId={}", voucherId);
                    stringRedisTemplate.opsForValue().set(key, JSONUtil.toJsonStr(voucher), 120, TimeUnit.SECONDS);
                    return voucher;
                });
        if (v == null) {
            return Result.fail("Voucher not found");
        }
        return Result.ok(v);
    }


}
