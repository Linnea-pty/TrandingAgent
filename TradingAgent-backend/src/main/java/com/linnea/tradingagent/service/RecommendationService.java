package com.linnea.tradingagent.service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.springframework.stereotype.Service;

import com.linnea.tradingagent.common.BizException;
import com.linnea.tradingagent.entity.Product;
import com.linnea.tradingagent.entity.UserProfile;
import com.linnea.tradingagent.entity.UserRecommendation;

/**
 * 推荐结果读取与「不感兴趣」反馈。前台只返回商品与批次元信息，
 * 不下发画像细节与推理过程。
 */
@Service
public class RecommendationService {

    private final ProfileAgentService profileAgentService;
    private final UserEventService eventService;
    private final ProductService productService;

    public RecommendationService(ProfileAgentService profileAgentService, UserEventService eventService,
                                 ProductService productService) {
        this.profileAgentService = profileAgentService;
        this.eventService = eventService;
        this.productService = productService;
    }

    public Map<String, Object> forUser(String userId, int limit) {
        int safeLimit = Math.max(1, Math.min(limit, 12));
        UserProfile profile = profileAgentService.ensureProfile(userId);
        Set<String> dismissed = eventService.dismissedProductIds(userId);
        List<Product> items = new ArrayList<>();
        for (UserRecommendation row : profileAgentService.latestRecommendations(userId)) {
            if (items.size() >= safeLimit) {
                break;
            }
            if (dismissed.contains(row.getProductId())) {
                continue;
            }
            try {
                Product product = productService.get(row.getProductId());
                if (!"on".equals(product.getStatus())) {
                    continue;
                }
                items.add(product);
            } catch (Exception ignored) {
                // 商品已下架或删除时跳过，继续取下一件
            }
        }
        // 批次结果被过滤到不足时，触发一次异步重推理，下次访问补齐
        if (items.size() < Math.min(4, safeLimit)) {
            profileAgentService.notifyActivity(userId, UserEventService.REC_DISMISS);
        }
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("items", items);
        data.put("generatedAt", profile.getLastReasonedAt());
        data.put("version", profile.getVersion());
        return data;
    }

    public Map<String, Object> dismiss(String userId, String productId) {
        if (productId == null || productId.isBlank()) {
            throw BizException.badRequest("缺少商品 ID");
        }
        eventService.recordDomain(userId, UserEventService.REC_DISMISS, "product", productId.trim(), "", null);
        profileAgentService.notifyActivity(userId, UserEventService.REC_DISMISS);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("productId", productId.trim());
        data.put("dismissed", true);
        return data;
    }
}
