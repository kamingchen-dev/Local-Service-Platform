package com.localservice.controller;


import com.localservice.dto.Result;
import com.localservice.utils.PublicEndpoint;
import com.localservice.entity.ShopType;
import com.localservice.service.IShopTypeService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import javax.annotation.Resource;
import java.util.List;

@RestController
@RequestMapping("/shop-type")
public class ShopTypeController {
    @Resource
    private IShopTypeService typeService;

    @PublicEndpoint
    @GetMapping("list")
    public Result queryTypeList() {
        return typeService.queryList();
    }
}
