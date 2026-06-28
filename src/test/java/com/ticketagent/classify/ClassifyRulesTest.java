package com.ticketagent.classify;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ClassifyRulesTest {

    @Test
    void match_refund() {
        assertThat(ClassifyRules.match("退款多久到账")).isEqualTo("退款");
        assertThat(ClassifyRules.match("我要退钱")).isEqualTo("退款");
        assertThat(ClassifyRules.match("退货退款流程")).isEqualTo("退款");
    }

    @Test
    void match_logistics() {
        assertThat(ClassifyRules.match("快递一直没更新")).isEqualTo("物流");
        assertThat(ClassifyRules.match("物流配送到哪里了")).isEqualTo("物流");
        assertThat(ClassifyRules.match("发货了吗")).isEqualTo("物流");
        assertThat(ClassifyRules.match("运费怎么算")).isEqualTo("物流");
    }

    @Test
    void match_invoice() {
        assertThat(ClassifyRules.match("怎么开发票")).isEqualTo("发票");
        assertThat(ClassifyRules.match("增值税电子发票")).isEqualTo("发票");
        assertThat(ClassifyRules.match("普票和专票区别")).isEqualTo("发票");
    }

    @Test
    void match_warranty() {
        assertThat(ClassifyRules.match("保修期多久")).isEqualTo("保修");
        assertThat(ClassifyRules.match("维修期怎么算")).isEqualTo("保修");
        assertThat(ClassifyRules.match("换货流程")).isEqualTo("保修");
        assertThat(ClassifyRules.match("三包政策")).isEqualTo("保修");
    }

    @Test
    void match_noMatch_returnsNull() {
        assertThat(ClassifyRules.match("怎么修改密码")).isNull();
        assertThat(ClassifyRules.match("你好")).isNull();
    }

    @Test
    void match_nullOrBlank_returnsNull() {
        assertThat(ClassifyRules.match(null)).isNull();
        assertThat(ClassifyRules.match("")).isNull();
        assertThat(ClassifyRules.match("   ")).isNull();
    }

    @Test
    void match_priorityFirstRule() {
        // "退款" 包含在退款规则中，也包含在 "退货退款"
        // 应该先匹配到退款分类
        assertThat(ClassifyRules.match("退货退款")).isEqualTo("退款");
    }

    @Test
    void allCategories_returnsAll() {
        assertThat(ClassifyRules.allCategories()).containsExactly("退款", "物流", "发票", "保修");
    }
}
