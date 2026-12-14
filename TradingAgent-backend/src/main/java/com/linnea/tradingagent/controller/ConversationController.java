package com.linnea.tradingagent.controller;

import java.util.List;
import java.util.Map;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.linnea.tradingagent.common.ApiResponse;
import com.linnea.tradingagent.common.AuthContext;
import com.linnea.tradingagent.dto.ConversationEnsureRequest;
import com.linnea.tradingagent.dto.MessageSendRequest;
import com.linnea.tradingagent.entity.Conversation;
import com.linnea.tradingagent.service.ChatService;

@RestController
@RequestMapping("/api/conversations")
public class ConversationController {

    private final ChatService chatService;

    public ConversationController(ChatService chatService) {
        this.chatService = chatService;
    }

    @GetMapping
    public ApiResponse<List<Conversation>> list() {
        return ApiResponse.ok(chatService.list(AuthContext.requireUserId()));
    }

    @PostMapping("/ensure")
    public ApiResponse<Conversation> ensure(@RequestBody ConversationEnsureRequest request) {
        return ApiResponse.ok(chatService.ensure(AuthContext.requireUserId(), request.peerId(), request.productId()));
    }

    @GetMapping("/{id}")
    public ApiResponse<Conversation> get(@PathVariable String id) {
        return ApiResponse.ok(chatService.get(AuthContext.requireUserId(), id));
    }

    @PostMapping("/{id}/messages")
    public ApiResponse<Map<String, Object>> send(@PathVariable String id, @RequestBody MessageSendRequest request) {
        return ApiResponse.ok(chatService.send(AuthContext.requireUserId(), id, request));
    }

    @PostMapping("/{id}/read")
    public ApiResponse<Conversation> read(@PathVariable String id) {
        return ApiResponse.ok(chatService.markRead(AuthContext.requireUserId(), id));
    }

    @GetMapping("/unread-count")
    public ApiResponse<Map<String, Object>> unread() {
        return ApiResponse.ok(Map.of("total", chatService.totalUnread(AuthContext.requireUserId())));
    }
}
