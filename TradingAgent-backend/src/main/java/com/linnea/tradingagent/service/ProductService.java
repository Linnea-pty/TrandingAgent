package com.linnea.tradingagent.service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.linnea.tradingagent.common.BizException;
import com.linnea.tradingagent.common.Ids;
import com.linnea.tradingagent.common.PageResult;
import com.linnea.tradingagent.dto.ImageInput;
import com.linnea.tradingagent.dto.ProductRequest;
import com.linnea.tradingagent.dto.PublishCheckRequest;
import com.linnea.tradingagent.dto.PublishCheckResult;
import com.linnea.tradingagent.entity.Favorite;
import com.linnea.tradingagent.entity.Product;
import com.linnea.tradingagent.entity.ProductImage;
import com.linnea.tradingagent.entity.User;
import com.linnea.tradingagent.mapper.FavoriteMapper;
import com.linnea.tradingagent.mapper.ProductImageMapper;
import com.linnea.tradingagent.mapper.ProductMapper;
import com.linnea.tradingagent.mapper.UserMapper;

@Service
public class ProductService {

    private final ProductMapper productMapper;
    private final ProductImageMapper productImageMapper;
    private final FavoriteMapper favoriteMapper;
    private final UserMapper userMapper;
    private final ModerationService moderationService;
    private final MonitorService monitorService;
    private final FileStorageService fileStorageService;
    private final UserEventService userEventService;
    private final ProfileAgentService profileAgentService;

    public ProductService(ProductMapper productMapper, ProductImageMapper productImageMapper,
                          FavoriteMapper favoriteMapper, UserMapper userMapper,
                          ModerationService moderationService, MonitorService monitorService,
                          FileStorageService fileStorageService, UserEventService userEventService,
                          ProfileAgentService profileAgentService) {
        this.productMapper = productMapper;
        this.productImageMapper = productImageMapper;
        this.favoriteMapper = favoriteMapper;
        this.userMapper = userMapper;
        this.moderationService = moderationService;
        this.monitorService = monitorService;
        this.fileStorageService = fileStorageService;
        this.userEventService = userEventService;
        this.profileAgentService = profileAgentService;
    }

    public PageResult<Product> list(String keyword, String category, String condition, String campus,
                                    Integer priceMin, Integer priceMax, Integer days, Boolean onlyVerified,
                                    String sort, String status, int page, int size) {
        List<Product> all = productMapper.selectList(
                Wrappers.<Product>lambdaQuery().orderByDesc(Product::getCreatedAt));
        String kw = keyword == null ? "" : keyword.trim().toLowerCase(Locale.ROOT);
        LocalDateTime threshold = days == null || days >= 9999 ? null : LocalDateTime.now().minusDays(days);

        List<Product> filtered = new ArrayList<>();
        for (Product product : all) {
            if (status != null && !status.isBlank() && !"all".equalsIgnoreCase(status)
                    && !status.equals(product.getStatus())) {
                continue;
            }
            if (!isBlank(category) && !"全部".equals(category) && !category.equals(product.getCategory())) {
                continue;
            }
            if (!isBlank(condition) && !"全部".equals(condition) && !condition.equals(product.getItemCondition())) {
                continue;
            }
            if (!isBlank(campus) && !"全部".equals(campus) && !campus.equals(product.getCampus())) {
                continue;
            }
            if (priceMin != null && product.getPrice() < priceMin) {
                continue;
            }
            if (priceMax != null && product.getPrice() > priceMax) {
                continue;
            }
            if (threshold != null && product.getCreatedAt() != null && product.getCreatedAt().isBefore(threshold)) {
                continue;
            }
            if (Boolean.TRUE.equals(onlyVerified)) {
                User seller = userMapper.selectById(product.getSellerId());
                if (seller == null || !Boolean.TRUE.equals(seller.getVerified())) {
                    continue;
                }
            }
            if (!kw.isEmpty()) {
                String haystack = (product.getTitle() + " " + product.getDescription() + " "
                        + (product.getTags() == null ? "" : String.join(" ", product.getTags())) + " "
                        + product.getCategory()).toLowerCase(Locale.ROOT);
                if (!haystack.contains(kw)) {
                    continue;
                }
            }
            filtered.add(product);
        }

        Comparator<Product> comparator = Comparator.comparing(
                p -> p.getCreatedAt() == null ? LocalDateTime.MIN : p.getCreatedAt());
        if ("priceAsc".equalsIgnoreCase(sort)) {
            comparator = Comparator.comparingInt(Product::getPrice);
        } else if ("priceDesc".equalsIgnoreCase(sort)) {
            comparator = Comparator.comparingInt(Product::getPrice).reversed();
        } else if ("likes".equalsIgnoreCase(sort)) {
            comparator = Comparator.<Product>comparingInt(p -> p.getLikes() == null ? 0 : p.getLikes()).reversed();
        } else {
            comparator = comparator.reversed();
        }
        filtered.sort(comparator);

        int safePage = Math.max(1, page);
        int safeSize = Math.max(1, Math.min(size, 500));
        int from = Math.min((safePage - 1) * safeSize, filtered.size());
        int to = Math.min(from + safeSize, filtered.size());
        List<Product> pageItems = new ArrayList<>(filtered.subList(from, to));
        attachImages(pageItems);
        return new PageResult<>(pageItems, filtered.size(), safePage, safeSize);
    }

    public Product get(String id) {
        Product product = productMapper.selectById(id);
        if (product == null) {
            throw BizException.notFound("商品不存在或已下架");
        }
        attachImages(product);
        return product;
    }

    public Product create(String userId, ProductRequest request) {
        validate(request);
        PublishCheckResult check = moderationService.checkPublish(new PublishCheckRequest(
                request.title(), request.desc(), request.condition(), request.category(),
                request.price(), moderationImages(request.images())));
        if ("block".equals(check.verdict())) {
            String reason = check.findings().stream()
                    .filter(f -> "block".equals(f.getVerdict()))
                    .findFirst().map(f -> f.getRule() + "：" + f.getMessage())
                    .orElse("内容未通过审核");
            throw BizException.badRequest(reason);
        }
        Product product = new Product();
        product.setId(Ids.of("p"));
        apply(product, request);
        product.setSellerId(userId);
        product.setCreatedAt(LocalDateTime.now());
        product.setViews(0);
        product.setLikes(0);
        product.setStatus("review");
        product.setSeed((int) (Math.random() * 20));
        productMapper.insert(product);
        saveImages(product.getId(), request.images());
        attachImages(product);
        // 审核 Agent 真实存档发布快照；监控 Agent 异步观察价格偏离 / 引流词
        moderationService.captureSnapshot(product, "publish");
        monitorService.observeListingAsync(product, "publish", List.of());
        return product;
    }

    public Product update(String userId, String id, ProductRequest request) {
        Product product = get(id);
        if (!product.getSellerId().equals(userId)) {
            throw BizException.forbidden("只能编辑自己发布的商品");
        }
        validate(request);
        // 编辑同样要过发布预检，避免先发合规内容再改成违规内容绕过守门
        PublishCheckResult check = moderationService.checkPublish(new PublishCheckRequest(
                request.title(), request.desc(), request.condition(), request.category(),
                request.price(), moderationImages(request.images())));
        if ("block".equals(check.verdict())) {
            String reason = check.findings().stream()
                    .filter(f -> "block".equals(f.getVerdict()))
                    .findFirst().map(f -> f.getRule() + "：" + f.getMessage())
                    .orElse("内容未通过审核");
            throw BizException.badRequest(reason);
        }
        apply(product, request);
        product.setStatus("review");
        // 保留 id / seller / 统计字段
        productMapper.updateById(product);
        saveImages(id, request.images());
        attachImages(product);
        // 修改前先比对新值与上一版快照，再把新内容存档为基线
        List<String> drift = moderationService.driftFields(id);
        moderationService.captureSnapshot(product, "update");
        monitorService.observeListingAsync(product, "update", drift);
        return product;
    }

    public void delete(String userId, String id) {
        Product product = get(id);
        if (!product.getSellerId().equals(userId)) {
            throw BizException.forbidden("只能删除自己发布的商品");
        }
        removeImages(id);
        productMapper.deleteById(id);
        favoriteMapper.delete(Wrappers.<Favorite>lambdaQuery().eq(Favorite::getProductId, id));
    }

    public void adminDelete(String userId, String id) {
        if (!isAdmin(userId)) {
            throw BizException.forbidden("仅运营账号可以删除商品");
        }
        removeImages(id);
        productMapper.deleteById(id);
        favoriteMapper.delete(Wrappers.<Favorite>lambdaQuery().eq(Favorite::getProductId, id));
    }

    public Product updateStatus(String userId, String id, String status) {
        if (!List.of("on", "off", "sold", "review").contains(status)) {
            throw BizException.badRequest("非法的商品状态");
        }
        Product product = get(id);
        boolean admin = isAdmin(userId);
        if (!admin && !product.getSellerId().equals(userId)) {
            throw BizException.forbidden("无权修改该商品状态");
        }
        if (!admin && "review".equals(product.getStatus())) {
            throw BizException.forbidden("商品正在审核中，请等待审核结果");
        }
        product.setStatus(status);
        productMapper.updateById(product);
        return product;
    }

    private boolean isAdmin(String userId) {
        if (userId == null) {
            return false;
        }
        User user = userMapper.selectById(userId);
        return user != null && "admin".equals(user.getRole());
    }

    public void recordView(String userId, String id) {
        Product product = productMapper.selectById(id);
        if (product == null) {
            return;
        }
        product.setViews((product.getViews() == null ? 0 : product.getViews()) + 1);
        productMapper.updateById(product);
        if (userId != null && !userId.equals(product.getSellerId())) {
            userEventService.recordDomain(userId, UserEventService.VIEW, "product", id, product.getTitle(), null);
            profileAgentService.notifyActivity(userId, UserEventService.VIEW);
        }
    }

    public List<Product> related(String id, int limit) {
        Product product = get(id);
        List<Product> related = productMapper.selectList(Wrappers.<Product>lambdaQuery()
                        .eq(Product::getCategory, product.getCategory())
                        .eq(Product::getStatus, "on")
                        .ne(Product::getId, id)
                        .orderByDesc(Product::getCreatedAt))
                .stream().limit(limit).toList();
        attachImages(related);
        return related;
    }

    public List<Product> favorites(String userId) {
        List<Favorite> favorites = favoriteMapper.selectList(
                Wrappers.<Favorite>lambdaQuery().eq(Favorite::getUserId, userId)
                        .orderByDesc(Favorite::getCreatedAt));
        List<Product> products = new ArrayList<>();
        for (Favorite favorite : favorites) {
            Product product = productMapper.selectById(favorite.getProductId());
            if (product != null) {
                products.add(product);
            }
        }
        attachImages(products);
        return products;
    }

    public Map<String, Object> toggleFavorite(String userId, String productId) {
        Product product = get(productId);
        Favorite existing = favoriteMapper.selectOne(Wrappers.<Favorite>lambdaQuery()
                .eq(Favorite::getUserId, userId)
                .eq(Favorite::getProductId, productId)
                .last("limit 1"));
        boolean favorited;
        if (existing != null) {
            favoriteMapper.deleteById(existing.getId());
            favorited = false;
        } else {
            Favorite favorite = new Favorite();
            favorite.setUserId(userId);
            favorite.setProductId(productId);
            favorite.setCreatedAt(LocalDateTime.now());
            favoriteMapper.insert(favorite);
            favorited = true;
        }
        String type = favorited ? UserEventService.FAVORITE : UserEventService.UNFAVORITE;
        userEventService.recordDomain(userId, type, "product", productId, product.getTitle(), null);
        profileAgentService.notifyActivity(userId, type);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("favorited", favorited);
        data.put("productId", productId);
        return data;
    }

    public void clearFavorites(String userId) {
        favoriteMapper.delete(Wrappers.<Favorite>lambdaQuery().eq(Favorite::getUserId, userId));
    }

    public List<String> favoriteIds(String userId) {
        return favoriteMapper.selectList(Wrappers.<Favorite>lambdaQuery().eq(Favorite::getUserId, userId))
                .stream().map(Favorite::getProductId).collect(Collectors.toList());
    }

    private void attachImages(Product product) {
        if (product == null) {
            return;
        }
        product.setImages(loadImages(List.of(product.getId())).getOrDefault(product.getId(), new ArrayList<>()));
    }

    private void attachImages(List<Product> products) {
        if (products == null || products.isEmpty()) {
            return;
        }
        List<String> ids = products.stream().map(Product::getId).toList();
        Map<String, List<ProductImage>> grouped = loadImages(ids);
        for (Product product : products) {
            product.setImages(grouped.getOrDefault(product.getId(), new ArrayList<>()));
        }
    }

    private Map<String, List<ProductImage>> loadImages(List<String> productIds) {
        if (productIds == null || productIds.isEmpty()) {
            return Map.of();
        }
        List<ProductImage> images = productImageMapper.selectList(Wrappers.<ProductImage>lambdaQuery()
                .in(ProductImage::getProductId, productIds)
                .orderByAsc(ProductImage::getProductId)
                .orderByAsc(ProductImage::getSortOrder));
        return images.stream().collect(Collectors.groupingBy(ProductImage::getProductId,
                LinkedHashMap::new, Collectors.toList()));
    }

    private void saveImages(String productId, List<ImageInput> inputs) {
        if (inputs == null) {
            return;
        }
        if (inputs.size() > 9) {
            throw BizException.badRequest("最多上传 9 张商品图片");
        }
        List<ProductImage> oldImages = productImageMapper.selectList(
                Wrappers.<ProductImage>lambdaQuery().eq(ProductImage::getProductId, productId));

        Set<String> keptKeys = new HashSet<>();
        Set<String> seenKeys = new HashSet<>();
        List<ProductImage> newImages = new ArrayList<>();
        int sort = 0;
        for (ImageInput input : inputs) {
            if (input == null || input.objectKey() == null || input.objectKey().isBlank()) {
                continue;
            }
            String key = input.objectKey().replace("\\", "/");
            if (!key.startsWith("product/")) {
                throw BizException.badRequest("商品图片路径不合法");
            }
            if (!seenKeys.add(key)) {
                continue;
            }
            if (!fileStorageService.exists(key)) {
                throw BizException.badRequest("商品图片已失效，请重新上传");
            }
            String thumbKey = input.thumbObjectKey() == null || input.thumbObjectKey().isBlank()
                    ? key : input.thumbObjectKey().replace("\\", "/");
            if (!thumbKey.startsWith("product/") || !fileStorageService.exists(thumbKey)) {
                thumbKey = key;
            }
            ProductImage image = new ProductImage();
            image.setProductId(productId);
            image.setObjectKey(key);
            image.setThumbObjectKey(thumbKey);
            image.setUrl(fileStorageService.urlFor(key));
            image.setThumbUrl(fileStorageService.urlFor(thumbKey));
            image.setWidth(input.width());
            image.setHeight(input.height());
            image.setSortOrder(sort++);
            image.setCreatedAt(LocalDateTime.now());
            newImages.add(image);
            keptKeys.add(key);
            keptKeys.add(thumbKey);
        }

        productImageMapper.delete(Wrappers.<ProductImage>lambdaQuery().eq(ProductImage::getProductId, productId));
        for (ProductImage image : newImages) {
            productImageMapper.insert(image);
        }

        Set<String> deleted = new HashSet<>();
        for (ProductImage old : oldImages) {
            for (String key : new String[]{old.getObjectKey(), old.getThumbObjectKey()}) {
                if (key != null && !key.isBlank() && !keptKeys.contains(key) && deleted.add(key)) {
                    fileStorageService.delete(key);
                }
            }
        }
    }

    private void removeImages(String productId) {
        List<ProductImage> images = productImageMapper.selectList(
                Wrappers.<ProductImage>lambdaQuery().eq(ProductImage::getProductId, productId));
        productImageMapper.delete(Wrappers.<ProductImage>lambdaQuery().eq(ProductImage::getProductId, productId));
        Set<String> deleted = new HashSet<>();
        for (ProductImage image : images) {
            for (String key : new String[]{image.getObjectKey(), image.getThumbObjectKey()}) {
                if (key != null && !key.isBlank() && deleted.add(key)) {
                    fileStorageService.delete(key);
                }
            }
        }
    }

    private List<PublishCheckRequest.ImageInfo> moderationImages(List<ImageInput> images) {
        if (images == null) {
            return List.of();
        }
        return images.stream()
                .filter(image -> image != null && image.objectKey() != null && !image.objectKey().isBlank())
                .map(image -> new PublishCheckRequest.ImageInfo(
                        fileStorageService.urlFor(image.objectKey()), image.width(), image.height(), null))
                .toList();
    }

    private void apply(Product product, ProductRequest request) {
        product.setTitle(request.title().trim());
        product.setDescription(request.desc().trim());
        product.setPrice(request.price());
        product.setOriginal(request.original() == null || request.original() <= 0 ? request.price() : request.original());
        product.setCategory(request.category());
        product.setItemCondition(request.condition());
        product.setCampus(request.campus());
        product.setTags(request.tags() == null ? List.of() : request.tags());
    }

    private void validate(ProductRequest request) {
        if (request.title() == null || request.title().isBlank()) {
            throw BizException.badRequest("请填写商品标题");
        }
        if (request.price() == null || request.price() <= 0) {
            throw BizException.badRequest("请填写合理的价格");
        }
        if (request.desc() == null || request.desc().isBlank()) {
            throw BizException.badRequest("请补充商品描述");
        }
    }

    private boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
