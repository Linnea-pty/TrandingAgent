package com.linnea.tradingagent.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

import org.springframework.stereotype.Service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.linnea.tradingagent.common.BizException;
import com.linnea.tradingagent.dto.ContactUpdateRequest;
import com.linnea.tradingagent.dto.PasswordChangeRequest;
import com.linnea.tradingagent.entity.Favorite;
import com.linnea.tradingagent.entity.Product;
import com.linnea.tradingagent.entity.Review;
import com.linnea.tradingagent.entity.User;
import com.linnea.tradingagent.mapper.FavoriteMapper;
import com.linnea.tradingagent.mapper.ProductMapper;
import com.linnea.tradingagent.mapper.ReviewMapper;
import com.linnea.tradingagent.mapper.UserMapper;

@Service
public class UserService {

    private final UserMapper userMapper;
    private final ProductMapper productMapper;
    private final FavoriteMapper favoriteMapper;
    private final ReviewMapper reviewMapper;
    private final FileStorageService fileStorageService;

    public UserService(UserMapper userMapper, ProductMapper productMapper,
                       FavoriteMapper favoriteMapper, ReviewMapper reviewMapper,
                       FileStorageService fileStorageService) {
        this.userMapper = userMapper;
        this.productMapper = productMapper;
        this.favoriteMapper = favoriteMapper;
        this.reviewMapper = reviewMapper;
        this.fileStorageService = fileStorageService;
    }

    public User me(String userId) {
        User user = userMapper.selectById(userId);
        if (user == null) {
            throw BizException.notFound("用户不存在");
        }
        return user;
    }

    public User byId(String id) {
        return userMapper.selectById(id);
    }

    public List<User> list(String keyword) {
        var query = Wrappers.<User>lambdaQuery().orderByAsc(User::getId);
        if (keyword != null && !keyword.isBlank()) {
            String kw = keyword.trim();
            query.and(q -> q.like(User::getName, kw).or().like(User::getCollege, kw).or().like(User::getId, kw));
        }
        return userMapper.selectList(query);
    }

    public User verifyMe(String userId) {
        User user = me(userId);
        if (!Boolean.TRUE.equals(user.getVerified())) {
            user.setVerified(true);
            user.setCredit((user.getCredit() == null ? 90 : user.getCredit()) + 10);
            userMapper.updateById(user);
        }
        return user;
    }

    public User approve(String id) {
        User user = me(id);
        if (!Boolean.TRUE.equals(user.getVerified())) {
            user.setVerified(true);
            user.setCredit((user.getCredit() == null ? 90 : user.getCredit()) + 10);
            userMapper.updateById(user);
        }
        return user;
    }

    public User ban(String id, boolean banned) {
        User user = me(id);
        user.setBanned(banned);
        userMapper.updateById(user);
        if (banned) {
            List<Product> products = productMapper.selectList(
                    Wrappers.<Product>lambdaQuery().eq(Product::getSellerId, id));
            for (Product product : products) {
                product.setStatus("off");
                productMapper.updateById(product);
            }
        }
        return user;
    }

    public User addToBannedList(String id) {
        return ban(id, true);
    }

    public User removeFromBannedList(String id) {
        return ban(id, false);
    }

    public void changePassword(String userId, PasswordChangeRequest request) {
        User user = me(userId);
        if (request.newPassword() == null || request.newPassword().length() < 8) {
            throw BizException.badRequest("新密码至少 8 位");
        }
        String stored = user.getPassword();
        if (stored != null && !stored.isBlank()
                && (request.oldPassword() == null || !stored.equals(request.oldPassword()))) {
            throw BizException.badRequest("当前密码不正确");
        }
        user.setPassword(request.newPassword());
        userMapper.updateById(user);
    }

    public User updateContact(String userId, ContactUpdateRequest request) {
        User user = me(userId);
        if (request.phone() != null) {
            user.setPhone(request.phone().trim());
        }
        if (request.email() != null) {
            user.setEmail(request.email().trim());
        }
        userMapper.updateById(user);
        return user;
    }

    public User updateAvatar(String userId, String objectKey) {
        if (objectKey == null || objectKey.isBlank() || !objectKey.startsWith("avatar/")) {
            throw BizException.badRequest("头像路径不合法");
        }
        if (!fileStorageService.exists(objectKey)) {
            throw BizException.badRequest("头像已失效，请重新上传");
        }
        User user = me(userId);
        String oldKey = user.getAvatarKey();
        user.setAvatarKey(objectKey);
        user.setAvatarUrl(fileStorageService.urlFor(objectKey));
        userMapper.updateById(user);
        if (oldKey != null && !oldKey.isBlank() && !oldKey.equals(objectKey)) {
            fileStorageService.delete(oldKey);
        }
        return user;
    }

    public void refreshRating(String userId) {
        User user = me(userId);
        List<Review> reviews = reviewMapper.selectList(
                Wrappers.<Review>lambdaQuery().eq(Review::getToId, userId));
        if (!reviews.isEmpty()) {
            double avg = reviews.stream().mapToInt(Review::getRating).average().orElse(5.0);
            user.setRating(BigDecimal.valueOf(avg).setScale(1, RoundingMode.HALF_UP));
            userMapper.updateById(user);
        }
    }

    public void deleteFavoriteRelations(String productId) {
        favoriteMapper.delete(Wrappers.<Favorite>lambdaQuery().eq(Favorite::getProductId, productId));
    }
}
