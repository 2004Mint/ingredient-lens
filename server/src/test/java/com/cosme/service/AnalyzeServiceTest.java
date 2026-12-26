package com.cosme.service;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 规则引擎的回归测试。
 * 锁住三件最容易被后续改动破坏的事：
 * 1. 概念添加的排位判断；2. 孕期禁忌；3. 未收录成分仍然占位；4. 中文名不做模糊匹配。
 */
class AnalyzeServiceTest {

    private static IngredientRepository repository;
    private static AnalyzeService service;
    private static Path testDataDir;

    @BeforeAll
    static void setUp() throws Exception {
        // 用临时 data 目录，避免本机管理台编辑过的 data/ingredients.json 影响回归结果
        testDataDir = Files.createTempDirectory("cosme-test-");
        System.setProperty("cosme.data.dir", testDataDir.toString());
        repository = new IngredientRepository();
        repository.load();
        service = new AnalyzeService(repository, new ClaimService());
    }

    @AfterAll
    static void tearDown() throws Exception {
        System.clearProperty("cosme.data.dir");
        if (testDataDir != null) {
            Files.deleteIfExists(testDataDir);
        }
    }

    @Test
    void marksLateActiveAsConceptAddition() {
        String text = "水、甘油、丙二醇、丁二醇、1,2-戊二醇、透明质酸钠、泛醇、卡波姆、氢氧化钠、"
                + "苯氧乙醇、羟苯甲酯、烟酰胺、香精、柠檬烯";
        Map<String, Object> report = service.analyze(text, profile("oily", true, false));

        assertEquals(14, report.get("total"));
        assertEquals(13, report.get("matched"));

        List<Map<String, Object>> actives = list(report.get("actives"));
        Map<String, Object> niacinamide = actives.stream()
                .filter(a -> "烟酰胺".equals(a.get("name")))
                .findFirst().orElseThrow();
        assertEquals("tail", niacinamide.get("tier"));
        assertEquals(11, niacinamide.get("index"));
    }

    @Test
    void keepsUnknownIngredientSlotInSequence() {
        String text = "水、甘油、丙二醇、丁二醇、1,2-戊二醇、透明质酸钠";
        Map<String, Object> report = service.analyze(text, profile("oily", true, false));

        List<Map<String, Object>> sequence = list(report.get("sequence"));
        assertEquals(6, sequence.size());
        assertEquals(4, sequence.get(4).get("index"));
        assertEquals(false, sequence.get(4).get("known"));
        assertEquals("1,2-戊二醇", sequence.get(4).get("name"));
    }

    @Test
    void pregnancyAddsHighRiskForRetinol() {
        Map<String, Object> report = service.analyze("水、甘油、视黄醇", profile("normal", false, true));

        List<Map<String, Object>> flags = list(report.get("flags"));
        boolean found = flags.stream().anyMatch(f ->
                "high".equals(f.get("level"))
                        && "孕期".equals(f.get("type"))
                        && list(f.get("ingredients")).contains("视黄醇"));
        assertTrue(found, "孕期应给视黄醇一条高风险提示");

        assertEquals("avoid", map(report.get("verdict")).get("level"));
    }

    @Test
    void sensitiveProfileChangesRiskCount() {
        String text = "水、甘油、烟酰胺、香精、柠檬烯";
        long on = nonInfoIngredientCount(service.analyze(text, profile("oily", true, false)));
        long off = nonInfoIngredientCount(service.analyze(text, profile("oily", false, false)));

        assertTrue(on > off, "敏感肌开关应该改变风险数量");
    }

    /**
     * 同一个成分同时命中两条规则时（氢醌：孕期 + 敏感肌），
     * 标题必须说「一个成分」，不能把两条提示说成两个成分。
     */
    @Test
    void countsDistinctIngredientsNotFlags() {
        Map<String, Object> pregnant = flag("high", "孕期", "氢醌");
        Map<String, Object> sensitive = flag("high", "敏感肌", "氢醌");
        Map<String, Object> medium = flag("medium", "敏感肌", "烟酰胺");

        assertEquals(1, service.distinctIngredientCount(List.of(pregnant, sensitive), "high"));
        assertEquals(1, service.distinctIngredientCount(List.of(pregnant, sensitive, medium), "medium"));
        assertEquals(0, service.distinctIngredientCount(List.of(pregnant), "medium"));
    }

    @Test
    void headlineUsesDistinctCount() {
        Map<String, Object> report = service.analyze("水、甘油、视黄醇", profile("normal", true, true));
        Map<String, Object> verdict = map(report.get("verdict"));

        assertEquals("有 1 个成分建议你避开", verdict.get("headline"));
        assertTrue(String.valueOf(verdict.get("summary")).contains("有 1 个成分建议避开"));
    }

    @Test
    void stripsPackageLabelAndKeepsDigitComma() {
        Map<String, Object> report = service.analyze(
                "成分表：水、甘油、1,2-戊二醇、烟酰胺", profile("normal", false, false));

        List<Map<String, Object>> sequence = list(report.get("sequence"));
        assertEquals(4, sequence.size());
        assertEquals("水", sequence.get(0).get("name"));
        assertEquals("1,2-戊二醇", sequence.get(2).get("name"));
    }

    @Test
    void chineseFuzzyMatchIsNotAllowed() {
        assertNotNull(repository.match("烟酰胺"));
        assertNotNull(repository.match("Niacinamide"));
        assertNotNull(repository.match("羟苯甲酯"));
        assertNotNull(repository.match("羟苯丙酯"));

        // 「1,2-戊二醇」不在库里，必须显示未收录，绝不能模糊匹配成「1,2-丙二醇」
        assertNull(repository.match("1,2-戊二醇"));
    }

    @Test
    void colorIndexMatchesExactlyOrNotAtAll() {
        // CI 77891 是二氧化钛的着色剂编号，库里以别名收录，点开详情要能拿到作用与风险
        assertNotNull(repository.match("CI 77891"));
        assertEquals("二氧化钛", repository.match("CI 77891").path("n").asText());

        // 只差一位的编号是**另一种**颜料：77491 是氧化铁红，77492 是氧化铁黄，
        // 不能靠包含匹配或编辑距离互相顶替
        assertEquals("氧化铁红", repository.match("CI 77491").path("n").asText());
        assertEquals("氧化铁黄", repository.match("CI 77492").path("n").asText());
        assertNull(repository.match("CI 77493"));
    }

    @Test
    void derivativeNamesAreNotDowngradedToTheirParent() {
        // 酯、醇、酸是不同物质：名字里带着「生育酚」「硬脂酸」不等于就是它们
        assertNull(repository.match("生育酚乙酸酯"));
        assertNull(repository.match("辛基十二醇硬脂酰氧基硬脂酸酯"));
        // 括号注释仍然能匹配（第 2 步就处理掉了）
        assertNotNull(repository.match("烟酰胺（Niacinamide）"));
    }

    @Test
    void stripsPercentFromToken() {
        Map<String, Object> report = service.analyze("水、甘油 99%", profile("normal", false, false));
        List<Map<String, Object>> sequence = list(report.get("sequence"));
        assertEquals("甘油", sequence.get(1).get("name"));
        assertEquals(true, sequence.get(1).get("known"));
    }

    @Test
    void capsAt150Tokens() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 160; i++) {
            if (i > 0) sb.append('、');
            sb.append("甘油");
        }
        Map<String, Object> report = service.analyze(sb.toString(), profile("normal", false, false));

        assertEquals(150, report.get("total"));
        assertEquals(true, report.get("truncated"));
    }

    // ---------------------------------------------------------------- 工具

    private static Map<String, Object> profile(String skin, boolean sensitive, boolean pregnant) {
        Map<String, Object> p = new HashMap<>();
        p.put("skin", skin);
        p.put("sensitive", sensitive);
        p.put("pregnant", pregnant);
        return p;
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> list(Object value) {
        return (List<Map<String, Object>>) value;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> map(Object value) {
        return (Map<String, Object>) value;
    }

    private static Map<String, Object> flag(String level, String type, String ingredient) {
        Map<String, Object> f = new HashMap<>();
        f.put("level", level);
        f.put("type", type);
        f.put("ingredients", List.of(ingredient));
        return f;
    }

    private static long nonInfoIngredientCount(Map<String, Object> report) {
        long count = 0;
        for (Map<String, Object> flag : list(report.get("flags"))) {
            if (!"info".equals(flag.get("level"))) {
                count += list(flag.get("ingredients")).size();
            }
        }
        return count;
    }
}
