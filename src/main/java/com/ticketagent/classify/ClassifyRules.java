package com.ticketagent.classify;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 分类规则表 — 关键词到分类的映射。
 * 匹配规则：按顺序遍历，第一个命中即返回。
 */
public final class ClassifyRules {

    private ClassifyRules() {}

    private static final LinkedHashMap<List<String>, String> RULES = new LinkedHashMap<>();

    static {
        RULES.put(List.of("退款", "退钱", "退货退款", "只退款"), "退款");
        RULES.put(List.of("物流", "快递", "配送", "发货", "运费", "包裹", "签收", "到货"), "物流");
        RULES.put(List.of("发票", "开票", "增值税", "普票", "专票", "电子发票"), "发票");
        RULES.put(List.of("保修", "维修", "换货", "质保", "售后", "三包", "维修期"), "保修");
    }

    /**
     * 基于关键词规则匹配分类。
     *
     * @param question 用户问题
     * @return 分类标签，未匹配返回 null
     */
    public static String match(String question) {
        if (question == null || question.isBlank()) {
            return null;
        }
        for (Map.Entry<List<String>, String> entry : RULES.entrySet()) {
            for (String keyword : entry.getKey()) {
                if (question.contains(keyword)) {
                    return entry.getValue();
                }
            }
        }
        return null;
    }

    /**
     * 获取所有分类标签。
     */
    public static List<String> allCategories() {
        return RULES.values().stream().distinct().toList();
    }
}
