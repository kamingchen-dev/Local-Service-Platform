package com.localservice.service.impl;

import cn.hutool.core.bean.BeanUtil;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.localservice.dto.Result;
import com.localservice.dto.UserDTO;
import com.localservice.entity.Blog;
import com.localservice.entity.Follow;
import com.localservice.mapper.BlogMapper;
import com.localservice.mapper.FollowMapper;
import com.localservice.service.IFollowService;
import com.localservice.service.IUserService;
import com.localservice.utils.CacheClient;
import com.localservice.utils.UserHolder;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.ZoneId;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import static com.localservice.utils.RedisConstants.FEED_KEY;

@Service
public class FollowServiceImpl extends ServiceImpl<FollowMapper, Follow> implements IFollowService {
    private final StringRedisTemplate redis;
    private final IUserService users;
    private final BlogMapper blogs;
    private final CacheClient locks;

    public FollowServiceImpl(StringRedisTemplate redis, IUserService users, BlogMapper blogs, CacheClient locks) {
        this.redis = redis;
        this.users = users;
        this.blogs = blogs;
        this.locks = locks;
    }

    @Override
    public Result follow(Long followedId, Boolean following) {
        Long userId = UserHolder.getUser().getId();
        if (userId.equals(followedId) || users.getById(followedId) == null) {
            return Result.fail("Choose another member to follow.");
        }
        return locks.withLock("lock:follow:" + userId, () -> {
            hydrateSet(userId);
            if (following) {
                if (!follows(userId, followedId)) {
                    save(new Follow().setUserId(userId).setFollowUserId(followedId));
                }
                redis.opsForSet().add(followKey(userId), followedId.toString());
                List<Blog> recent = blogs.selectList(new QueryWrapper<Blog>().eq("user_id", followedId)
                        .orderByDesc("id").last("LIMIT 30"));
                for (Blog blog : recent) {
                    long published = blog.getCreateTime().atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
                    redis.opsForZSet().addIfAbsent(FEED_KEY + userId, blog.getId().toString(), published);
                }
            } else {
                remove(new QueryWrapper<Follow>().eq("user_id", userId).eq("follow_user_id", followedId));
                redis.opsForSet().remove(followKey(userId), followedId.toString());
                List<Object> postedIds = blogs.selectObjs(new QueryWrapper<Blog>().select("id").eq("user_id", followedId));
                if (!postedIds.isEmpty()) {
                    Object[] members = postedIds.stream().map(Object::toString).toArray();
                    redis.opsForZSet().remove(FEED_KEY + userId, members);
                }
            }
            return Result.ok();
        });
    }

    @Override
    public Result isFollow(Long followedId) {
        return Result.ok(follows(UserHolder.getUser().getId(), followedId));
    }

    @Override
    public Result followCommons(Long otherId) {
        Long userId = UserHolder.getUser().getId();
        hydrateSet(userId);
        hydrateSet(otherId);
        Set<String> common = redis.opsForSet().intersect(followKey(userId), followKey(otherId));
        if (common == null || common.isEmpty()) {
            return Result.ok(Collections.emptyList());
        }
        List<Long> ids = common.stream().map(Long::valueOf).collect(Collectors.toList());
        return Result.ok(users.listByIds(ids).stream().map(user -> BeanUtil.copyProperties(user, UserDTO.class))
                .collect(Collectors.toList()));
    }

    private void hydrateSet(Long id) {
        if (Boolean.TRUE.equals(redis.hasKey(followKey(id)))) {
            return;
        }
        String[] follows = query().eq("user_id", id).list().stream()
                .map(item -> item.getFollowUserId().toString()).toArray(String[]::new);
        if (follows.length > 0) {
            redis.opsForSet().add(followKey(id), follows);
        }
    }

    private boolean follows(Long userId, Long followedId) {
        return query().eq("user_id", userId).eq("follow_user_id", followedId).count() > 0;
    }

    private static String followKey(Long id) {
        return "follow:" + id;
    }
}
