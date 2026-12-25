package com.localservice.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.experimental.Accessors;

import java.io.Serializable;
import java.time.LocalDateTime;

@Data
@EqualsAndHashCode(callSuper = false)
@Accessors(chain = true)
@TableName("tb_blog_comments")
public class BlogComments implements Serializable {

    private static final long serialVersionUID = 1L;

    @TableId(value = "id", type = IdType.AUTO)
    private Long id;

    private Long userId;

    private Long blogId;

    // Zero identifies a top-level comment; otherwise this points to its root comment.
    private Long parentId;

    // Identifies the specific comment being replied to.
    private Long answerId;

    private String content;

    private Integer liked;

    // 0 = visible, 1 = reported, 2 = hidden.
    private Integer status;

    private LocalDateTime createTime;

    private LocalDateTime updateTime;


}
