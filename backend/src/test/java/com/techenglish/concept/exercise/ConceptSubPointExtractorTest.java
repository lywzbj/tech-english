package com.techenglish.concept.exercise;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class ConceptSubPointExtractorTest {

    @Test
    void extractsLectureSectionsAndSkipsBoilerplate() {
        String lecture = """
                # 名词

                ## 学习目标
                - 目标

                ## 一、先给名词分个类
                正文

                ## 二、可数名词与不可数名词
                ### 1. 可数名词的用法
                正文

                ## 三、名词的复数
                正文

                ## 四、名词所有格
                正文

                ## 五、常见错误清单
                正文

                ## 六、一页速查
                正文

                ## 七、自测
                正文
                """;

        assertThat(ConceptSubPointExtractor.fromLecture(lecture, "名词"))
                .containsExactly("先给名词分个类", "可数名词与不可数名词", "名词的复数", "名词所有格");
    }

    @Test
    void fallsBackToTheNodeNameWhenNoHeadingsExist() {
        assertThat(ConceptSubPointExtractor.fromLecture("# 只有一级标题\n正文", "虚拟语气全解"))
                .containsExactly("虚拟语气全解");
        assertThat(ConceptSubPointExtractor.fromLecture(null, " "))
                .containsExactly("整体理解");
    }

    @Test
    void toleratesNumberingAndQuotesWhenMatchingModelOutput() {
        List<String> allowed = List.of("可数名词与不可数名词", "名词的复数", "名词所有格");

        assertThat(ConceptSubPointExtractor.match("四、名词所有格", allowed)).isEqualTo("名词所有格");
        assertThat(ConceptSubPointExtractor.match("「名词所有格」", allowed)).isEqualTo("名词所有格");
        assertThat(ConceptSubPointExtractor.match("名词所有格（'s/of）", allowed)).isEqualTo("名词所有格");
        assertThat(ConceptSubPointExtractor.match("动词时态", allowed)).isNull();
        assertThat(ConceptSubPointExtractor.match(null, allowed)).isNull();
    }

    @Test
    void stripsCommonHeadingNumberingStyles() {
        assertThat(ConceptSubPointExtractor.cleanLabel("一、名词所有格")).isEqualTo("名词所有格");
        assertThat(ConceptSubPointExtractor.cleanLabel("1. 可数名词")).isEqualTo("可数名词");
        assertThat(ConceptSubPointExtractor.cleanLabel("（2）不可数名词")).isEqualTo("不可数名词");
        assertThat(ConceptSubPointExtractor.cleanLabel("## 三、名词的复数 ##")).isEqualTo("## 三、名词的复数 ##");
        assertThat(ConceptSubPointExtractor.cleanLabel("**名词所有格**")).isEqualTo("名词所有格");
    }
}
