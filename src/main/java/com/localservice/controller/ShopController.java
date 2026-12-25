package com.localservice.controller;


import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.localservice.dto.Result;
import com.localservice.entity.Shop;
import com.localservice.service.IShopService;
import com.localservice.utils.SystemConstants;
import com.localservice.utils.PublicEndpoint;
import com.localservice.utils.ManagerEndpoint;
import org.springframework.web.bind.annotation.*;

import javax.annotation.Resource;

@RestController
@RequestMapping("/shop")
public class ShopController {

    @Resource
    public IShopService shopService;

    @PublicEndpoint
    @GetMapping("/{id}")
    public Result queryShopById(@PathVariable("id") Long id) {
        return shopService.queryById(id);
    }

    @ManagerEndpoint
    @PostMapping
    public Result saveShop(@RequestBody Shop shop) {
        return shopService.create(shop);
    }

    @ManagerEndpoint
    @PutMapping
    public Result updateShop(@RequestBody Shop shop) {
        return shopService.update(shop);
    }

    @PublicEndpoint
    @GetMapping("/of/type")
    public Result queryShopByType(
            @RequestParam("typeId") Integer typeId,
            @RequestParam(value = "current", defaultValue = "1") Integer current,
            @RequestParam(value = "x",required = false) Double x,
            @RequestParam(value = "y",required = false) Double y
    ) {
          return shopService.queryShopByType(typeId, current, x, y);
    }

    @PublicEndpoint
    @GetMapping("/of/name")
    public Result queryShopByName(
            @RequestParam(value = "name", required = false) String name,
            @RequestParam(value = "typeId", required = false) Long typeId,
            @RequestParam(value = "current", defaultValue = "1") Integer current
    ) {
        if (current < 1 || current > 200) {
            return Result.fail("Enter a valid page.");
        }
        Page<Shop> page = shopService.query()
                .like(StrUtil.isNotBlank(name), "name", name)
                .eq(typeId != null, "type_id", typeId)
                .orderByAsc("id").page(new Page<>(current, SystemConstants.MAX_PAGE_SIZE));
        return Result.ok(page.getRecords(), page.getTotal());
    }
}
