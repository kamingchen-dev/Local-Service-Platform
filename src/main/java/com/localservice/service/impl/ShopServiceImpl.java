package com.localservice.service.impl;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.localservice.dto.Result;
import com.localservice.entity.Shop;
import com.localservice.mapper.ShopMapper;
import com.localservice.service.IShopService;
import com.localservice.service.ShopCacheInvalidation.ShopChanged;
import com.localservice.utils.CacheClient;
import com.localservice.utils.SystemConstants;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.geo.Circle;
import org.springframework.data.geo.Distance;
import org.springframework.data.geo.GeoResults;
import org.springframework.data.geo.Point;
import org.springframework.data.redis.connection.RedisGeoCommands;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

import static com.localservice.utils.RedisConstants.CACHE_SHOP_KEY;
import static com.localservice.utils.RedisConstants.LOCK_SHOP_KEY;
import static com.localservice.utils.RedisConstants.SHOP_GEO_KEY;

@Service
public class ShopServiceImpl extends ServiceImpl<ShopMapper, Shop> implements IShopService {
    private final StringRedisTemplate redis;
    private final CacheClient cache;
    private final ApplicationEventPublisher events;

    public ShopServiceImpl(StringRedisTemplate redis, CacheClient cache, ApplicationEventPublisher events) {
        this.redis = redis;
        this.cache = cache;
        this.events = events;
    }

    @Override
    public Result queryById(Long id) {
        Shop shop = cache.queryWithLogicalExpire(CACHE_SHOP_KEY, id, Shop.class,
                this::getById, 60L, TimeUnit.SECONDS, LOCK_SHOP_KEY);
        return shop == null ? Result.fail("Shop not found.") : Result.ok(shop);
    }

    @Override
    @Transactional
    public Result create(Shop shop) {
        if (shop.getName() == null || shop.getName().trim().isEmpty() || shop.getTypeId() == null
                || shop.getAddress() == null || !coordinatesValid(shop.getX(), shop.getY())) {
            return Result.fail("Enter a shop name, category, address and valid coordinates.");
        }
        shop.setId(null);
        if (shop.getImages() == null) shop.setImages("");
        if (shop.getSold() == null) shop.setSold(0);
        if (shop.getComments() == null) shop.setComments(0);
        if (shop.getScore() == null) shop.setScore(0);
        save(shop);
        events.publishEvent(new ShopChanged(shop.getId(), shop.getTypeId(), shop.getTypeId()));
        return Result.ok(shop.getId());
    }

    @Override
    @Transactional
    public Result update(Shop shop) {
        Shop previous = shop.getId() == null ? null : getById(shop.getId());
        if (previous == null) {
            return Result.fail("Shop not found.");
        }
        if ((shop.getX() != null || shop.getY() != null)
                && !coordinatesValid(shop.getX() == null ? previous.getX() : shop.getX(),
                                     shop.getY() == null ? previous.getY() : shop.getY())) {
            return Result.fail("Enter valid shop coordinates.");
        }
        updateById(shop);
        long newType = shop.getTypeId() == null ? previous.getTypeId() : shop.getTypeId();
        events.publishEvent(new ShopChanged(shop.getId(), previous.getTypeId(), newType));
        return Result.ok();
    }

    @Override
    public Result queryShopByType(Integer typeId, Integer current, Double x, Double y) {
        if (current < 1 || current > 200 || typeId < 1) {
            return Result.fail("Enter a valid category and page.");
        }
        if (x == null && y == null) {
            Page<Shop> page = query().eq("type_id", typeId).orderByAsc("id")
                    .page(new Page<>(current, SystemConstants.DEFAULT_PAGE_SIZE));
            return Result.ok(page.getRecords(), page.getTotal());
        }
        if (!coordinatesValid(x, y)) {
            return Result.fail("Enter valid coordinates.");
        }

        String key = SHOP_GEO_KEY + typeId;
        if (!Boolean.TRUE.equals(redis.hasKey(key))) {
            rebuildGeoIndex(typeId, key);
        }
        int pageSize = SystemConstants.DEFAULT_PAGE_SIZE;
        GeoResults<RedisGeoCommands.GeoLocation<String>> results = redis.opsForGeo().radius(key,
                new Circle(new Point(x, y), new Distance(5, org.springframework.data.geo.Metrics.KILOMETERS)),
                RedisGeoCommands.GeoRadiusCommandArgs.newGeoRadiusArgs()
                        .includeDistance().sortAscending().limit((long) current * pageSize));
        List<Shop> shops = new ArrayList<>();
        if (results == null) {
            return Result.ok(shops);
        }
        Map<Long, Double> distances = new HashMap<>();
        List<Long> ids = results.getContent().stream().skip((long) (current - 1) * pageSize).map(hit -> {
            Long id = Long.valueOf(hit.getContent().getName());
            distances.put(id, hit.getDistance().getValue() * 1000);
            return id;
        }).collect(Collectors.toList());
        if (ids.isEmpty()) {
            return Result.ok(shops);
        }
        Map<Long, Shop> loaded = listByIds(ids).stream().collect(Collectors.toMap(Shop::getId, shop -> shop));
        for (Long id : ids) {
            Shop shop = loaded.get(id);
            if (shop != null && shop.getTypeId().longValue() == typeId.longValue()) {
                shop.setDistance(distances.get(id));
                shops.add(shop);
            }
        }
        return Result.ok(shops);
    }

    private void rebuildGeoIndex(int typeId, String key) {
        cache.withLock("lock:geo:" + typeId, () -> {
            if (!Boolean.TRUE.equals(redis.hasKey(key))) {
                Map<String, Point> points = new HashMap<>();
                for (Shop shop : query().eq("type_id", typeId).list()) {
                    if (coordinatesValid(shop.getX(), shop.getY())) {
                        points.put(shop.getId().toString(), new Point(shop.getX(), shop.getY()));
                    }
                }
                if (!points.isEmpty()) {
                    redis.opsForGeo().add(key, points);
                    redis.expire(key, Duration.ofMinutes(30));
                }
            }
            return null;
        });
    }

    private boolean coordinatesValid(Double x, Double y) {
        return x != null && y != null && Math.abs(x) <= 180 && Math.abs(y) <= 85;
    }

    public void saveShop2Redis(Long id, Long seconds) {
        cache.setWithLogicalExpire(CACHE_SHOP_KEY + id, getById(id), seconds, TimeUnit.SECONDS);
    }
}
