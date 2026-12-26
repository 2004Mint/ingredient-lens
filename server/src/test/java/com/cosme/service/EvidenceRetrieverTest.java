package com.cosme.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 检索层的回归测试：它只负责把相关成分知识召回，不负责判断这瓶里有什么。
 */
class EvidenceRetrieverTest {

    private static List<EvidenceRetriever.Doc> docs;

    @BeforeAll
    static void load() throws Exception {
        try (InputStream in = new ClassPathResource("ingredients.json").getInputStream()) {
            JsonNode root = new ObjectMapper().readTree(in);
            List<JsonNode> active = new ArrayList<>();
            root.forEach(active::add);
            docs = EvidenceRetriever.buildDocs(active);
        }
        assertTrue(docs.size() >= 75, "内置成分库应至少 75 条");
    }

    @Test
    void chineseIsTokenizedIntoAdjacentBigrams() {
        List<String> tokens = EvidenceRetriever.tokenize("视黄醇 孕期");
        assertTrue(tokens.contains("视黄"));
        assertTrue(tokens.contains("黄醇"));
        assertTrue(tokens.contains("孕期"));
        assertFalse(tokens.contains("醇孕期"), "标点和空格必须切开两个词");
    }

    @Test
    void retinoidQuestionRetrievesRetinol() {
        List<EvidenceRetriever.Hit> hits = EvidenceRetriever.rank(docs, "怀孕期间能用视黄醇吗", 5);
        assertFalse(hits.isEmpty());
        assertTrue(hits.stream().anyMatch(h -> h.doc.name.equals("视黄醇")),
                "视黄醇应出现在前 5 条命中中");
    }

    @Test
    void niacinamideQuestionRetrievesNiacinamideFirst() {
        List<EvidenceRetriever.Hit> hits = EvidenceRetriever.rank(docs, "烟酰胺排这么靠后还有用吗", 5);
        assertFalse(hits.isEmpty());
        assertEquals("烟酰胺", hits.get(0).doc.name);
    }

    @Test
    void whiteningQuestionRecallsWhiteningActives() {
        List<EvidenceRetriever.Hit> hits = EvidenceRetriever.rank(docs, "这个配方真的能美白提亮吗", 6);
        assertFalse(hits.isEmpty());
        boolean hasWhitening = hits.stream()
                .anyMatch(h -> h.doc.content.contains("功效分类：美白") || h.doc.content.contains("美白"));
        assertTrue(hasWhitening, "美白类问题应召回至少一条美白功效成分");
    }

    @Test
    void unrelatedSymbolsReturnNoHitInsteadOfThrowing() {
        List<EvidenceRetriever.Hit> hits = EvidenceRetriever.rank(docs, "？？？……", 5);
        assertTrue(hits.isEmpty());
    }

    @Test
    void genericReportQuestionDoesNotPullRandomIngredients() {
        assertTrue(EvidenceRetriever.rank(docs, "这份报告的结论是怎么得出的？", 5).isEmpty(),
                "报告元问题只应使用规则事实来源，不应召回无关成分");
        assertTrue(EvidenceRetriever.rank(docs, "这个结论是怎么来的", 5).isEmpty());
    }

    @Test
    void categoryQuestionStillRetrievesAfterStopWords() {
        List<EvidenceRetriever.Hit> hits = EvidenceRetriever.rank(docs, "控油成分有哪些", 5);
        assertFalse(hits.isEmpty());
        assertTrue(hits.stream().anyMatch(h -> h.doc.name.equals("烟酰胺") || h.doc.name.equals("绿茶提取物")));
    }

    @Test
    void resultCarriesSourceAndReference() {
        List<EvidenceRetriever.Hit> hits = EvidenceRetriever.rank(docs, "水杨酸适合什么皮肤", 3);
        assertFalse(hits.isEmpty());
        EvidenceRetriever.Hit top = hits.get(0);
        assertNotNull(top.doc.source);
        assertNotNull(top.doc.ref);
        assertFalse(top.doc.content.isEmpty());
    }
}
