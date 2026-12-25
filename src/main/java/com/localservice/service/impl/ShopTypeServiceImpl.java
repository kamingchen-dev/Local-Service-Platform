package com.localservice.service.impl;

import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.util.StrUtil;
import cn.hutool.json.JSONUtil;
import com.localservice.dto.Result;
import com.localservice.entity.ShopType;
import com.localservice.mapper.ShopTypeMapper;
import com.localservice.service.IShopTypeService;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import javax.annotation.Resource;

import java.util.List;

import static com.localservice.utils.RedisConstants.CACHE_SHOP_ALL;

@Service
public class ShopTypeServiceImpl extends ServiceImpl<ShopTypeMapper, ShopType> implements IShopTypeService {

    @Resource
    private StringRedisTemplate stringRedisTemplate;
    @Override
    public Result queryList() {
        String shopTypeJson = stringRedisTemplate.opsForValue().get(CACHE_SHOP_ALL);
        if(StrUtil.isNotBlank(shopTypeJson)){
            List<ShopType> shopTypeList = JSONUtil.toList(JSONUtil.parseArray(shopTypeJson), ShopType.class);
            return Result.ok(shopTypeList);
        }

        List<ShopType> shopTypeList = query().orderByAsc("sort").list();

        if(CollUtil.isEmpty(shopTypeList)){
            return Result.fail("Shop types not found");
        }

        stringRedisTemplate.opsForValue().set(CACHE_SHOP_ALL, JSONUtil.toJsonStr(shopTypeList));
        return Result.ok(shopTypeList);
    }
}
