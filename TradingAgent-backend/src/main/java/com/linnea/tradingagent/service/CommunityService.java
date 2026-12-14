package com.linnea.tradingagent.service;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.linnea.tradingagent.common.BizException;
import com.linnea.tradingagent.common.Ids;
import com.linnea.tradingagent.common.TimeLabels;
import com.linnea.tradingagent.dto.PostCreateRequest;
import com.linnea.tradingagent.dto.ReportCreateRequest;
import com.linnea.tradingagent.dto.WantedCreateRequest;
import com.linnea.tradingagent.entity.Banner;
import com.linnea.tradingagent.entity.Notice;
import com.linnea.tradingagent.entity.Post;
import com.linnea.tradingagent.entity.Report;
import com.linnea.tradingagent.entity.Wanted;
import com.linnea.tradingagent.mapper.BannerMapper;
import com.linnea.tradingagent.mapper.NoticeMapper;
import com.linnea.tradingagent.mapper.PostMapper;
import com.linnea.tradingagent.mapper.ReportMapper;
import com.linnea.tradingagent.mapper.WantedMapper;

@Service
public class CommunityService {

    private final WantedMapper wantedMapper;
    private final PostMapper postMapper;
    private final ReportMapper reportMapper;
    private final BannerMapper bannerMapper;
    private final NoticeMapper noticeMapper;

    public CommunityService(WantedMapper wantedMapper, PostMapper postMapper, ReportMapper reportMapper,
                            BannerMapper bannerMapper, NoticeMapper noticeMapper) {
        this.wantedMapper = wantedMapper;
        this.postMapper = postMapper;
        this.reportMapper = reportMapper;
        this.bannerMapper = bannerMapper;
        this.noticeMapper = noticeMapper;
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
        return wanted;
    }

    public Wanted wantedStatus(String id, String status) {
        Wanted wanted = wantedMapper.selectById(id);
        if (wanted == null) {
            throw BizException.notFound("求购不存在");
        }
        if (!List.of("招募中", "已完成").contains(status)) {
            throw BizException.badRequest("非法的求购状态");
        }
        wanted.setStatus(status);
        wantedMapper.updateById(wanted);
        return wanted;
    }

    public void deleteWanted(String id) {
        wantedMapper.deleteById(id);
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
        Post post = new Post();
        post.setId(Ids.of("s"));
        post.setTitle(request.title().trim());
        post.setBody(request.body().trim());
        post.setUserId(userId);
        post.setCreatedAt(LocalDateTime.now());
        post.setLikes(0);
        post.setComments(0);
        post.setTopic(request.topic() == null || request.topic().isBlank() ? "交易心得" : request.topic());
        postMapper.insert(post);
        return post;
    }

    public Post likePost(String id) {
        Post post = postMapper.selectById(id);
        if (post == null) {
            throw BizException.notFound("帖子不存在");
        }
        post.setLikes((post.getLikes() == null ? 0 : post.getLikes()) + 1);
        postMapper.updateById(post);
        return post;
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
        if (banner.getId() == null || banner.getId().isBlank()) {
            banner.setId(Ids.of("b"));
            if (banner.getSortOrder() == null) {
                banner.setSortOrder(bannerMapper.selectCount(null).intValue());
            }
            if (banner.getActive() == null) {
                banner.setActive(false);
            }
            bannerMapper.insert(banner);
        } else {
            Banner existing = bannerMapper.selectById(banner.getId());
            if (existing == null) {
                bannerMapper.insert(banner);
            } else {
                existing.setTitle(banner.getTitle());
                existing.setSub(banner.getSub());
                existing.setTone(banner.getTone());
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
}
