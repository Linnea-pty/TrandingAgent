package com.linnea.tradingagent.service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import org.springframework.stereotype.Service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.linnea.tradingagent.dto.BehaviorEventRequest;
import com.linnea.tradingagent.entity.UserEvent;
import com.linnea.tradingagent.entity.UserProfile;
import com.linnea.tradingagent.mapper.UserEventMapper;
import com.linnea.tradingagent.mapper.UserProfileMapper;

/**
 * 行为事件采集与查询。领域动作（浏览/收藏/评论/发帖/求购/下单）由服务端直接落库，
 * 搜索词、停留时长、推荐曝光/点击/不感兴趣由前端批量上报。
 */
@Service
public class UserEventService {

    public static final String VIEW = "view";
    public static final String DWELL = "dwell";
    public static final String SEARCH = "search";
    public static final String LIKE = "like";
    public static final String FAVORITE = "favorite";
    public static final String UNFAVORITE = "unfavorite";
    public static final String COMMENT = "comment";
    public static final String POST = "post";
    public static final String WANTED = "wanted";
    public static final String ORDER = "order";
    public static final String REC_IMPRESSION = "rec_impression";
    public static final String REC_CLICK = "rec_click";
    public static final String REC_DISMISS = "rec_dismiss";

    private static final Set<String> CLIENT_TYPES = Set.of(SEARCH, DWELL, REC_IMPRESSION, REC_CLICK, REC_DISMISS);
    private static final int MAX_BATCH = 40;

    private final UserEventMapper eventMapper;
    private final UserProfileMapper profileMapper;

    public UserEventService(UserEventMapper eventMapper, UserProfileMapper profileMapper) {
        this.eventMapper = eventMapper;
        this.profileMapper = profileMapper;
    }

    public void record(String userId, String type, String targetType, String targetId,
                       String targetTitle, String content, Integer dwellMs, Map<String, Object> metadata) {
        if (userId == null || userId.isBlank() || type == null || type.isBlank()) {
            return;
        }
        LocalDateTime now = LocalDateTime.now();
        UserEvent event = new UserEvent();
        event.setUserId(userId);
        event.setEventType(type.toLowerCase(Locale.ROOT));
        event.setTargetType(targetType == null ? "" : limit(targetType, 16));
        event.setTargetId(targetId == null ? "" : limit(targetId, 64));
        event.setTargetTitle(targetTitle == null ? "" : limit(targetTitle, 255));
        event.setContent(content == null ? null : limit(content, 500));
        event.setDwellMs(dwellMs == null ? 0 : Math.max(0, Math.min(dwellMs, 3_600_000)));
        event.setMetadata(metadata);
        event.setCreatedAt(now);
        eventMapper.insert(event);
        // 画像已存在时同步刷新最近活跃时间，后台无需等下一轮推理
        if (profileMapper.selectById(userId) != null) {
            profileMapper.update(null, Wrappers.<UserProfile>lambdaUpdate()
                    .eq(UserProfile::getUserId, userId)
                    .set(UserProfile::getLastActiveAt, now));
        }
    }

    public void recordDomain(String userId, String type, String targetType, String targetId,
                             String targetTitle, String content) {
        record(userId, type, targetType, targetId, targetTitle, content, 0, null);
    }

    /** 只接收页面级行为，忽略前端伪造的领域事件，避免画像信号被污染 */
    public List<String> recordClientEvents(String userId, List<BehaviorEventRequest> events) {
        List<String> acceptedTypes = new ArrayList<>();
        if (events == null || events.isEmpty()) {
            return acceptedTypes;
        }
        int count = 0;
        for (BehaviorEventRequest item : events) {
            if (item == null || count >= MAX_BATCH) {
                continue;
            }
            String type = item.getType() == null ? "" : item.getType().trim().toLowerCase(Locale.ROOT);
            if (!CLIENT_TYPES.contains(type)) {
                continue;
            }
            String targetType = item.getTargetType() == null ? "" : item.getTargetType().trim();
            String targetId = item.getTargetId() == null ? "" : item.getTargetId().trim();
            if (!targetId.isEmpty() && targetType.isEmpty()) {
                targetType = "product";
            }
            record(userId, type, targetType, targetId, "", item.getContent(), item.getDwellMs(), item.getMetadata());
            acceptedTypes.add(type);
            count++;
        }
        return acceptedTypes;
    }

    public List<UserEvent> recent(String userId, int days, int limit) {
        LocalDateTime since = LocalDateTime.now().minusDays(Math.max(1, days));
        return eventMapper.selectList(Wrappers.<UserEvent>lambdaQuery()
                .eq(UserEvent::getUserId, userId)
                .ge(UserEvent::getCreatedAt, since)
                .orderByDesc(UserEvent::getCreatedAt)
                .last("limit " + Math.max(1, Math.min(limit, 500))));
    }

    public List<UserEvent> recentByType(String userId, String type, int days, int limit) {
        LocalDateTime since = LocalDateTime.now().minusDays(Math.max(1, days));
        return eventMapper.selectList(Wrappers.<UserEvent>lambdaQuery()
                .eq(UserEvent::getUserId, userId)
                .eq(UserEvent::getEventType, type)
                .ge(UserEvent::getCreatedAt, since)
                .orderByDesc(UserEvent::getCreatedAt)
                .last("limit " + Math.max(1, Math.min(limit, 500))));
    }

    public LocalDateTime latestEventTime(String userId) {
        List<UserEvent> latest = eventMapper.selectList(Wrappers.<UserEvent>lambdaQuery()
                .eq(UserEvent::getUserId, userId)
                .orderByDesc(UserEvent::getCreatedAt)
                .last("limit 1"));
        return latest.isEmpty() ? null : latest.get(0).getCreatedAt();
    }

    public boolean hasEvents(String userId) {
        return eventMapper.selectCount(Wrappers.<UserEvent>lambdaQuery()
                .eq(UserEvent::getUserId, userId)) > 0;
    }

    public Set<String> dismissedProductIds(String userId) {
        Set<String> ids = new LinkedHashSet<>();
        List<UserEvent> events = eventMapper.selectList(Wrappers.<UserEvent>lambdaQuery()
                .eq(UserEvent::getUserId, userId)
                .eq(UserEvent::getEventType, REC_DISMISS)
                .orderByDesc(UserEvent::getCreatedAt));
        for (UserEvent event : events) {
            if (event.getTargetId() != null && !event.getTargetId().isBlank()) {
                ids.add(event.getTargetId());
            }
        }
        return ids;
    }

    private String limit(String value, int max) {
        String text = value.trim();
        return text.length() > max ? text.substring(0, max) : text;
    }
}
