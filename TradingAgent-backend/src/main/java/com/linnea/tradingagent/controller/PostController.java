package com.linnea.tradingagent.controller;

import java.util.List;
import java.util.Map;

import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.linnea.tradingagent.common.ApiResponse;
import com.linnea.tradingagent.common.AuthContext;
import com.linnea.tradingagent.dto.PostCreateRequest;
import com.linnea.tradingagent.entity.Post;
import com.linnea.tradingagent.entity.PostComment;
import com.linnea.tradingagent.service.CommunityService;

@RestController
@RequestMapping("/api/posts")
public class PostController {

    private final CommunityService communityService;

    public PostController(CommunityService communityService) {
        this.communityService = communityService;
    }

    @GetMapping
    public ApiResponse<List<Post>> list() {
        return ApiResponse.ok(communityService.postList());
    }

    @PostMapping
    public ApiResponse<Post> create(@RequestBody PostCreateRequest request) {
        return ApiResponse.ok(communityService.createPost(AuthContext.requireUserId(), request));
    }

    @PostMapping("/{id}/like")
    public ApiResponse<Post> like(@PathVariable String id) {
        return ApiResponse.ok(communityService.likePost(AuthContext.requireUserId(), id));
    }

    @GetMapping("/{id}/comments")
    public ApiResponse<List<PostComment>> comments(@PathVariable String id) {
        return ApiResponse.ok(communityService.comments(id));
    }

    @PostMapping("/{id}/comments")
    public ApiResponse<PostComment> addComment(@PathVariable String id, @RequestBody Map<String, String> body) {
        return ApiResponse.ok(communityService.addComment(AuthContext.requireUserId(), id,
                body == null ? null : body.get("body")));
    }

    @DeleteMapping("/{id}/comments/{commentId}")
    public ApiResponse<Void> deleteComment(@PathVariable String id, @PathVariable String commentId) {
        communityService.deleteComment(AuthContext.requireUserId(), id, commentId);
        return ApiResponse.ok();
    }
}
