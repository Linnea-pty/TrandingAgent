package com.linnea.tradingagent.service;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.linnea.tradingagent.entity.Order;
import com.linnea.tradingagent.entity.Post;
import com.linnea.tradingagent.entity.Product;
import com.linnea.tradingagent.entity.Report;
import com.linnea.tradingagent.entity.User;
import com.linnea.tradingagent.entity.Wanted;
import com.linnea.tradingagent.mapper.OrderMapper;
import com.linnea.tradingagent.mapper.PostMapper;
import com.linnea.tradingagent.mapper.ProductMapper;
import com.linnea.tradingagent.mapper.ReportMapper;
import com.linnea.tradingagent.mapper.UserMapper;
import com.linnea.tradingagent.mapper.WantedMapper;

@Service
public class AdminService {

    private final UserMapper userMapper;
    private final ProductMapper productMapper;
    private final OrderMapper orderMapper;
    private final ReportMapper reportMapper;
    private final WantedMapper wantedMapper;
    private final PostMapper postMapper;

    public AdminService(UserMapper userMapper, ProductMapper productMapper, OrderMapper orderMapper,
                        ReportMapper reportMapper, WantedMapper wantedMapper, PostMapper postMapper) {
        this.userMapper = userMapper;
        this.productMapper = productMapper;
        this.orderMapper = orderMapper;
        this.reportMapper = reportMapper;
        this.wantedMapper = wantedMapper;
        this.postMapper = postMapper;
    }

    public Map<String, Object> stats() {
        List<Order> orders = orderMapper.selectList(null);
        long gmv = orders.stream()
                .filter(o -> "已完成".equals(o.getStatus()))
                .mapToLong(o -> o.getPrice() == null ? 0 : o.getPrice())
                .sum();
        long completed = orders.stream().filter(o -> "已完成".equals(o.getStatus())).count();
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("users", userMapper.selectCount(null));
        data.put("products", productMapper.selectCount(Wrappers.<Product>lambdaQuery().eq(Product::getStatus, "on")));
        data.put("orders", orders.size());
        data.put("gmv", gmv);
        data.put("completedOrders", completed);
        data.put("pendingProducts", productMapper.selectCount(
                Wrappers.<Product>lambdaQuery().eq(Product::getStatus, "review")));
        data.put("pendingReports", reportMapper.selectCount(
                Wrappers.<Report>lambdaQuery().eq(Report::getStatus, "待处理")));
        data.put("wanted", wantedMapper.selectCount(null));
        data.put("posts", postMapper.selectCount(null));
        List<User> users = userMapper.selectList(null);
        data.put("bannedUsers", users.stream().filter(u -> Boolean.TRUE.equals(u.getBanned())).count());
        return data;
    }
}
