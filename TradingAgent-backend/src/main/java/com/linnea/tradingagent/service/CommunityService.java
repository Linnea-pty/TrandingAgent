package com.linnea.tradingagent.service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.linnea.tradingagent.common.BizException;
import com.linnea.tradingagent.common.Ids;
import com.linnea.tradingagent.common.TimeLabels;
import com.linnea.tradingagent.config.AppProperties;
import com.linnea.tradingagent.dto.Finding;
import com.linnea.tradingagent.dto.PostCheckRequest;
import com.linnea.tradingagent.dto.PostCreateRequest;
import com.linnea.tradingagent.dto.PostMedia;
import com.linnea.tradingagent.dto.PublishCheckResult;
import com.linnea.tradingagent.dto.ReportCreateRequest;
import com.linnea.tradingagent.dto.WantedCreateRequest;
import com.linnea.tradingagent.entity.Banner;
import com.linnea.tradingagent.entity.Notice;
import com.linnea.tradingagent.entity.Post;
import com.linnea.tradingagent.entity.PostComment;
import com.linnea.tradingagent.entity.PostLike;
import com.linnea.tradingagent.entity.Report;
import com.linnea.tradingagent.entity.SiteSetting;
import com.linnea.tradingagent.entity.User;
import com.linnea.tradingagent.entity.Wanted;
import com.linnea.tradingagent.mapper.BannerMapper;
import com.linnea.tradingagent.mapper.NoticeMapper;
import com.linnea.tradingagent.mapper.PostCommentMapper;
import com.linnea.tradingagent.mapper.PostLikeMapper;
import com.linnea.tradingagent.mapper.PostMapper;
import com.linnea.tradingagent.mapper.ReportMapper;
import com.linnea.tradingagent.mapper.SiteSettingMapper;
import com.linnea.tradingagent.mapper.UserMapper;
import com.linnea.tradingagent.mapper.WantedMapper;

@Service
public class CommunityService {

    private final WantedMapper wantedMapper;
    private final PostMapper postMapper;
    private final ReportMapper reportMapper;
    private final BannerMapper bannerMapper;
    private final NoticeMapper noticeMapper;
    private final ModerationService moderationService;
    private final MonitorService monitorService;
    private final AppProperties properties;
    private final SiteSettingMapper siteSettingMapper;
    private final UserMapper userMapper;
    private final PostLikeMapper postLikeMapper;
    private final PostCommentMapper postCommentMapper;
    private final UserEventService userEventService;
    private final ProfileAgentService profileAgentService;

    public CommunityService(WantedMapper wantedMapper, PostMapper postMapper, ReportMapper reportMapper,
                            BannerMapper bannerMapper, NoticeMapper noticeMapper,
                            ModerationService moderationService, MonitorService monitorService,
                            AppProperties properties, SiteSettingMapper siteSettingMapper,
                            UserMapper userMapper, PostLikeMapper postLikeMapper,
                            PostCommentMapper postCommentMapper, UserEventService userEventService,
                            ProfileAgentService profileAgentService) {
        this.wantedMapper = wantedMapper;
        this.postMapper = postMapper;
        this.reportMapper = reportMapper;
        this.bannerMapper = bannerMapper;
        this.noticeMapper = noticeMapper;
        this.moderationService = moderationService;
        this.monitorService = monitorService;
        this.properties = properties;
        this.siteSettingMapper = siteSettingMapper;
        this.userMapper = userMapper;
        this.postLikeMapper = postLikeMapper;
        this.postCommentMapper = postCommentMapper;
        this.userEventService = userEventService;
        this.profileAgentService = profileAgentService;
    }

    /* ---------------------------------------------------------------- 求购 */

    public List<Wanted> wantedList() {
        return wantedMapper.selectList(Wrappers.<Wanted>lambdaQuery().orderByDesc(Wanted::getCreatedAt));
    }

    public Wanted createWanted(String userId, WantedCreateRequest request) {
        if (request.title() == null || request.title().isBlank()) {
            throw BizException.badRequest("请填写求购物品名称");
        }
        if (request.budget() == null || request.budget() <= 0) {
            throw BizException.badRequest("请填写一个期望价格");
        }
        if (request.desc() == null || request.desc().isBlank()) {
            throw BizException.badRequest("补充一点细节，更容易被回应");
        }
        Wanted wanted = new Wanted();
        wanted.setId(Ids.of("w"));
        wanted.setTitle(request.title().trim());
        wanted.setBudget(request.budget());
        wanted.setDescription(request.desc().trim());
        wanted.setUserId(userId);
        wanted.setCreatedAt(LocalDateTime.now());
        wanted.setCategory(request.category() == null || request.category().isBlank() ? "书籍" : request.category());
        wanted.setReplies(0);
        wanted.setStatus("招募中");
        wanted.setDeadline(request.deadline());
        wantedMapper.insert(wanted);
        userEventService.recordDomain(userId, UserEventService.WANTED, "wanted", wanted.getId(),
                wanted.getTitle(), wanted.getDescription());
        profileAgentService.notifyActivity(userId, UserEventService.WANTED);
        return wanted;
    }

    public Wanted wantedStatus(String id, String status, String userId) {
        Wanted wanted = wantedMapper.selectById(id);
        if (wanted == null) {
            throw BizException.notFound("求购不存在");
        }
        if (!List.of("招募中", "已完成").contains(status)) {
            throw BizException.badRequest("非法的求购状态");
        }
        ensureOwnerOrAdmin(wanted.getUserId(), userId);
        wanted.setStatus(status);
        wantedMapper.updateById(wanted);
        return wanted;
    }

    public void deleteWanted(String id, String userId) {
        Wanted wanted = wantedMapper.selectById(id);
        if (wanted == null) {
            return;
        }
        ensureOwnerOrAdmin(wanted.getUserId(), userId);
        wantedMapper.deleteById(id);
    }

    /** 求购只有发布者本人或运营账号可以修改 / 删除 */
    private void ensureOwnerOrAdmin(String ownerId, String userId) {
        if (ownerId != null && ownerId.equals(userId)) {
            return;
        }
        User user = userId == null ? null : userMapper.selectById(userId);
        if (user != null && "admin".equals(user.getRole())) {
            return;
        }
        throw BizException.forbidden("无权操作该求购");
    }

    /* ---------------------------------------------------------------- 广场 */

    public List<Post> postList() {
        return postMapper.selectList(Wrappers.<Post>lambdaQuery().orderByDesc(Post::getCreatedAt));
    }

    public Post createPost(String userId, PostCreateRequest request) {
        if (request.title() == null || request.title().isBlank()) {
            throw BizException.badRequest("给这条分享起个标题");
        }
        if (request.body() == null || request.body().isBlank()) {
            throw BizException.badRequest("内容还空着");
        }
        String title = request.title().trim();
        String body = request.body().trim();
        String topic = request.topic() == null || request.topic().isBlank() ? "交易心得" : request.topic();
        List<PostMedia> media = sanitizeMedia(request.media());

        // 审核 Agent 守门：同步校验文案与媒体，BLOCK 直接拦在发布之前
        PublishCheckResult check = moderationService.checkPost(new PostCheckRequest(title, body, topic, media));
        if ("block".equals(check.verdict())) {
            Finding block = check.findings().stream()
                    .filter(f -> "block".equals(f.getVerdict())).findFirst().orElse(null);
            String reason = block == null ? "内容未通过审核"
                    : block.getMessage() + (block.getFix() == null || block.getFix().isBlank() ? "" : " " + block.getFix());
            throw BizException.badRequest(reason);
        }

        Post post = new Post();
        post.setId(Ids.of("s"));
        post.setTitle(title);
        post.setBody(body);
        post.setUserId(userId);
        post.setCreatedAt(LocalDateTime.now());
        post.setLikes(0);
        post.setComments(0);
        post.setTopic(topic);
        post.setMedia(media);
        post.setMonitorStatus("normal");
        post.setMonitorNote("待监控 Agent 观察");
        postMapper.insert(post);
        // 监控 Agent 观察：先写入快速规则标签，再由异步线程做深度归因，不阻断发布、不发起对话
        monitorService.observePost(post);
        monitorService.observePostAsync(post);
        // 画像 Agent：发帖内容进入行为证据，异步增量重推理
        userEventService.recordDomain(userId, UserEventService.POST, "post", post.getId(), post.getTitle(),
                title + " " + body);
        profileAgentService.notifyActivity(userId, UserEventService.POST);
        return post;
    }

    private List<PostMedia> sanitizeMedia(List<PostMedia> input) {
        List<PostMedia> result = new ArrayList<>();
        if (input == null || input.isEmpty()) {
            return result;
        }
        String prefix = properties.getStorage().getPublicPrefix() + "/";
        for (PostMedia item : input) {
            if (item == null || !("image".equals(item.getType()) || "video".equals(item.getType()))) {
                throw BizException.badRequest("不支持的媒体类型");
            }
            if (item.getUrl() == null || !item.getUrl().startsWith(prefix)) {
                throw BizException.badRequest("媒体地址无效，请重新上传后再发布");
            }
            PostMedia media = new PostMedia();
            media.setType(item.getType());
            media.setUrl(item.getUrl());
            media.setThumbUrl(item.getThumbUrl() == null ? null : item.getThumbUrl());
            media.setWidth(item.getWidth());
            media.setHeight(item.getHeight());
            media.setDuration(item.getDuration());
            result.add(media);
        }
        return result;
    }

    /** 点赞按用户幂等：同一用户重复点赞不会重复计数，并作为画像行为证据落库 */
    public Post likePost(String userId, String id) {
        Post post = postMapper.selectById(id);
        if (post == null) {
            throw BizException.notFound("帖子不存在");
        }
        PostLike existing = postLikeMapper.selectOne(Wrappers.<PostLike>lambdaQuery()
                .eq(PostLike::getPostId, id)
                .eq(PostLike::getUserId, userId)
                .last("limit 1"));
        if (existing != null) {
            return post;
        }
        PostLike like = new PostLike();
        like.setPostId(id);
        like.setUserId(userId);
        like.setCreatedAt(LocalDateTime.now());
        postLikeMapper.insert(like);
        post.setLikes((post.getLikes() == null ? 0 : post.getLikes()) + 1);
        postMapper.updateById(post);
        userEventService.recordDomain(userId, UserEventService.LIKE, "post", id, post.getTitle(), null);
        profileAgentService.notifyActivity(userId, UserEventService.LIKE);
        return post;
    }

    public List<PostComment> comments(String postId) {
        if (postMapper.selectById(postId) == null) {
            throw BizException.notFound("帖子不存在");
        }
        return postCommentMapper.selectList(Wrappers.<PostComment>lambdaQuery()
                .eq(PostComment::getPostId, postId)
                .orderByAsc(PostComment::getCreatedAt));
    }

    public PostComment addComment(String userId, String postId, String body) {
        Post post = postMapper.selectById(postId);
        if (post == null) {
            throw BizException.notFound("帖子不存在");
        }
        if (body == null || body.isBlank()) {
            throw BizException.badRequest("评论内容不能为空");
        }
        String text = body.trim();
        if (text.length() > 300) {
            throw BizException.badRequest("评论最多 300 字");
        }
        PostComment comment = new PostComment();
        comment.setId(Ids.of("cm"));
        comment.setPostId(postId);
        comment.setUserId(userId);
        comment.setBody(text);
        comment.setCreatedAt(LocalDateTime.now());
        postCommentMapper.insert(comment);
        post.setComments((post.getComments() == null ? 0 : post.getComments()) + 1);
        postMapper.updateById(post);
        userEventService.recordDomain(userId, UserEventService.COMMENT, "post", postId, post.getTitle(), text);
        profileAgentService.notifyActivity(userId, UserEventService.COMMENT);
        return comment;
    }

    public void deleteComment(String userId, String postId, String commentId) {
        PostComment comment = postCommentMapper.selectById(commentId);
        if (comment == null || !comment.getPostId().equals(postId)) {
            throw BizException.notFound("评论不存在");
        }
        boolean owner = comment.getUserId().equals(userId);
        if (!owner) {
            User user = userId == null ? null : userMapper.selectById(userId);
            if (user == null || !"admin".equals(user.getRole())) {
                throw BizException.forbidden("只能删除自己的评论");
            }
        }
        postCommentMapper.deleteById(commentId);
        Post post = postMapper.selectById(postId);
        if (post != null) {
            int count = post.getComments() == null ? 0 : post.getComments();
            post.setComments(Math.max(0, count - 1));
            postMapper.updateById(post);
        }
    }

    /* ---------------------------------------------------------------- 举报 */

    public List<Report> reportList() {
        return reportMapper.selectList(Wrappers.<Report>lambdaQuery().orderByDesc(Report::getCreatedAt));
    }

    public Report createReport(String userId, ReportCreateRequest request) {
        if (request.reason() == null || request.reason().isBlank()) {
            throw BizException.badRequest("请选择举报原因");
        }
        Report report = new Report();
        report.setId(Ids.of("rp"));
        report.setType(request.type() == null || request.type().isBlank() ? "商品" : request.type());
        report.setTarget(request.target() == null ? "" : request.target());
        report.setReason(request.reason().trim());
        report.setReporterId(userId);
        report.setStatus("待处理");
        report.setCreatedAt(LocalDateTime.now());
        reportMapper.insert(report);
        return report;
    }

    public Report reportStatus(String id, String status) {
        Report report = reportMapper.selectById(id);
        if (report == null) {
            throw BizException.notFound("举报不存在");
        }
        if (!List.of("待处理", "已处理", "已驳回").contains(status)) {
            throw BizException.badRequest("非法的举报状态");
        }
        report.setStatus(status);
        reportMapper.updateById(report);
        return report;
    }

    /* ---------------------------------------------------------------- 轮播 */

    public List<Banner> bannerList() {
        return bannerMapper.selectList(Wrappers.<Banner>lambdaQuery().orderByAsc(Banner::getSortOrder));
    }

    public Banner saveBanner(Banner banner) {
        if (banner.getTitle() == null || banner.getTitle().isBlank()) {
            throw BizException.badRequest("轮播标题不能为空");
        }
        String imageUrl = banner.getImageUrl() == null || banner.getImageUrl().isBlank()
                ? null : banner.getImageUrl().trim();
        if (imageUrl != null) {
            String prefix = properties.getStorage().getPublicPrefix() + "/";
            if (!imageUrl.startsWith(prefix)) {
                throw BizException.badRequest("轮播图片地址无效，请重新上传");
            }
        }
        if (banner.getId() == null || banner.getId().isBlank()) {
            banner.setId(Ids.of("b"));
            if (banner.getSortOrder() == null) {
                banner.setSortOrder(bannerMapper.selectCount(null).intValue());
            }
            if (banner.getActive() == null) {
                banner.setActive(false);
            }
            banner.setImageUrl(imageUrl);
            bannerMapper.insert(banner);
        } else {
            Banner existing = bannerMapper.selectById(banner.getId());
            if (existing == null) {
                banner.setImageUrl(imageUrl);
                bannerMapper.insert(banner);
            } else {
                existing.setTitle(banner.getTitle());
                existing.setSub(banner.getSub());
                existing.setTone(banner.getTone());
                existing.setImageUrl(imageUrl);
                existing.setActive(banner.getActive());
                if (banner.getSortOrder() != null) {
                    existing.setSortOrder(banner.getSortOrder());
                }
                bannerMapper.updateById(existing);
                banner = existing;
            }
        }
        return banner;
    }

    public Banner toggleBanner(String id) {
        Banner banner = bannerMapper.selectById(id);
        if (banner == null) {
            throw BizException.notFound("轮播不存在");
        }
        banner.setActive(!Boolean.TRUE.equals(banner.getActive()));
        bannerMapper.updateById(banner);
        return banner;
    }

    public void deleteBanner(String id) {
        bannerMapper.deleteById(id);
    }

    /* ---------------------------------------------------------------- 公告 */

    public List<Notice> noticeList() {
        return noticeMapper.selectList(Wrappers.<Notice>lambdaQuery().orderByDesc(Notice::getCreatedAt));
    }

    public Notice addNotice(String text) {
        if (text == null || text.isBlank()) {
            throw BizException.badRequest("请输入公告内容");
        }
        Notice notice = new Notice();
        notice.setId(Ids.of("n"));
        notice.setText(text.trim());
        notice.setTime("刚刚发布");
        notice.setCreatedAt(LocalDateTime.now());
        noticeMapper.insert(notice);
        return notice;
    }

    public void deleteNotice(String id) {
        noticeMapper.deleteById(id);
    }

    public Map<String, Object> nowLabel() {
        return Map.of("time", TimeLabels.hhmm());
    }

    /* ---------------------------------------------------------------- 首页轮播 / 公告轮换设置 */

    private static final String KEY_BANNER_INTERVAL = "content.bannerInterval";
    private static final String KEY_NOTICE_INTERVAL = "content.noticeInterval";

    public Map<String, Object> contentSettings() {
        int banner = clamp(readIntSetting(KEY_BANNER_INTERVAL, 6), 2, 15);
        int notice = clamp(readIntSetting(KEY_NOTICE_INTERVAL, 36), 5, 60);
        Map<String, Object> data = new java.util.LinkedHashMap<>();
        data.put("bannerInterval", banner);
        data.put("noticeInterval", notice);
        return data;
    }

    public Map<String, Object> saveContentSettings(Map<String, Object> body) {
        if (body != null) {
            if (body.get("bannerInterval") instanceof Number number) {
                writeSetting(KEY_BANNER_INTERVAL, String.valueOf(clamp(number.intValue(), 2, 15)));
            }
            if (body.get("noticeInterval") instanceof Number number) {
                writeSetting(KEY_NOTICE_INTERVAL, String.valueOf(clamp(number.intValue(), 5, 60)));
            }
        }
        return contentSettings();
    }

    private int readIntSetting(String key, int fallback) {
        SiteSetting row = siteSettingMapper.selectById(key);
        if (row == null || row.getSettingValue() == null) {
            return fallback;
        }
        try {
            return Integer.parseInt(row.getSettingValue().trim());
        } catch (NumberFormatException ex) {
            return fallback;
        }
    }

    private void writeSetting(String key, String value) {
        SiteSetting existing = siteSettingMapper.selectById(key);
        if (existing == null) {
            SiteSetting row = new SiteSetting();
            row.setSettingKey(key);
            row.setSettingValue(value);
            siteSettingMapper.insert(row);
        } else {
            existing.setSettingValue(value);
            siteSettingMapper.updateById(existing);
        }
    }

    private int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }
}
