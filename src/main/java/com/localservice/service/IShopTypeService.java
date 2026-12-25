package com.localservice.service;

import com.localservice.dto.Result;
import com.localservice.entity.ShopType;
import com.baomidou.mybatisplus.extension.service.IService;

public interface IShopTypeService extends IService<ShopType> {

    Result queryList();
}
