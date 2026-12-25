package com.localservice.controller;

import com.localservice.dto.Result;
import com.localservice.service.IBlogCommentsService;
import com.localservice.utils.PublicEndpoint;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/blog-comments")
public class BlogCommentsController {
    private final IBlogCommentsService comments;

    public BlogCommentsController(IBlogCommentsService comments) {
        this.comments = comments;
    }

    @PublicEndpoint
    @GetMapping("/{blogId}")
    public Result list(@PathVariable long blogId, @RequestParam(defaultValue = "1") int current) {
        return comments.listComments(blogId, current);
    }

    @PostMapping("/{blogId}")
    public Result add(@PathVariable long blogId, @RequestBody Map<String, String> request) {
        return comments.addComment(blogId, request.get("content"));
    }
}
