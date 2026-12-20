package com.linnea.tradingagent.service;

import java.time.LocalDateTime;
import java.util.List;

import org.springframework.stereotype.Service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.linnea.tradingagent.common.BizException;
import com.linnea.tradingagent.common.Ids;
import com.linnea.tradingagent.dto.ReviewCreateRequest;
import com.linnea.tradingagent.entity.Order;
import com.linnea.tradingagent.entity.Review;
import com.linnea.tradingagent.entity.User;
import com.linnea.tradingagent.mapper.OrderMapper;
import com.linnea.tradingagent.mapper.ReviewMapper;
import com.linnea.tradingagent.mapper.UserMapper;

@Service
public class ReviewService {

    private final ReviewMapper reviewMapper;
    private final OrderMapper orderMapper;
    private final UserMapper userMapper;
    private final UserService userService;

    public ReviewService(ReviewMapper reviewMapper, OrderMapper orderMapper,
                         UserMapper userMapper, UserService userService) {
        this.reviewMapper = reviewMapper;
        this.orderMapper = orderMapper;
        this.userMapper = userMapper;
        this.userService = userService;
    }

    public List<Review> received(String userId) {
        return reviewMapper.selectList(Wrappers.<Review>lambdaQuery()
                .eq(Review::getToId, userId)
                .orderByDesc(Review::getCreatedAt));
    }

    public List<Review> all() {
        return reviewMapper.selectList(Wrappers.<Review>lambdaQuery()
                .orderByDesc(Review::getCreatedAt));
    }

    public Review create(String userId, ReviewCreateRequest request) {
        Order order = orderMapper.selectById(request.orderId());
        if (order == null) {
            throw BizException.notFound("订单不存在");
        }
        if (!order.getBuyerId().equals(userId) && !order.getSellerId().equals(userId)) {
            throw BizException.forbidden("无权评价该订单");
        }
        if (!"已完成".equals(order.getStatus())) {
            throw BizException.conflict(40901, "只有已完成订单可以评价");
        }
        if (Boolean.TRUE.equals(order.getReviewed())) {
            throw BizException.conflict(40901, "该订单已评价");
        }
        if (request.text() == null || request.text().isBlank()) {
            throw BizException.badRequest("写两句真实感受，能帮到其他同学");
        }
        String toId = order.getBuyerId().equals(userId) ? order.getSellerId() : order.getBuyerId();
        Review review = new Review();
        review.setId(Ids.of("r"));
        review.setFromId(userId);
        review.setToId(toId);
        review.setOrderId(order.getId());
        int rating = request.rating() == null ? 5 : Math.max(1, Math.min(5, request.rating()));
        review.setRating(rating);
        review.setText(request.text().trim());
        review.setTags(request.tags() == null ? List.of() : request.tags());
        review.setCreatedAt(LocalDateTime.now());
        reviewMapper.insert(review);

        order.setReviewed(true);
        orderMapper.updateById(order);

        User target = userMapper.selectById(toId);
        if (target != null) {
            target.setCredit((target.getCredit() == null ? 90 : target.getCredit()) + (rating >= 5 ? 2 : 1));
            userMapper.updateById(target);
        }
        userService.refreshRating(toId);
        return review;
    }

    public void delete(String userId, String id) {
        Review review = reviewMapper.selectById(id);
        if (review == null) {
            return;
        }
        if (!review.getFromId().equals(userId)) {
            User user = userId == null ? null : userMapper.selectById(userId);
            if (user == null || !"admin".equals(user.getRole())) {
                throw BizException.forbidden("无权删除该评价");
            }
        }
        reviewMapper.deleteById(id);
        userService.refreshRating(review.getToId());
    }
}
