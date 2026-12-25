package com.localservice.service;

import com.baomidou.mybatisplus.extension.service.IService;
import com.localservice.dto.Result;
import com.localservice.entity.BlogComments;

public interface IBlogCommentsService extends IService<BlogComments> {
    Result listComments(long blogId, int current);
    Result addComment(long blogId, String text);
}
