package com.linnea.tradingagent.service;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import org.springframework.boot.CommandLineRunner;
import org.springframework.stereotype.Component;

import com.linnea.tradingagent.common.Ids;
import com.linnea.tradingagent.dto.Finding;
import com.linnea.tradingagent.dto.HealthItem;
import com.linnea.tradingagent.dto.PickupStep;
import com.linnea.tradingagent.dto.Requirement;
import com.linnea.tradingagent.dto.TaskEvent;
import com.linnea.tradingagent.dto.TimelineStep;
import com.linnea.tradingagent.entity.AgentLane;
import com.linnea.tradingagent.entity.AgentLaneMessage;
import com.linnea.tradingagent.entity.AgentTask;
import com.linnea.tradingagent.entity.Banner;
import com.linnea.tradingagent.entity.Conversation;
import com.linnea.tradingagent.entity.Favorite;
import com.linnea.tradingagent.entity.MessageEntity;
import com.linnea.tradingagent.entity.Notice;
import com.linnea.tradingagent.entity.Order;
import com.linnea.tradingagent.entity.Post;
import com.linnea.tradingagent.entity.PostComment;
import com.linnea.tradingagent.entity.PostLike;
import com.linnea.tradingagent.entity.Product;
import com.linnea.tradingagent.entity.Report;
import com.linnea.tradingagent.entity.Review;
import com.linnea.tradingagent.entity.User;
import com.linnea.tradingagent.entity.UserEvent;
import com.linnea.tradingagent.entity.Wanted;
import com.linnea.tradingagent.mapper.AgentLaneMapper;
import com.linnea.tradingagent.mapper.AgentLaneMessageMapper;
import com.linnea.tradingagent.mapper.AgentTaskMapper;
import com.linnea.tradingagent.mapper.BannerMapper;
import com.linnea.tradingagent.mapper.ConversationMapper;
import com.linnea.tradingagent.mapper.FavoriteMapper;
import com.linnea.tradingagent.mapper.MessageMapper;
import com.linnea.tradingagent.mapper.NoticeMapper;
import com.linnea.tradingagent.mapper.OrderMapper;
import com.linnea.tradingagent.mapper.PostCommentMapper;
import com.linnea.tradingagent.mapper.PostLikeMapper;
import com.linnea.tradingagent.mapper.PostMapper;
import com.linnea.tradingagent.mapper.ProductMapper;
import com.linnea.tradingagent.mapper.ReportMapper;
import com.linnea.tradingagent.mapper.ReviewMapper;
import com.linnea.tradingagent.mapper.UserEventMapper;
import com.linnea.tradingagent.mapper.UserMapper;
import com.linnea.tradingagent.mapper.WantedMapper;

/**
 * 演示数据种子：
 * 1 个审核员（管理员） + 5 个普通账号（2 买家 / 2 卖家 / 1 普通用户） + 500 条商品。
 */
@Component
public class SeedDataService implements CommandLineRunner {

    private static final int PRODUCT_TOTAL = 500;

    private final UserMapper userMapper;
    private final ProductMapper productMapper;
    private final OrderMapper orderMapper;
    private final WantedMapper wantedMapper;
    private final PostMapper postMapper;
    private final ConversationMapper conversationMapper;
    private final MessageMapper messageMapper;
    private final ReviewMapper reviewMapper;
    private final ReportMapper reportMapper;
    private final BannerMapper bannerMapper;
    private final NoticeMapper noticeMapper;
    private final FavoriteMapper favoriteMapper;
    private final AgentTaskMapper taskMapper;
    private final AgentLaneMapper laneMapper;
    private final AgentLaneMessageMapper laneMessageMapper;
    private final PostCommentMapper postCommentMapper;
    private final PostLikeMapper postLikeMapper;
    private final UserEventMapper userEventMapper;

    public SeedDataService(UserMapper userMapper, ProductMapper productMapper, OrderMapper orderMapper,
                           WantedMapper wantedMapper, PostMapper postMapper,
                           ConversationMapper conversationMapper, MessageMapper messageMapper,
                           ReviewMapper reviewMapper, ReportMapper reportMapper,
                           BannerMapper bannerMapper, NoticeMapper noticeMapper,
                           FavoriteMapper favoriteMapper, AgentTaskMapper taskMapper,
                           AgentLaneMapper laneMapper, AgentLaneMessageMapper laneMessageMapper,
                           PostCommentMapper postCommentMapper, PostLikeMapper postLikeMapper,
                           UserEventMapper userEventMapper) {
        this.userMapper = userMapper;
        this.productMapper = productMapper;
        this.orderMapper = orderMapper;
        this.wantedMapper = wantedMapper;
        this.postMapper = postMapper;
        this.conversationMapper = conversationMapper;
        this.messageMapper = messageMapper;
        this.reviewMapper = reviewMapper;
        this.reportMapper = reportMapper;
        this.bannerMapper = bannerMapper;
        this.noticeMapper = noticeMapper;
        this.favoriteMapper = favoriteMapper;
        this.taskMapper = taskMapper;
        this.laneMapper = laneMapper;
        this.laneMessageMapper = laneMessageMapper;
        this.postCommentMapper = postCommentMapper;
        this.postLikeMapper = postLikeMapper;
        this.userEventMapper = userEventMapper;
    }

    @Override
    public void run(String... args) {
        if (userMapper.selectCount(null) == 0) {
            seedUsers();
        }
        if (productMapper.selectCount(null) == 0) {
            seedProducts();
        }
        if (orderMapper.selectCount(null) == 0) {
            seedOrders();
        }
        if (wantedMapper.selectCount(null) == 0) {
            seedWanted();
        }
        if (postMapper.selectCount(null) == 0) {
            seedPosts();
        }
        if (conversationMapper.selectCount(null) == 0) {
            seedConversations();
        }
        if (reviewMapper.selectCount(null) == 0) {
            seedReviews();
        }
        if (reportMapper.selectCount(null) == 0) {
            seedReports();
        }
        if (bannerMapper.selectCount(null) == 0) {
            seedBanners();
        }
        if (noticeMapper.selectCount(null) == 0) {
            seedNotices();
        }
        if (favoriteMapper.selectCount(null) == 0) {
            seedFavorites();
        }
        if (postCommentMapper.selectCount(null) == 0) {
            seedPostComments();
        }
        if (postLikeMapper.selectCount(null) == 0) {
            seedPostLikes();
        }
        if (userEventMapper.selectCount(null) == 0) {
            seedUserEvents();
        }
        if (taskMapper.selectCount(null) == 0) {
            seedAgentTasks();
        }
    }

    /* ---------------------------------------------------------------- 账号 */

    private void seedUsers() {
        // 审核员 / 管理员：账号 admin，登录后直接进入后台仪表盘
        userMapper.insert(user("admin", "审核员", "平台运营", "运营", 99, true, "#0B63F6",
                "负责广场与商品审核，守护校园交易安全。", "2024.09", 0, "5.0",
                "admin", "13900000000", "admin"));

        // 2 个买家
        userMapper.insert(user("u0", "林知夏", "计算机学院", "2023 级", 96, true, "#00A6B8",
                "把闲置交给下一位同学，比放在柜子里更有意义。", "2023.09", 0, "4.9",
                "2023123456", "13867210043", "buyer"));
        userMapper.insert(user("u1", "陈砚", "建筑学院", "2022 级", 98, true, "#6D5CFF",
                "毕业清仓，价格好商量，只在东校区面交。", "2022.09", 0, "5.0",
                "2022010101", "13800000001", "buyer"));

        // 2 个卖家
        userMapper.insert(user("u2", "苏晚", "设计学院", "2022 级", 95, true, "#0FA3B1",
                "东西都保养得很好，认真描述每一处细节。", "2022.09", 42, "4.9",
                "2024010202", "13800000002", "seller"));
        userMapper.insert(user("u3", "周叙", "机械学院", "2022 级", 92, true, "#0B93B3",
                "毕业清仓，宿舍里的好东西都低价出。", "2022.09", 28, "4.7",
                "2022010303", "13800000003", "seller"));

        // 1 个普通用户
        userMapper.insert(user("u4", "许照", "数学学院", "2022 级", 88, true, "#4C6B8A",
                "常年蹲守跳蚤市场，反诈志愿者。", "2022.09", 3, "4.5",
                "2022010707", "13800000007", "user"));
    }

    /* ---------------------------------------------------------------- 商品：500 条 */

    private void seedProducts() {
        // 前 21 条为招牌演示商品（p16-p18 显示器、p19-p21 键盘，供小谦议价与审核演示）
        productMapper.insert(product("p1", "iPad Air 5 · 64G 深空灰",
                "大二买的，一直贴膜带壳，主要用来记笔记。屏幕无划痕，电池健康 91%，边框有一处很小的磕碰（第三张图）。含原装充电器和一支平替笔，盒子还在。东校区图书馆南门面交，可当场验机。",
                2680, 4399, "数码", "九成新", "东校区", "u2", 3, List.of("含充电器", "可验机", "送平替笔"), 248, 32, "on", 1));
        productMapper.insert(product("p2", "《西方哲学史》张志伟 · 笔记齐全",
                "上学期选修课用书，重点都用铅笔画了线，可以擦掉。附一份手写的章节提纲，考前复习很好用。书脊没有断裂，封面有一点点折角。",
                32, 68, "书籍", "九成新", "西校区", "u2", 1, List.of("含笔记", "可小刀"), 96, 14, "on", 2));
        productMapper.insert(product("p3", "捷安特 ATX 山地车 · 刚保养",
                "骑了两年，上周刚在西门车行换过刹车皮和链条，变速顺畅。车锁和尾灯一起送。车架有两道划痕，不影响骑行。南苑宿舍楼下自提。",
                620, 1298, "运动", "七成新", "南苑", "u3", 2, List.of("含车锁", "刚保养", "自提"), 312, 41, "on", 3));
        productMapper.insert(product("p4", "小米小冰箱 45L · 宿舍神器",
                "毕业带不走，制冷正常，声音很轻。内胆擦干净了，附一个制冰盒。需要自己搬，东校区 6 号楼三楼，有电梯。",
                180, 399, "生活", "九成新", "东校区", "u2", 1, List.of("制冷正常", "自提", "有电梯"), 187, 26, "on", 4));
        productMapper.insert(product("p5", "雅马哈 F310 民谣吉他 · 41 寸",
                "大一社团招新时买的，弹了不到一年就吃灰了。琴颈没有变形，音准很好，换过一次弦。送琴包、变调夹和三本谱子。西校区艺术楼附近面交。",
                480, 899, "乐器", "几乎全新", "西校区", "u2", 2, List.of("送琴包", "送谱子", "可试弹"), 205, 38, "on", 5));
        productMapper.insert(product("p6", "考研英语一 真题 + 手写笔记",
                "今年刚上岸，真题刷了两遍，答案册完整。笔记按题型整理，阅读的生词都标了。打包出，不单卖。图书馆一楼自取。",
                45, 156, "书籍", "九成新", "图书馆", "u2", 2, List.of("上岸笔记", "打包出"), 421, 57, "on", 6));
        productMapper.insert(product("p7", "戴尔 U2422H 24 寸显示器",
                "接笔记本写代码用的，IPS 屏，色彩很准。有一个 USB-C 口可以反向充电。底座和电源线齐全，无坏点。南苑自提，可现场点亮测试。",
                520, 1099, "数码", "九成新", "南苑", "u3", 3, List.of("无坏点", "USB-C", "可测试"), 168, 21, "on", 7));
        productMapper.insert(product("p8", "冬季加厚棉被 1.5m",
                "去年冬天买的，宿舍有空调就没怎么用。已经晒过并套了干净被套，无污渍无破损。太重了不想寄，东校区自提。",
                60, 189, "生活", "七成新", "东校区", "u3", 3, List.of("已清洗", "自提"), 74, 8, "on", 8));
        productMapper.insert(product("p9", "双翘滑板 · 99 新",
                "买来想学，摔了一次就放弃了。板面几乎没磨损，轮子很新。送护膝和一副新手手套。南苑操场可以约着试滑。",
                150, 320, "运动", "几乎全新", "南苑", "u3", 4, List.of("送护具", "可试滑"), 143, 19, "on", 9));
        productMapper.insert(product("p10", "化妆刷 12 支套装 · 全新未拆",
                "双十一凑单买的，收到发现重复了，全新未拆封。刷毛很软，带一个收纳包。西校区菜鸟驿站旁边面交。",
                55, 129, "美妆", "全新", "西校区", "u2", 4, List.of("全新未拆", "带收纳包"), 88, 12, "on", 10));
        productMapper.insert(product("p11", "双人露营帐篷 + 防潮垫",
                "去年社团露营用的，搭过三次，没有破洞，拉链顺滑。防潮垫一起出。收起来大概 3 公斤，东校区自提。",
                210, 458, "户外", "九成新", "东校区", "u3", 5, List.of("含防潮垫", "无破损"), 132, 17, "on", 11));
        productMapper.insert(product("p12", "护眼台灯 · 三档调光",
                "自己用了半年的台灯，三档色温，晚上写代码不刺眼。功能一切正常，就是底座有点使用痕迹。西校区 3 号楼自提。",
                40, 129, "生活", "九成新", "西校区", "u3", 6, List.of("三档调光", "可小刀"), 61, 6, "on", 12));
        productMapper.insert(product("p13", "机械键盘 87 键 · 红轴",
                "换了更小的键盘，这把闲置了。红轴手感偏软，适合宿舍用，键帽没有打油。附一根编织数据线和拔键器。",
                260, 429, "数码", "九成新", "东校区", "u3", 7, List.of("红轴", "含配件", "可试按"), 118, 15, "on", 13));
        productMapper.insert(product("p14", "威尔胜网球拍 · 碳素",
                "社团换新拍之后一直闲置。拍框没有磕碰，握把胶刚换过。送两个训练球。南苑网球场面交，可以打两拍再决定。",
                190, 359, "运动", "七成新", "南苑", "u3", 8, List.of("新握把胶", "送球"), 77, 9, "on", 14));
        productMapper.insert(product("p15", "折叠自行车 20 寸 · 已售出",
                "毕业出清的第一件，已经交给学妹了。留个记录，感谢谦价。",
                320, 799, "运动", "七成新", "东校区", "u2", 21, List.of("已售出"), 356, 44, "sold", 15));
        productMapper.insert(product("p16", "AOC 27 寸 2K 显示器 · 升降支架",
                "大二买的，写代码和看片都够用。IPS 屏无坏点，背板有一道浅划痕。支架可升降旋转，原装电源和 DP 线都在。毕业出，东校区自提，可当面试机。",
                880, 1299, "数码", "九成新", "东校区", "u2", 3, List.of("含原装线", "可试机", "升降支架"), 421, 52, "on", 16));
        productMapper.insert(product("p17", "小米 27 寸 4K 显示器 · 含原装线",
                "买来修图用的，色彩很准，用了一年多。无坏点无漏光，包装盒还在。希望面交，西校区图书馆门口，可以带笔记本过来试。",
                960, 1499, "数码", "几乎全新", "西校区", "u3", 5, List.of("4K", "含包装", "可试机"), 288, 33, "on", 17));
        productMapper.insert(product("p18", "HKC 27 寸曲面显示器 · 144Hz",
                "打游戏用的，144Hz 很跟手。屏幕有一处很小的亮点，纯色下才看得出来，不影响使用。南苑宿舍自提，送一根 HDMI 线。",
                920, 1399, "数码", "九成新", "南苑", "u2", 6, List.of("144Hz", "曲面", "送线"), 196, 21, "on", 18));
        productMapper.insert(product("p19", "Keychron K2 蓝牙机械键盘 · 茶轴",
                "办公室用了一段时间，茶轴手感还在，蓝牙连接稳定。键帽没有打油，附原装数据线和说明书。东校区面交，可试打。",
                280, 458, "数码", "九成新", "东校区", "u3", 4, List.of("蓝牙", "茶轴", "可试打"), 233, 29, "on", 19));
        productMapper.insert(product("p20", "狼蛛 87 键机械键盘 · 青轴",
                "大一入的坑，青轴声音很脆。灯效正常，键位全好，缺两个备用键帽。西校区面交，价格可以再聊一点。",
                210, 329, "数码", "九成新", "西校区", "u2", 7, List.of("青轴", "87 键", "可小刀"), 142, 17, "on", 20));
        productMapper.insert(product("p21", "87 键机械键盘 · 无品牌",
                "朋友送的，用不上。想买的同学直接加微信聊，走私下转账可以再便宜二十。",
                150, 260, "数码", "七成新", "南苑", "u2", 9, List.of("低价"), 88, 6, "on", 21));

        // 其余 479 条（p22-p500）按品类模板批量生成，覆盖 8 个品类
        String[] categories = {"数码", "书籍", "生活", "运动", "乐器", "美妆", "户外", "服饰"};
        String[][] items = {
                {"蓝牙耳机", "充电宝", "机械键盘", "便携显示器", "平板支架", "无线鼠标", "数据线套装"},
                {"《高等数学》教材", "《线性代数》习题册", "考研英语真题", "四六级资料", "专业课笔记", "课外读物", "计算机基础教材"},
                {"桌面收纳盒", "保温杯", "小风扇", "护眼台灯", "置物架", "镜子", "床帘"},
                {"羽毛球拍", "瑜伽垫", "跳绳", "哑铃", "篮球", "运动水壶", "护腕"},
                {"民谣吉他", "尤克里里", "电子琴", "口琴", "谱架", "节拍器", "小提琴"},
                {"口红小样", "眉笔", "面膜", "化妆包", "护手霜", "粉底液", "香水小样"},
                {"露营灯", "折叠椅", "登山杖", "野餐垫", "双肩包", "晴雨伞", "便携水壶"},
                {"卫衣", "牛仔裤", "帆布鞋", "棒球帽", "冬季外套", "围巾", "衬衫"}
        };
        String[][] categoryTags = {
                {"含配件", "可验机", "个人闲置"},
                {"含笔记", "无缺页", "可小刀"},
                {"已清洗", "宿舍神器", "自提"},
                {"九成新", "送护具", "可试用"},
                {"可试弹", "保养好", "送配件"},
                {"全新未拆", "正品", "小样"},
                {"轻便", "户外装备", "八成新"},
                {"九成新", "百搭", "已清洗"}
        };
        String[] brands = {"小米", "华为", "联想", "罗技", "索尼", "漫步者", "得力", "无印良品",
                "迪卡侬", "李宁", "安踏", "雅马哈", "卡西欧", "晨光", "优衣库", "回力"};
        String[] descriptors = {"九成新自用", "几乎全新", "毕业出清", "宿舍闲置", "可小刀", "含配件", "仅拆封", "手慢无"};
        String[] campuses = {"东校区", "西校区", "南苑", "图书馆"};
        String[] conditions = {"几乎全新", "九成新", "七成新", "全新"};
        String[] descPool = {
                "自己用了不久，功能一切正常，平时很爱惜，校内可以当面验货。",
                "毕业整理出来的闲置，成色如实描述，支持东校区图书馆门口面交。",
                "买来用得不多，配件基本齐全，介意成色的同学可以先看实物再决定。",
                "放在宿舍一直没怎么用，清洁干净后出给需要的同学，支持自提。"
        };
        int[] basePrice = {420, 35, 90, 160, 320, 60, 180, 110};

        for (int i = 22; i <= PRODUCT_TOTAL; i++) {
            int c = (i - 22) % categories.length;
            int k = (i - 22) / categories.length;
            String item = items[c][k % items[c].length];
            String brand = brands[k % brands.length];
            String descriptor = descriptors[(k / items[c].length + c) % descriptors.length];
            String title = brand + " " + item + " · " + descriptor;
            String desc = descPool[(k + c) % descPool.length];
            int price = Math.max(5, basePrice[c] + (k * 37 + c * 13) % 280);
            int original = price + 40 + (k * 17) % 260;
            String condition = conditions[(k + c) % conditions.length];
            String campus = campuses[(k * 3 + c) % campuses.length];
            String sellerId = k % 2 == 0 ? "u2" : "u3";
            String status = "on";
            if (i % 23 == 0) {
                status = "sold";
            } else if (i % 37 == 0) {
                status = "off";
            } else if (i % 41 == 0) {
                status = "review";
            }
            List<String> tags = List.of(categoryTags[c][k % 3], categoryTags[c][(k + 1) % 3], categoryTags[c][(k + 2) % 3]);
            productMapper.insert(product("p" + i, title, desc, price, original, categories[c], condition,
                    campus, sellerId, k % 45, tags, 20 + (k * 97) % 800, (k * 31) % 120, status, i));
        }
    }

    /* ---------------------------------------------------------------- 订单 */

    private void seedOrders() {
        orderMapper.insert(order("o1", "p1", "u0", "u2", 2680, "交易中", 1, "校内面交",
                "东校区 · 图书馆南门", "周三下午四点后都有空，麻烦带一下原装充电器。", false,
                List.of(step("买家下单", "10-20 14:22", true), step("卖家确认", "10-20 15:03", true),
                        step("约定面交", "10-21 16:00", false), step("交易完成", "待完成", false))));
        orderMapper.insert(order("o2", "p5", "u0", "u2", 480, "待确认", 0, "校内面交",
                "西校区 · 艺术楼前", "想先试弹一下，可以约明天下午吗？", false,
                List.of(step("买家下单", "10-21 09:12", true), step("卖家确认", "等待卖家确认", false),
                        step("约定面交", "待约定", false), step("交易完成", "待完成", false))));
        orderMapper.insert(order("o3", "p12", "u0", "u3", 40, "已完成", 9, "校内面交",
                "西校区 · 3 号宿舍楼", "晚上七点来拿就好。", false,
                List.of(step("买家下单", "10-11 18:40", true), step("卖家确认", "10-11 19:02", true),
                        step("约定面交", "10-12 19:10", true), step("交易完成", "10-12 19:26", true))));
        orderMapper.insert(order("o4", "p13", "u1", "u3", 260, "待确认", 0, "自提",
                "东校区 · 6 号楼 302", "今晚方便吗？想先按一下手感。", false,
                List.of(step("买家下单", "10-21 11:35", true), step("卖家确认", "等待卖家确认", false),
                        step("约定面交", "待约定", false), step("交易完成", "待完成", false))));
        orderMapper.insert(order("o5", "p8", "u0", "u3", 60, "已取消", 5, "自提",
                "东校区 · 9 号楼", "临时有事，改天再约。", false,
                List.of(step("买家下单", "10-16 10:11", true), step("买家取消", "10-16 12:30", true),
                        step("约定面交", "已取消", false), step("交易完成", "已取消", false))));
        orderMapper.insert(order("o6", "p15", "u1", "u2", 320, "已完成", 18, "校内面交",
                "东校区 · 一食堂门口", "车锁钥匙一共两把，都给你。", true,
                List.of(step("买家下单", "10-03 09:20", true), step("卖家确认", "10-03 09:41", true),
                        step("约定面交", "10-03 17:00", true), step("交易完成", "10-03 17:18", true))));
    }

    /* ---------------------------------------------------------------- 求购 */

    private void seedWanted() {
        wantedMapper.insert(wanted("w1", "求购《线性代数》同济七版 + 习题册", 25,
                "下周开课急用，有笔记也没关系，只要不缺页。东校区可以上门取。", "u1", 0, "书籍", 3, "招募中"));
        wantedMapper.insert(wanted("w2", "求购 27 寸显示器，小瑕疵可接受", 400,
                "宿舍组双屏，边框有划痕无所谓，不能有坏点。可自提，南苑附近优先。", "u0", 1, "数码", 2, "招募中"));
        wantedMapper.insert(wanted("w3", "求购 宿舍用加湿器", 50,
                "静音一点的，容量不用太大。最好带原装电源。", "u4", 1, "生活", 1, "招募中"));
        wantedMapper.insert(wanted("w4", "求购 二手吉他 41 寸，预算 350", 350,
                "零基础想学，琴颈别变形就行，有琴包更好。可以先看照片。", "u1", 2, "乐器", 4, "招募中"));
        wantedMapper.insert(wanted("w5", "求购 24 寸行李箱，毕业搬家用", 120,
                "万向轮要好推，拉杆别晃。用一次就还回去也行。", "u4", 3, "生活", 0, "招募中"));
        wantedMapper.insert(wanted("w6", "求购 考研政治全套资料", 60,
                "要今年的版本，笔记多反而更好。可以接受分批给。", "u0", 4, "书籍", 2, "招募中"));
    }

    /* ---------------------------------------------------------------- 广场 */

    private void seedPosts() {
        postMapper.insert(post("s1", "跳蚤市场防骗三条，请新生务必看完",
                "第一，不见面不转账，任何“先付定金锁货”的都别信；第二，不扫陌生二维码，尤其是让你“验证学生身份”的；第三，贵重物品一定当面验机、验码、验发票。上周有位同学差点被骗走 800，幸好约在图书馆门口。",
                "u4", 0, 128, 24, "防骗指南"));
        postMapper.insert(post("s2", "毕业季甩卖复盘：6 箱书卖了 340 块",
                "打包成“考研包 / 专业课包 / 闲书盲盒”三种，比一本本卖快太多。定价按原价三折，标注“可小刀”，最后基本都在面交时抹了零。最意外的是《电路》被三个学弟同时问。",
                "u1", 1, 96, 18, "交易心得"));
        postMapper.insert(post("s3", "第一次摆摊，被学弟用一杯奶茶换走了一本书",
                "在操场边的旧书市集蹲了一下午。本来标价 15，学弟说没带现金，问能不能用奶茶换。我说行，然后我们聊了半小时卡尔维诺。这大概就是校园跳蚤市场的意义。",
                "u2", 2, 214, 37, "闲置吐槽"));
        postMapper.insert(post("s4", "求推荐：学校附近修自行车的店",
                "后轮有点偏摆，西门那家说要换整个轮组。有没有同学知道靠谱一点的？南苑过去不要太远。",
                "u0", 2, 12, 9, "互助问答"));
        postMapper.insert(post("s5", "宿舍收纳好物清单（全是二手，真香）",
                "床下抽屉 25、折叠置物架 18、挂墙网格 9 块，加起来还没一杯手冲贵。关键是毕业的时候可以原价再卖出去，循环起来了。",
                "u3", 3, 87, 15, "交易心得"));
    }

    /* ---------------------------------------------------------------- 会话 */

    private void seedConversations() {
        conversationMapper.insert(conversation("c1", "u2", "p1", 2, "10:24", 0));
        message("c1", "peer", "同学你好，iPad 还在的，配件都齐。", "10:12", null);
        message("c1", "me", "屏幕和电池怎么样？可以约今天下午看吗？", "10:16", null);
        message("c1", "peer", "屏幕无划痕，电池 91%。今天四点后我在图书馆南门。", "10:20", null);
        message("c1", "peer", null, "10:21", "p1");
        message("c1", "peer", "就是这台，可以先看看实物再决定。", "10:24", null);

        conversationMapper.insert(conversation("c2", "u3", "p16", 0, "昨天", 1));
        message("c2", "me", "显示器还在吗？想约时间看一下屏幕。", "昨天 18:20", null);
        message("c2", "peer", "在的，原装线和底座都齐，明天下午可以带笔记本过来试。", "昨天 18:36", null);
        message("c2", "me", "可以，我四点下课过去。", "昨天 18:40", null);
    }

    /* ---------------------------------------------------------------- 评价 / 举报 */

    private void seedReviews() {
        reviewMapper.insert(review("r1", "u0", "u3", "o3", 5,
                "台灯很好用，还多送了一个灯泡。宿舍楼下等的，全程五分钟。",
                List.of("物超所值", "爽快"), 9));
        reviewMapper.insert(review("r2", "u1", "u2", "o6", 5,
                "车况和描述一致，还特意把链条上了油。人很守时，面交体验很好。",
                List.of("描述相符", "守时", "沟通顺畅"), 17));
    }

    private void seedReports() {
        reportMapper.insert(report("rp1", "商品", "「AirPods Pro 2 · 全新」", "疑似高仿，价格明显低于市场价", "u4", "待处理", 0));
        reportMapper.insert(report("rp2", "用户", "用户「速出小号」", "引导站外交易，要求先付定金", "u2", "待处理", 1));
        reportMapper.insert(report("rp3", "求购", "「求购 考试答案」", "内容违规", "u1", "已处理", 3));
        reportMapper.insert(report("rp4", "评价", "评价 #r-1024", "含有辱骂性语言", "u0", "待处理", 2));
    }

    /* ---------------------------------------------------------------- 轮播 / 公告 / 收藏 */

    private void seedBanners() {
        bannerMapper.insert(banner("b1", "毕业季 · 让闲置继续上课",
                "6 月至 7 月，毕业生物品专区开放，成交免服务费。", "teal", true, 0));
        bannerMapper.insert(banner("b2", "校园面交 · 安全交易指南",
                "只在公共区域见面，贵重物品当面验货，拒绝任何站外转账。", "azure", true, 1));
        bannerMapper.insert(banner("b3", "旧书漂流计划 第 4 期",
                "把读完的书放回漂流架，换取一张咖啡券。", "cyan", false, 2));
    }

    private void seedNotices() {
        noticeMapper.insert(notice("n1", "校园交易提醒：所有交易请在站内完成，任何要求提前转账的行为都可能是诈骗。", "今天 09:00", 0));
        noticeMapper.insert(notice("n2", "东校区图书馆南门新增「谦价面交点」，配有监控与休息座椅。", "昨天 18:30", 1));
        noticeMapper.insert(notice("n3", "旧书漂流计划第 4 期开始招募志愿者，可计入志愿时长。", "10-19 12:00", 2));
    }

    private void seedFavorites() {
        for (String productId : List.of("p16", "p17", "p20", "p1")) {
            Favorite favorite = new Favorite();
            favorite.setUserId("u0");
            favorite.setProductId(productId);
            favorite.setCreatedAt(LocalDateTime.now());
            favoriteMapper.insert(favorite);
        }
    }

    /* ---------------------------------------------------------------- 广场评论 / 点赞 / 画像行为证据 */

    private void seedPostComments() {
        LocalDateTime now = LocalDateTime.now();
        comment("s1", "u0", "已转发给室友，第一条真的太重要了。", now.minusDays(2).minusHours(3));
        comment("s1", "u1", "图书馆门口面交过一次，确实安心。", now.minusDays(1).minusHours(5));
        comment("s2", "u2", "打包成盲盒这个思路学到了。", now.minusDays(3).minusHours(1));
        comment("s2", "u4", "《电路》当年也是我的噩梦哈哈。", now.minusDays(2).minusHours(7));
        comment("s3", "u0", "一杯奶茶换一本书，这很校园。", now.minusDays(4).minusHours(2));
        comment("s4", "u3", "西门那家偏贵，可以去南苑后街的老陈车行看看。", now.minusDays(2));
        comment("s4", "u2", "我上次也是后轮偏摆，调一下辐条就行。", now.minusDays(1).minusHours(2));
        comment("s5", "u0", "床下抽屉 +1，毕业还能原价出。", now.minusDays(3).minusHours(4));
        comment("s5", "u3", "收纳清单里还差一个床帘。", now.minusDays(2).minusHours(5));
    }

    private void comment(String postId, String userId, String body, LocalDateTime at) {
        Post post = postMapper.selectById(postId);
        if (post == null) {
            return;
        }
        PostComment comment = new PostComment();
        comment.setId(Ids.of("cm"));
        comment.setPostId(postId);
        comment.setUserId(userId);
        comment.setBody(body);
        comment.setCreatedAt(at);
        postCommentMapper.insert(comment);
        post.setComments((post.getComments() == null ? 0 : post.getComments()) + 1);
        postMapper.updateById(post);
    }

    private void seedPostLikes() {
        LocalDateTime now = LocalDateTime.now();
        postLike("s1", "u0", now.minusDays(1).minusHours(3));
        postLike("s1", "u2", now.minusDays(2).minusHours(4));
        postLike("s2", "u0", now.minusDays(2).minusHours(2));
        postLike("s2", "u1", now.minusDays(3).minusHours(6));
        postLike("s2", "u4", now.minusDays(2).minusHours(8));
        postLike("s3", "u1", now.minusDays(3).minusHours(2));
        postLike("s3", "u2", now.minusDays(4));
        postLike("s5", "u0", now.minusDays(3).minusHours(5));
        postLike("s5", "u3", now.minusDays(2).minusHours(9));
        postLike("s5", "u4", now.minusDays(2).minusHours(6));
    }

    private void postLike(String postId, String userId, LocalDateTime at) {
        Post post = postMapper.selectById(postId);
        if (post == null) {
            return;
        }
        PostLike like = new PostLike();
        like.setPostId(postId);
        like.setUserId(userId);
        like.setCreatedAt(at);
        postLikeMapper.insert(like);
        post.setLikes((post.getLikes() == null ? 0 : post.getLikes()) + 1);
        postMapper.updateById(post);
    }

    /**
     * 画像 Agent 演示行为证据：默认账号 u0 林知夏形成「考研备考 + 桌面数码升级」的自洽行为链
     * （与已有收藏 p16/p17/p20/p1、求购 w2/w6、发帖 s4、成交 p12 相互印证），
     * 其他账号也有轻量行为，方便后台查看不同画像。
     */
    private void seedUserEvents() {
        LocalDateTime now = LocalDateTime.now();

        // u0 林知夏：浏览 27 寸显示器与机械键盘、搜考研资料、关注修车帖
        search("u0", "27寸显示器", now.minusDays(4));
        search("u0", "27寸显示器", now.minusDays(2));
        search("u0", "机械键盘", now.minusDays(2).minusHours(5));
        search("u0", "考研政治 资料", now.minusDays(3).minusHours(4));
        search("u0", "护眼台灯", now.minusDays(9));
        view("u0", "p16", now.minusDays(5), 0);
        view("u0", "p17", now.minusDays(5).minusHours(2), 0);
        view("u0", "p16", now.minusDays(3), 68000);
        view("u0", "p18", now.minusDays(3).minusHours(1), 0);
        view("u0", "p16", now.minusDays(1).minusHours(6), 0);
        view("u0", "p13", now.minusDays(6), 0);
        view("u0", "p19", now.minusDays(2), 45000);
        view("u0", "p20", now.minusDays(2).minusHours(1), 0);
        view("u0", "p19", now.minusDays(1), 0);
        view("u0", "p6", now.minusDays(4), 52000);
        view("u0", "p6", now.minusDays(1).minusHours(2), 0);
        view("u0", "p12", now.minusDays(10), 0);
        view("u0", "p5", now.minusDays(3).minusHours(3), 0);
        view("u0", "p1", now.minusDays(6).minusHours(4), 0);
        postLikeEvent("u0", "s1", now.minusDays(1).minusHours(3));
        postLikeEvent("u0", "s2", now.minusDays(2).minusHours(2));
        postLikeEvent("u0", "s5", now.minusDays(3).minusHours(5));
        productEvent("u0", UserEventService.REC_CLICK, "p19", 0, null, now.minusDays(1).minusHours(4));

        // u1 陈砚：收吉他 + 收机械键盘 + 求购线性代数教材
        search("u1", "二手吉他", now.minusDays(5));
        search("u1", "线性代数 教材", now.minusDays(3));
        search("u1", "机械键盘", now.minusDays(2));
        view("u1", "p5", now.minusDays(6), 40000);
        view("u1", "p5", now.minusDays(3).minusHours(2), 0);
        view("u1", "p13", now.minusDays(4), 0);
        view("u1", "p19", now.minusDays(2), 30000);
        view("u1", "p6", now.minusDays(3), 0);
        view("u1", "p14", now.minusDays(6).minusHours(5), 0);
        postLikeEvent("u1", "s2", now.minusDays(3).minusHours(6));
        postLikeEvent("u1", "s3", now.minusDays(3).minusHours(2));

        // u4 许照：宿舍生活用品 + 求购加湿器/行李箱
        search("u4", "加湿器", now.minusDays(3));
        search("u4", "行李箱", now.minusDays(2));
        search("u4", "宿舍 收纳", now.minusDays(4));
        view("u4", "p4", now.minusDays(4), 0);
        view("u4", "p8", now.minusDays(3).minusHours(5), 0);
        view("u4", "p12", now.minusDays(2), 35000);
        view("u4", "p3", now.minusDays(5), 0);
        view("u4", "p6", now.minusDays(2).minusHours(3), 0);
        postLikeEvent("u4", "s2", now.minusDays(2).minusHours(8));
        postLikeEvent("u4", "s5", now.minusDays(2).minusHours(6));

        // u2 苏晚（卖家）：关注数码与宿舍收纳
        search("u2", "桌面收纳", now.minusDays(4));
        view("u2", "p16", now.minusDays(3), 0);
        view("u2", "p1", now.minusDays(5), 0);
        postLikeEvent("u2", "s1", now.minusDays(2).minusHours(4));
        postLikeEvent("u2", "s3", now.minusDays(4));

        // u3 周叙（卖家）：关注显示器与键盘
        search("u3", "显示器", now.minusDays(3));
        view("u3", "p7", now.minusDays(3), 0);
        view("u3", "p13", now.minusDays(2), 0);
        postLikeEvent("u3", "s5", now.minusDays(2).minusHours(9));
    }

    private void search(String userId, String keyword, LocalDateTime at) {
        UserEvent event = new UserEvent();
        event.setUserId(userId);
        event.setEventType(UserEventService.SEARCH);
        event.setTargetType("keyword");
        event.setTargetId("");
        event.setTargetTitle("");
        event.setContent(keyword);
        event.setDwellMs(0);
        event.setCreatedAt(at);
        userEventMapper.insert(event);
    }

    private void view(String userId, String productId, LocalDateTime at, int dwellMs) {
        productEvent(userId, UserEventService.VIEW, productId, 0, null, at);
        if (dwellMs > 0) {
            productEvent(userId, UserEventService.DWELL, productId, dwellMs, null, at);
        }
    }

    private void productEvent(String userId, String type, String productId, int dwellMs, String content, LocalDateTime at) {
        Product product = productMapper.selectById(productId);
        UserEvent event = new UserEvent();
        event.setUserId(userId);
        event.setEventType(type);
        event.setTargetType("product");
        event.setTargetId(productId);
        event.setTargetTitle(product == null ? "" : product.getTitle());
        event.setContent(content);
        event.setDwellMs(dwellMs);
        event.setCreatedAt(at);
        userEventMapper.insert(event);
    }

    private void postLikeEvent(String userId, String postId, LocalDateTime at) {
        Post post = postMapper.selectById(postId);
        UserEvent event = new UserEvent();
        event.setUserId(userId);
        event.setEventType(UserEventService.LIKE);
        event.setTargetType("post");
        event.setTargetId(postId);
        event.setTargetTitle(post == null ? "" : post.getTitle());
        event.setDwellMs(0);
        event.setCreatedAt(at);
        userEventMapper.insert(event);
    }

    /* ---------------------------------------------------------------- Agent 示例任务 */

    private void seedAgentTasks() {
        AgentTask taskA = task("task-8f2a",
                "帮我在学校收一台 27 寸显示器，预算 900 以内，这周就要，能当面验机最好",
                "27 寸显示器 · 预算 900", "negotiating", 900, "本周五前", "数码", 65, 72, null);
        taskA.setNeeds(List.of(
                need("item", "物品", "27 寸显示器", "user", 0.98),
                need("budget", "预算", "≤ ¥900", "user", 0.99),
                need("time", "时间", "本周五前到手", "user", 0.9),
                need("condition", "成色", "九成新以上，可接受轻微划痕", "inferred", 0.72),
                need("trade", "交易", "东校区面交 · 当场验机", "inferred", 0.66)));
        taskA.setHealth(List.of(
                health("u3", "该卖家响应偏慢", "warn"),
                health("u2", "历史成交 42 单 · 信用 95", "ok")));
        taskA.setPickup(List.of(
                pickup("k1", "东校区图书馆一层大厅", "公共区域，有插座可现场验机", 6, "now"),
                pickup("k2", "验机 10 分钟", "纯色测坏点 · 检查背板划痕 · 确认 DP 线", 10, "todo"),
                pickup("k3", "当面确认收货", "平台内确认，保留议价记录", 2, "todo")));
        taskA.setEvents(List.of(
                event("e1", "18:02", "一句话识别 5 项需求，无需追加提问", "info"),
                event("e2", "18:03", "召回 8 个候选，审核 Agent 过滤 2 个", "info"),
                event("e3", "18:04", "排序去重后选择 3 路并行议价", "info"),
                event("e5", "18:26", "A 路降至 ¥835，低于预算 ¥65，等待你确认", "ok")));
        taskMapper.insert(taskA);
        lane(taskA.getId(), "lane-a", "p16", "u2", "running", 880, 830, 835, 5, 8,
                List.of("历史成交 42 单", "响应 2 分钟"), 0);
        laneMsg(taskA.getId(), "lane-a", "a1", "agent",
                "同学你好，我在帮同学收 27 寸 2K 显示器。屏幕无坏点、可以当面验机的话，800 能出吗？",
                800, "18:04", "pass", "未超预算、未承诺站外交易", 0);
        laneMsg(taskA.getId(), "lane-a", "a2", "seller", "800 有点低，860 吧，原装 DP 线也一起给你。",
                860, "18:06", null, null, 1);
        laneMsg(taskA.getId(), "lane-a", "a3", "agent",
                "预算 900 要留出验机时间，830 我现在就能定，今晚图书馆一层见。",
                830, "18:09", "pass", "让步幅度处于健康区间", 2);
        laneMsg(taskA.getId(), "lane-a", "a4", "seller", "835 吧，凑个整，七点半以后我都在。",
                835, "18:12", null, null, 3);

        lane(taskA.getId(), "lane-b", "p17", "u3", "running", 960, 840, 900, 3, 8,
                List.of("该卖家响应偏慢", "商品挂售 5 天"), 1);
        laneMsg(taskA.getId(), "lane-b", "b1", "agent",
                "看到你的 27 寸 4K，色彩很准。900 可以出吗？今天就能面交。", 900, "18:04", "pass", "未超预算", 0);
        laneMsg(taskA.getId(), "lane-b", "b2", "seller", "900 太低啦，几乎全新，包装盒都还在，950 吧。",
                950, "18:19", null, null, 1);
        laneMsg(taskA.getId(), "lane-b", "b3", "agent",
                "理解成色好。我加到 900，包装我可以一起带走，省得你占地方。", 900, "18:21", "pass",
                "响应超 6 分钟，监控 Agent 已记录", 2);

        lane(taskA.getId(), "lane-c", "p18", "u2", "running", 920, 850, 860, 4, 8,
                List.of("屏幕亮点已披露"), 2);
        laneMsg(taskA.getId(), "lane-c", "c1", "agent",
                "曲面 144Hz 那台，屏幕亮点我看到了，可以接受。850 能出吗？", 850, "18:04", "pass",
                "已读取商品瑕疵描述，未夸大成色", 0);
        laneMsg(taskA.getId(), "lane-c", "c2", "seller", "880，送一根 HDMI 线。", 880, "18:08", null, null, 1);
        laneMsg(taskA.getId(), "lane-c", "c3", "agent", "860，今天下午南苑宿舍楼下自提。", 860, "18:10",
                null, null, 2);
        laneMsg(taskA.getId(), "lane-c", "c4", "seller", "行，860 吧，我下午三点后都在。", 860, "18:12",
                "pass", "价格 ≤ 预算，地点为校内公共区域", 3);

        AgentTask taskB = task("task-71bd",
                "收一把 87 键机械键盘，预算 260，青轴茶轴都行，宿舍自提也可以",
                "87 键机械键盘 · 预算 260", "awaiting", 260, "本周内", "数码", 62, 92, "lane-a");
        taskB.setNeeds(List.of(
                need("item", "物品", "87 键机械键盘", "user", 0.97),
                need("budget", "预算", "≤ ¥260", "user", 0.99),
                need("switch", "轴体", "青轴 / 茶轴均可", "user", 0.93),
                need("condition", "成色", "功能完好，键帽允许轻微使用痕迹", "inferred", 0.7),
                need("trade", "交易", "校内自提优先", "user", 0.85)));
        taskB.setHealth(List.of(
                health("u2", "卖家近 30 天成交 6 单", "ok"),
                health("u3", "该商品支持试打", "ok")));
        taskB.setPickup(List.of(
                pickup("m1", "西校区南门快递点旁", "公共区域，晚上有路灯", 5, "now"),
                pickup("m2", "试打 3 分钟", "逐个键位 · 蓝牙/有线各连一次", 3, "todo"),
                pickup("m3", "当面付款 198", "平台内确认，保留议价记录作为凭证", 1, "todo")));
        taskB.setEvents(List.of(
                event("e6", "17:09", "一句话识别 4 项需求，自动补全成色与交易方式", "info"),
                event("e7", "17:10", "召回 6 个候选，审核 Agent 拦截 1 个（站外交易风险）", "warn"),
                event("e8", "17:12", "C 路卖家要求微信转账，审核 Agent 拦截并终止该路", "warn"),
                event("e9", "17:17", "A 路以 ¥198 成交，B 路降级为备选，等待你确认", "ok")));
        taskB.setModeration(List.of(new Finding("md1", "block", "chat", "R-204 站外交易",
                "p21 · 卖家 u2", "卖家要求加微信并私下转账，已终止该路议价并保留证据。",
                "改回平台内下单，或选择备选卖家。")));
        taskMapper.insert(taskB);
        lane(taskB.getId(), "lane-a", "p20", "u2", "won", 210, 200, 198, 6, 8,
                List.of("价格低于同款均价", "响应 3 分钟"), 0);
        laneMsg(taskB.getId(), "lane-a", "d1", "agent", "你好，青轴 87 键那把，键位全好的话 185 可以出吗？",
                185, "17:11", "pass", "未超预算", 0);
        laneMsg(taskB.getId(), "lane-a", "d2", "seller", "185 太低了，缺两个键帽，200 吧。", 200, "17:13",
                null, null, 1);
        laneMsg(taskB.getId(), "lane-a", "d3", "agent", "200 可以，我自提，今晚八点西校区门口。", 200, "17:15",
                "pass", "价格 ≤ 预算，交易地点为校内", 2);
        laneMsg(taskB.getId(), "lane-a", "d4", "seller", "行，顺便把备用轴也给你，198 吧，好算账。", 198, "17:16",
                null, null, 3);

        lane(taskB.getId(), "lane-b", "p19", "u3", "backup", 280, 220, 255, 4, 8,
                List.of("可试打"), 1);
        laneMsg(taskB.getId(), "lane-b", "f1", "agent", "Keychron K2 茶轴，230 能出吗？可以今天试打。",
                230, "17:11", "pass", "未超预算", 0);
        laneMsg(taskB.getId(), "lane-b", "f2", "seller", "茶轴手感很好，最低 255，附原装线。", 255, "17:18",
                null, null, 1);

        lane(taskB.getId(), "lane-c", "p21", "u2", "blocked", 150, 130, 150, 2, 8,
                List.of("图片信息不足"), 2);
        laneMsg(taskB.getId(), "lane-c", "g1", "agent", "无品牌那把，键位正常的话 130 可以吗？", 130, "17:11",
                "pass", "价格低于预算", 0);
        laneMsg(taskB.getId(), "lane-c", "g2", "seller",
                "加我微信吧，走私下转账再便宜 20，平台抽成太麻烦。", 150, "17:12", "block",
                "聊天合规拦截：引导站外交易，本路议价已终止", 1);
    }

    /* ---------------------------------------------------------------- helpers */

    private User user(String id, String name, String college, String grade, int credit, boolean verified,
                      String color, String bio, String joined, int sold, String rating,
                      String account, String phone, String role) {
        User user = new User();
        user.setId(id);
        user.setAccount(account);
        user.setPhone(phone);
        user.setEmail(id + "@stu.edu.cn");
        user.setPassword("123456");
        user.setName(name);
        user.setCollege(college);
        user.setGrade(grade);
        user.setCredit(credit);
        user.setVerified(verified);
        user.setColor(color);
        user.setBio(bio);
        user.setJoined(joined);
        user.setSold(sold);
        user.setRating(new BigDecimal(rating));
        user.setBanned(false);
        user.setRole(role);
        user.setCreatedAt(LocalDateTime.now());
        return user;
    }

    private Product product(String id, String title, String desc, int price, int original, String category,
                            String condition, String campus, String sellerId, int daysAgo, List<String> tags,
                            int views, int likes, String status, int seed) {
        Product product = new Product();
        product.setId(id);
        product.setTitle(title);
        product.setDescription(desc);
        product.setPrice(price);
        product.setOriginal(original);
        product.setCategory(category);
        product.setItemCondition(condition);
        product.setCampus(campus);
        product.setSellerId(sellerId);
        product.setCreatedAt(LocalDateTime.now().minusDays(daysAgo));
        product.setTags(tags);
        product.setViews(views);
        product.setLikes(likes);
        product.setStatus(status);
        product.setSeed(seed);
        return product;
    }

    private Order order(String id, String productId, String buyerId, String sellerId, int price, String status,
                        int daysAgo, String method, String location, String note, boolean reviewed,
                        List<TimelineStep> timeline) {
        Order order = new Order();
        order.setId(id);
        order.setProductId(productId);
        order.setBuyerId(buyerId);
        order.setSellerId(sellerId);
        order.setPrice(price);
        order.setStatus(status);
        order.setCreatedAt(LocalDateTime.now().minusDays(daysAgo));
        order.setMethod(method);
        order.setLocation(location);
        order.setNote(note);
        order.setReviewed(reviewed);
        order.setDisputed(false);
        order.setTimeline(timeline);
        return order;
    }

    private TimelineStep step(String label, String time, boolean done) {
        return new TimelineStep(label, time, done);
    }

    private Wanted wanted(String id, String title, int budget, String desc, String userId, int daysAgo,
                          String category, int replies, String status) {
        Wanted wanted = new Wanted();
        wanted.setId(id);
        wanted.setTitle(title);
        wanted.setBudget(budget);
        wanted.setDescription(desc);
        wanted.setUserId(userId);
        wanted.setCreatedAt(LocalDateTime.now().minusDays(daysAgo));
        wanted.setCategory(category);
        wanted.setReplies(replies);
        wanted.setStatus(status);
        return wanted;
    }

    private Post post(String id, String title, String body, String userId, int daysAgo,
                      int likes, int comments, String topic) {
        Post post = new Post();
        post.setId(id);
        post.setTitle(title);
        post.setBody(body);
        post.setUserId(userId);
        post.setCreatedAt(LocalDateTime.now().minusDays(daysAgo));
        post.setLikes(likes);
        post.setComments(comments);
        post.setTopic(topic);
        post.setMedia(new ArrayList<>());
        post.setMonitorStatus("normal");
        post.setMonitorNote("内容与媒体均正常，持续观察中");
        return post;
    }

    private Conversation conversation(String id, String peerId, String productId, int unread,
                                      String time, int daysAgo) {
        Conversation conversation = new Conversation();
        conversation.setId(id);
        conversation.setOwnerId("u0");
        conversation.setPeerId(peerId);
        conversation.setProductId(productId);
        conversation.setUnread(unread);
        conversation.setTime(time);
        conversation.setCreatedAt(LocalDateTime.now().minusDays(daysAgo));
        conversation.setUpdatedAt(LocalDateTime.now().minusDays(daysAgo));
        return conversation;
    }

    private void message(String conversationId, String sender, String text, String time, String cardProductId) {
        MessageEntity message = new MessageEntity();
        message.setConversationId(conversationId);
        message.setSender(sender);
        message.setText(text);
        message.setTime(time);
        message.setCardProductId(cardProductId);
        message.setImage(false);
        message.setCreatedAt(LocalDateTime.now());
        messageMapper.insert(message);
    }

    private Review review(String id, String fromId, String toId, String orderId, int rating,
                          String text, List<String> tags, int daysAgo) {
        Review review = new Review();
        review.setId(id);
        review.setFromId(fromId);
        review.setToId(toId);
        review.setOrderId(orderId);
        review.setRating(rating);
        review.setText(text);
        review.setTags(tags);
        review.setCreatedAt(LocalDateTime.now().minusDays(daysAgo));
        return review;
    }

    private Report report(String id, String type, String target, String reason, String reporterId,
                          String status, int daysAgo) {
        Report report = new Report();
        report.setId(id);
        report.setType(type);
        report.setTarget(target);
        report.setReason(reason);
        report.setReporterId(reporterId);
        report.setStatus(status);
        report.setCreatedAt(LocalDateTime.now().minusDays(daysAgo));
        return report;
    }

    private Banner banner(String id, String title, String sub, String tone, boolean on, int sort) {
        Banner banner = new Banner();
        banner.setId(id);
        banner.setTitle(title);
        banner.setSub(sub);
        banner.setTone(tone);
        banner.setActive(on);
        banner.setSortOrder(sort);
        return banner;
    }

    private Notice notice(String id, String text, String time, int daysAgo) {
        Notice notice = new Notice();
        notice.setId(id);
        notice.setText(text);
        notice.setTime(time);
        notice.setCreatedAt(LocalDateTime.now().minusDays(daysAgo));
        return notice;
    }

    private AgentTask task(String id, String rawInput, String title, String status, int budget,
                           String deadline, String category, int savings, int progress, String recommendedLaneId) {
        AgentTask task = new AgentTask();
        task.setId(id);
        task.setUserId("u0");
        task.setRawInput(rawInput);
        task.setTitle(title);
        task.setCreatedAt(LocalDateTime.now().minusMinutes(30));
        task.setUpdatedAt(LocalDateTime.now());
        task.setStatus(status);
        task.setBudget(budget);
        task.setDeadline(deadline);
        task.setCategory(category);
        task.setSavings(savings);
        task.setProgress(progress);
        task.setRecommendedLaneId(recommendedLaneId == null ? null : laneId(id, recommendedLaneId));
        task.setSuggestWanted(false);
        task.setPickup(new ArrayList<>());
        task.setHealth(new ArrayList<>());
        task.setEvents(new ArrayList<>());
        task.setModeration(new ArrayList<>());
        task.setNeeds(new ArrayList<>());
        task.setQuestions(new ArrayList<>());
        return task;
    }

    private Requirement need(String key, String label, String value, String source, double confidence) {
        return new Requirement(key, label, value, source, confidence);
    }

    private HealthItem health(String sellerId, String label, String tone) {
        return new HealthItem(sellerId, label, tone);
    }

    private PickupStep pickup(String id, String label, String detail, int minutes, String state) {
        return new PickupStep(id, label, detail, minutes, state);
    }

    private TaskEvent event(String id, String at, String text, String kind) {
        return new TaskEvent(id, at, text, kind);
    }

    private String laneId(String taskId, String lane) {
        return taskId.replace("task-", "") + "-" + lane;
    }

    private void lane(String taskId, String id, String productId, String sellerId, String status,
                      int startPrice, int target, int price, int rounds, int maxRounds,
                      List<String> health, int sort) {
        AgentLane lane = new AgentLane();
        lane.setId(laneId(taskId, id));
        lane.setTaskId(taskId);
        lane.setProductId(productId);
        lane.setSellerId(sellerId);
        lane.setStatus(status);
        lane.setStartPrice(startPrice);
        lane.setTarget(target);
        lane.setPrice(price);
        lane.setRounds(rounds);
        lane.setMaxRounds(maxRounds);
        lane.setHealth(health);
        lane.setSortOrder(sort);
        laneMapper.insert(lane);
    }

    private void laneMsg(String taskId, String laneId, String id, String sender, String text, int price,
                         String at, String verdict, String checkNote, int sort) {
        AgentLaneMessage message = new AgentLaneMessage();
        message.setId(id);
        message.setTaskId(taskId);
        message.setLaneId(laneId(taskId, laneId));
        message.setSender(sender);
        message.setText(text);
        message.setPrice(price);
        message.setAt(at);
        message.setVerdict(verdict);
        message.setCheckNote(checkNote);
        message.setSortOrder(sort);
        laneMessageMapper.insert(message);
    }
}
