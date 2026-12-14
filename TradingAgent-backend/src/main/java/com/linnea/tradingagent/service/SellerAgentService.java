package com.linnea.tradingagent.service;

import org.springframework.stereotype.Service;

import com.linnea.tradingagent.entity.Product;

/**
 * 卖家侧议价 Agent：按卖家的底价策略回复买家 Agent。
 * 价格策略由代码保证，话术优先交给配置的大模型生成，失败时回退到模板。
 */
@Service
public class SellerAgentService {

    private static final double FLOOR_RATIO = 0.82;

    private final AiService aiService;

    public SellerAgentService(AiService aiService) {
        this.aiService = aiService;
    }

    public record SellerReply(boolean accepted, int price, String text) {
    }

    public int floorPrice(Product product) {
        int price = product.getPrice() == null ? 0 : product.getPrice();
        return Math.max(1, (int) Math.round(price * FLOOR_RATIO));
    }

    public SellerReply reply(Product product, int buyerOffer, int floor, int sellerQuote, int round) {
        String name = product.getTitle() == null ? "这件商品" : product.getTitle().split(" · ")[0];
        if (buyerOffer >= floor) {
            return new SellerReply(true, buyerOffer,
                    "可以，" + name + " 就按 ¥" + buyerOffer + "，校内面交，今天能定吗？");
        }
        int counter = Math.max(floor, Math.min(sellerQuote - 5, buyerOffer + 10));
        counter = Math.max(buyerOffer + 1, counter);
        String generated = aiService.sellerReply(product.getTitle(), counter, floor, round);
        String text = generated != null ? generated : (round <= 2
                ? "有点低了，" + name + " 最低 ¥" + counter + "，配件可以一起给你。"
                : "再让一步，¥" + counter + "，能今天面交就这个价。");
        return new SellerReply(false, counter, text);
    }
}
