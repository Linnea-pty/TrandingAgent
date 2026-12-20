package com.linnea.tradingagent.service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.linnea.tradingagent.common.BizException;
import com.linnea.tradingagent.common.Ids;
import com.linnea.tradingagent.common.TimeLabels;
import com.linnea.tradingagent.dto.ChatCheckRequest;
import com.linnea.tradingagent.dto.ChatMessage;
import com.linnea.tradingagent.dto.Finding;
import com.linnea.tradingagent.dto.MessageSendRequest;
import com.linnea.tradingagent.entity.Conversation;
import com.linnea.tradingagent.entity.MessageEntity;
import com.linnea.tradingagent.entity.Product;
import com.linnea.tradingagent.mapper.ConversationMapper;
import com.linnea.tradingagent.mapper.MessageMapper;
import com.linnea.tradingagent.mapper.ProductMapper;

/**
 * 会话以“买家 owner_id / 卖家 peer_id”为规范存储；
 * 查询时按当前用户视角映射，保证买卖双方都能像正常聊天一样查看同一条线程。
 */
@Service
public class ChatService {

    private final ConversationMapper conversationMapper;
    private final MessageMapper messageMapper;
    private final ProductMapper productMapper;
    private final ModerationService moderationService;
    private final MonitorService monitorService;

    public ChatService(ConversationMapper conversationMapper, MessageMapper messageMapper,
                       ProductMapper productMapper, ModerationService moderationService,
                       MonitorService monitorService) {
        this.conversationMapper = conversationMapper;
        this.messageMapper = messageMapper;
        this.productMapper = productMapper;
        this.moderationService = moderationService;
        this.monitorService = monitorService;
    }

    public List<Conversation> list(String userId) {
        List<Conversation> conversations = conversationMapper.selectList(
                Wrappers.<Conversation>lambdaQuery()
                        .and(q -> q.eq(Conversation::getOwnerId, userId)
                                .or()
                                .eq(Conversation::getPeerId, userId))
                        .orderByDesc(Conversation::getUpdatedAt));
        List<Conversation> result = new ArrayList<>();
        for (Conversation conversation : conversations) {
            result.add(view(conversation, userId));
        }
        return result;
    }

    public Conversation ensure(String userId, String peerId, String productId) {
        if (peerId == null || peerId.isBlank()) {
            throw BizException.badRequest("缺少聊天对象");
        }
        Conversation conversation = find(userId, peerId, productId);
        if (conversation == null) {
            conversation = create(userId, peerId, productId, true);
        }
        return view(conversation, userId);
    }

    public Conversation get(String userId, String id) {
        return view(requireParticipant(userId, id), userId);
    }

    public Map<String, Object> send(String userId, String id, MessageSendRequest request) {
        Conversation conversation = requireParticipant(userId, id);
        String text = request.text() == null ? "" : request.text().trim();
        if (text.isEmpty()) {
            throw BizException.badRequest("消息不能为空");
        }
        // 审核 Agent 结合最近对话做语义判断，避免单句误杀或漏掉变体引流
        var check = moderationService.checkChat(new ChatCheckRequest(id, text), recentHistory(id));
        if ("block".equals(check.get("verdict"))) {
            String reason = "该内容涉及校园违禁事项，不会进入聊天记录。";
            if (check.get("finding") instanceof Finding finding
                    && finding.getMessage() != null && !finding.getMessage().isBlank()) {
                reason = finding.getMessage();
            }
            throw BizException.badRequest(reason);
        }
        boolean fromBuyer = conversation.getOwnerId().equals(userId);
        MessageEntity message = appendMessage(conversation, fromBuyer, text);
        // 监控 Agent 异步观察对话风险，不阻断发送、不发起对话
        monitorService.observeChatAsync(conversation, userId, text);
        ChatMessage dto = toDto(message, false);
        return Map.of("message", dto, "conversationId", id);
    }

    public Conversation markRead(String userId, String id) {
        Conversation conversation = requireParticipant(userId, id);
        boolean sellerView = !conversation.getOwnerId().equals(userId);
        if (sellerView) {
            conversation.setPeerUnread(0);
        } else {
            conversation.setUnread(0);
        }
        conversationMapper.updateById(conversation);
        return view(conversation, userId);
    }

    public int totalUnread(String userId) {
        List<Conversation> owned = conversationMapper.selectList(
                Wrappers.<Conversation>lambdaQuery().eq(Conversation::getOwnerId, userId));
        List<Conversation> received = conversationMapper.selectList(
                Wrappers.<Conversation>lambdaQuery().eq(Conversation::getPeerId, userId));
        int total = owned.stream().mapToInt(c -> c.getUnread() == null ? 0 : c.getUnread()).sum();
        total += received.stream().mapToInt(c -> c.getPeerUnread() == null ? 0 : c.getPeerUnread()).sum();
        return total;
    }

    private Conversation find(String firstUser, String secondUser, String productId) {
        Conversation direct = queryOne(firstUser, secondUser, productId);
        if (direct != null) {
            return direct;
        }
        return queryOne(secondUser, firstUser, productId);
    }

    private Conversation queryOne(String ownerId, String peerId, String productId) {
        var query = Wrappers.<Conversation>lambdaQuery()
                .eq(Conversation::getOwnerId, ownerId)
                .eq(Conversation::getPeerId, peerId);
        if (productId == null || productId.isBlank()) {
            query.isNull(Conversation::getProductId);
        } else {
            query.eq(Conversation::getProductId, productId);
        }
        List<Conversation> rows = conversationMapper.selectList(query
                .orderByDesc(Conversation::getUpdatedAt).last("limit 1"));
        return rows.isEmpty() ? null : rows.get(0);
    }

    private Conversation create(String buyerId, String sellerId, String productId, boolean greeting) {
        Conversation conversation = new Conversation();
        conversation.setId(Ids.of("c"));
        conversation.setOwnerId(buyerId);
        conversation.setPeerId(sellerId);
        conversation.setProductId(productId);
        conversation.setUnread(0);
        conversation.setPeerUnread(0);
        conversation.setTime(TimeLabels.hhmm());
        conversation.setCreatedAt(LocalDateTime.now());
        conversation.setUpdatedAt(LocalDateTime.now());
        conversationMapper.insert(conversation);

        if (greeting && productId != null && !productId.isBlank()) {
            Product product = productMapper.selectById(productId);
            if (product != null) {
                MessageEntity greetingMessage = new MessageEntity();
                greetingMessage.setConversationId(conversation.getId());
                greetingMessage.setSender("peer");
                greetingMessage.setText("你好，这件还在的，可以先约时间看实物。");
                greetingMessage.setTime(TimeLabels.hhmm());
                greetingMessage.setImage(false);
                greetingMessage.setCreatedAt(LocalDateTime.now());
                messageMapper.insert(greetingMessage);
            }
        }
        return conversation;
    }

    /** 会话最近 6 条消息，按买家/卖家视角拼成上下文，供审核 Agent 判断交易意图 */
    private List<String> recentHistory(String conversationId) {
        List<MessageEntity> recent = messageMapper.selectList(Wrappers.<MessageEntity>lambdaQuery()
                .eq(MessageEntity::getConversationId, conversationId)
                .orderByDesc(MessageEntity::getId)
                .last("limit 6"));
        Collections.reverse(recent);
        List<String> history = new ArrayList<>();
        for (MessageEntity row : recent) {
            String speaker = "me".equals(row.getSender()) ? "买家" : "卖家";
            history.add(speaker + "：" + (row.getText() == null ? "" : row.getText()));
        }
        return history;
    }

    private Conversation requireParticipant(String userId, String id) {
        Conversation conversation = conversationMapper.selectById(id);
        if (conversation == null
                || (!conversation.getOwnerId().equals(userId) && !conversation.getPeerId().equals(userId))) {
            throw BizException.notFound("会话不存在");
        }
        return conversation;
    }

    private MessageEntity appendMessage(Conversation conversation, boolean fromBuyer, String text) {
        String time = TimeLabels.hhmm();
        MessageEntity message = new MessageEntity();
        message.setConversationId(conversation.getId());
        message.setSender(fromBuyer ? "me" : "peer");
        message.setText(text);
        message.setTime(time);
        message.setImage(false);
        message.setCreatedAt(LocalDateTime.now());
        messageMapper.insert(message);

        conversation.setTime(time);
        conversation.setUpdatedAt(LocalDateTime.now());
        if (fromBuyer) {
            conversation.setPeerUnread((conversation.getPeerUnread() == null ? 0 : conversation.getPeerUnread()) + 1);
        } else {
            conversation.setUnread((conversation.getUnread() == null ? 0 : conversation.getUnread()) + 1);
        }
        conversationMapper.updateById(conversation);
        return message;
    }

    private Conversation view(Conversation raw, String viewerId) {
        boolean sellerView = !raw.getOwnerId().equals(viewerId) && raw.getPeerId().equals(viewerId);
        Conversation view = new Conversation();
        view.setId(raw.getId());
        view.setOwnerId(viewerId);
        view.setPeerId(sellerView ? raw.getOwnerId() : raw.getPeerId());
        view.setProductId(raw.getProductId());
        view.setTime(raw.getTime());
        view.setCreatedAt(raw.getCreatedAt());
        view.setUpdatedAt(raw.getUpdatedAt());
        view.setUnread(sellerView ? raw.getPeerUnread() : raw.getUnread());
        view.setPeerUnread(0);
        view.setMessages(messages(raw.getId(), sellerView));
        return view;
    }

    private List<ChatMessage> messages(String conversationId, boolean sellerView) {
        List<MessageEntity> rows = messageMapper.selectList(Wrappers.<MessageEntity>lambdaQuery()
                .eq(MessageEntity::getConversationId, conversationId)
                .orderByAsc(MessageEntity::getId));
        List<ChatMessage> messages = new ArrayList<>();
        for (MessageEntity row : rows) {
            messages.add(toDto(row, sellerView));
        }
        return messages;
    }

    private ChatMessage toDto(MessageEntity row, boolean sellerView) {
        String from = row.getSender();
        if (sellerView) {
            from = "me".equals(from) ? "peer" : "me";
        }
        return new ChatMessage(from, row.getText(), row.getTime(), row.getCardProductId(),
                Boolean.TRUE.equals(row.getImage()));
    }
}
