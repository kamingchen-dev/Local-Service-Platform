package com.localservice.service.impl;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.localservice.dto.Result;
import com.localservice.entity.Blog;
import com.localservice.entity.BlogComments;
import com.localservice.entity.User;
import com.localservice.mapper.BlogMapper;
import com.localservice.mapper.BlogCommentsMapper;
import com.localservice.service.IBlogCommentsService;
import com.localservice.service.IUserService;
import com.localservice.utils.UserHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Service
public class BlogCommentsServiceImpl extends ServiceImpl<BlogCommentsMapper, BlogComments>
        implements IBlogCommentsService {
    private final IUserService users;
    private final BlogMapper blogs;

    public BlogCommentsServiceImpl(IUserService users, BlogMapper blogs) {
        this.users = users;
        this.blogs = blogs;
    }

    @Override
    public Result listComments(long blogId, int current) {
        if (current < 1 || current > 200) {
            return Result.fail("Enter a valid page.");
        }
        Page<BlogComments> page = query().eq("blog_id", blogId).eq("status", 0)
                .orderByAsc("id").page(new Page<>(current, 20));
        List<BlogComments> records = page.getRecords();
        Map<Long, String> names = new HashMap<>();
        if (!records.isEmpty()) {
            users.listByIds(records.stream().map(BlogComments::getUserId).collect(Collectors.toSet()))
                    .forEach(user -> names.put(user.getId(), user.getNickName()));
        }
        return Result.ok(records.stream().map(comment -> {
            Map<String, Object> data = new LinkedHashMap<>();
            data.put("id", comment.getId());
            data.put("name", names.getOrDefault(comment.getUserId(), "Former member"));
            data.put("content", comment.getContent());
            data.put("createdAt", comment.getCreateTime());
            return data;
        }).collect(Collectors.toList()), page.getTotal());
    }

    @Override
    @Transactional
    public Result addComment(long blogId, String text) {
        String content = text == null ? "" : text.trim();
        if (content.isEmpty() || content.length() > 255) {
            return Result.fail("Enter a comment with 1 to 255 characters.");
        }
        int updated = blogs.update(null, new com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper<Blog>()
                .eq("id", blogId).setSql("comments = COALESCE(comments, 0) + 1"));
        if (updated == 0) {
            return Result.fail("Review not found.");
        }
        BlogComments comment = new BlogComments().setBlogId(blogId).setUserId(UserHolder.getUser().getId())
                .setContent(content).setParentId(0L).setAnswerId(0L).setLiked(0).setStatus(0);
        if (!save(comment)) {
            throw new IllegalStateException("Comment could not be stored");
        }
        return Result.ok(comment.getId());
    }
}
