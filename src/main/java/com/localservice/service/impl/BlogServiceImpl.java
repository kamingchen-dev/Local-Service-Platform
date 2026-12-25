package com.localservice.service.impl;

import cn.hutool.core.bean.BeanUtil;
import cn.hutool.core.util.BooleanUtil;
import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.localservice.dto.Result;
import com.localservice.dto.ScrollResult;
import com.localservice.dto.UserDTO;
import com.localservice.entity.Blog;
import com.localservice.entity.Follow;
import com.localservice.entity.User;
import com.localservice.mapper.BlogMapper;
import com.localservice.mapper.ShopMapper;
import com.localservice.service.IBlogService;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.localservice.service.IFollowService;
import com.localservice.service.IUserService;
import com.localservice.utils.SystemConstants;
import com.localservice.utils.UserHolder;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ZSetOperations;
import org.springframework.stereotype.Service;

import javax.annotation.Resource;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import static com.localservice.utils.RedisConstants.BLOG_LIKED_KEY;
import static com.localservice.utils.RedisConstants.FEED_KEY;

@Service
public class BlogServiceImpl extends ServiceImpl<BlogMapper, Blog> implements IBlogService {

    @Resource
    private IUserService userService;

    @Resource
    private StringRedisTemplate stringRedisTemplate;

    @Resource
    private IFollowService followService;

    @Resource
    private ShopMapper shopMapper;

    @Override
    public Result queryHotBlog(Integer current) {
        Page<Blog> page = query()
                .orderByDesc("liked")
                .page(new Page<>(current, SystemConstants.MAX_PAGE_SIZE));
        List<Blog> records = page.getRecords();
        records.forEach(blog -> {
            this.queryBlogUser(blog);
            this.isBlogLiked(blog);
        });
        return Result.ok(records);
    }

    @Override
    public Result queryBlogOfShop(Long shopId, int current) {
        if (current < 1 || current > 200) {
            return Result.fail("Enter a valid page.");
        }
        Page<Blog> page = query().eq("shop_id", shopId).orderByDesc("id")
                .page(new Page<>(current, SystemConstants.MAX_PAGE_SIZE));
        page.getRecords().forEach(blog -> {
            queryBlogUser(blog);
            isBlogLiked(blog);
        });
        return Result.ok(page.getRecords(), page.getTotal());
    }

    @Override
    public Result queryBlogById(Long id) {
        Blog blog = getById(id);
        if(blog==null){
            return Result.fail("Blog post not found");
        }
        queryBlogUser(blog);

        isBlogLiked(blog);

        return Result.ok(blog);
    }

    private void isBlogLiked(Blog blog) {
        UserDTO user = UserHolder.getUser();
        if(user==null){
            return;
        }
        Long userId = user.getId();
        String key = BLOG_LIKED_KEY + blog.getId();
        Double score = stringRedisTemplate.opsForZSet().score(key, userId.toString());
        blog.setIsLike(score != null);
    }

    @Override
    public Result likeBlog(Long id) {
        if (getById(id) == null) {
            return Result.fail("Review not found.");
        }
        Long userId = UserHolder.getUser().getId();
        String key = BLOG_LIKED_KEY + id;
        Double score = stringRedisTemplate.opsForZSet().score(key, userId.toString());
        if(score==null){
            boolean isSuccess = update().setSql("liked = liked + 1").eq("id", id).update();
            if(isSuccess){
                stringRedisTemplate.opsForZSet().add(key, userId.toString(), System.currentTimeMillis());
            }
        }else{
            boolean isSuccess = update().setSql("liked = liked - 1").eq("id", id).update();
            if(isSuccess){
                stringRedisTemplate.opsForZSet().remove(key, userId.toString());
            }
        }

        return Result.ok();
    }

    @Override
    public Result queryBlogLikes(Long id) {
        String key = BLOG_LIKED_KEY + id;
        Set<String> top5 = stringRedisTemplate.opsForZSet().range(key, 0, 4);
        if(top5==null||top5.isEmpty()){
            return Result.ok(Collections.emptyList());
        }
        List<Long> ids = top5.stream().map(Long::valueOf).collect(Collectors.toList());
        String idStr = StrUtil.join(",", ids);
        List<UserDTO> userDTOS = userService.query()
                .in("id", ids)
                .last("ORDER BY FIELD(id,"+idStr+")").list()
                .stream()
                .map(user -> BeanUtil.copyProperties(user, UserDTO.class))
                .collect(Collectors.toList());

        return Result.ok(userDTOS);
    }

    @Override
    public Result saveBlog(Blog blog) {
        UserDTO user = UserHolder.getUser();
        String title = blog.getTitle() == null ? "" : blog.getTitle().trim();
        String content = blog.getContent() == null ? "" : blog.getContent().trim();
        if (title.isEmpty() || title.length() > 255 || content.isEmpty() || content.length() > 2048
                || blog.getShopId() == null || shopMapper.selectById(blog.getShopId()) == null) {
            return Result.fail("Choose a shop and enter a review title and text.");
        }
        Blog published = new Blog().setShopId(blog.getShopId()).setUserId(user.getId())
                .setTitle(title).setContent(content).setImages(acceptedImages(blog.getImages(), user.getId()))
                .setLiked(0).setComments(0);
        if (!save(published)) {
            return Result.fail("The review could not be published.");
        }
        blog = published;
        List<Follow> followUsers = followService.query().eq("follow_user_id", user.getId()).list();
        // Fan out the new blog to each follower's time-ordered inbox.
        for(Follow follow:followUsers){
            Long userId = follow.getUserId();
            String key = "feed:" + userId;
            stringRedisTemplate.opsForZSet().add(key, blog.getId().toString(), System.currentTimeMillis());
        }
        return Result.ok(blog.getId());
    }

    @Override
    public Result queryBlogOfFollow(Long max, Integer offset) {
        Long userId = UserHolder.getUser().getId();
        String key = FEED_KEY + userId;
        // Score-based scrolling remains stable when newer feed entries arrive between requests.
        Set<ZSetOperations.TypedTuple<String>> typedTuples = stringRedisTemplate.opsForZSet()
                .reverseRangeByScoreWithScores(key, 0, max, offset, 2);
        if(typedTuples == null||typedTuples.isEmpty()){
            return Result.ok();
        }
        List<Long> ids = new ArrayList<>(typedTuples.size());
        long minTime = 0;
        int os = 0;
        for (ZSetOperations.TypedTuple<String> typedTuple : typedTuples) {
            ids.add(Long.valueOf(typedTuple.getValue()));
            long time = typedTuple.getScore().longValue();
            if(time == minTime){
                os++;
            }else{
                minTime = time;
                os = 1;
            }

        }
        String idStr = StrUtil.join(",", ids);
        List<Blog> blogs = query()
                .in("id", ids)
                .last("ORDER BY FIELD(id," + idStr + ")")
                .list();

        for (Blog blog : blogs) {
            queryBlogUser(blog);
            isBlogLiked(blog);
        }
        ScrollResult r = new ScrollResult();
        r.setList(blogs);
        r.setOffset(minTime == max ? os + offset : os);
        r.setMinTime(minTime);
        return Result.ok(r);
    }

    private String acceptedImages(String images, Long userId) {
        if (images == null || images.isEmpty()) {
            return "";
        }
        String prefix = "/uploads/blogs/" + userId + "-";
        return java.util.Arrays.stream(images.split(",")).filter(image ->
                image.startsWith(prefix) && image.substring(prefix.length()).matches("[a-f0-9-]{36}\\.(jpeg|png)"))
                .limit(4).collect(java.util.stream.Collectors.joining(","));
    }

    private void queryBlogUser(Blog blog) {
        Long userId = blog.getUserId();
        User user = userService.getById(userId);
        blog.setName(user == null ? "Former member" : user.getNickName());
        blog.setIcon(user == null ? null : user.getIcon());
    }


}
