package com.linnea.tradingagent.controller;

import java.util.List;
import java.util.Map;

import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.linnea.tradingagent.common.ApiResponse;
import com.linnea.tradingagent.common.AuthContext;
import com.linnea.tradingagent.dto.BehaviorEventRequest;
import com.linnea.tradingagent.service.ProfileAgentService;
import com.linnea.tradingagent.service.UserEventService;

@RestController
@RequestMapping("/api")
public class EventController {

    private final UserEventService eventService;
    private final ProfileAgentService profileAgentService;

    public EventController(UserEventService eventService, ProfileAgentService profileAgentService) {
        this.eventService = eventService;
        this.profileAgentService = profileAgentService;
    }

    /** 前端批量上报页面级行为：搜索词、详情停留时长、推荐曝光/点击/不感兴趣 */
    @PostMapping("/events")
    public ApiResponse<Map<String, Object>> ingest(@RequestBody(required = false) List<BehaviorEventRequest> events) {
        String userId = AuthContext.requireUserId();
        List<String> types = eventService.recordClientEvents(userId, events);
        if (types.contains(UserEventService.REC_DISMISS)) {
            profileAgentService.notifyActivity(userId, UserEventService.REC_DISMISS);
        } else if (types.contains(UserEventService.SEARCH)) {
            profileAgentService.notifyActivity(userId, UserEventService.SEARCH);
        } else if (types.contains(UserEventService.DWELL) || types.contains(UserEventService.REC_CLICK)) {
            profileAgentService.notifyActivity(userId, UserEventService.VIEW);
        }
        return ApiResponse.ok(Map.of("accepted", types.size()));
    }
}
