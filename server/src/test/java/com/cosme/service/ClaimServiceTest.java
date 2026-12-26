package com.cosme.service;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 宣称核验的回归测试。
 *
 * 锁住三件事：
 * 1. 成分在前段 / 后段得到不同的三档结论；
 * 2. 没找到对应成分不能立即说「没有」——配方里还有未收录成分时必须是「证据不足」；
 * 3. 规则是确定性的：同一输入重复核验结果一致。
 */
class ClaimServiceTest {

    private final ClaimService service = new ClaimService();

    @Test
    void niacinamideAtTailIsConceptAddition() {
        List<Map<String, Object>> ladder = new ArrayList<>();
        ladder.add(row("烟酰胺", 11, "tail"));
        ladder.add(row("甘油", 1, "core", "保湿/溶剂"));

        Map<String, Object> whitening = find(service.verify(ladder, 0), "whitening");
        assertEquals("concept", whitening.get("status"));
        assertEquals("疑似概念添加", whitening.get("statusText"));
        List<Map<String, Object>> matched = list(whitening.get("matched"));
        assertEquals(1, matched.size());
        assertEquals("烟酰胺", matched.get(0).get("name"));
        assertEquals(12, matched.get(0).get("position"));
        assertEquals(true, matched.get(0).get("conceptAdded"));
        assertTrue(String.valueOf(whitening.get("summary")).contains("第 12 位"));
    }

    @Test
    void niacinamideInFrontTenSupportsClaim() {
        List<Map<String, Object>> ladder = new ArrayList<>();
        ladder.add(row("水", 0, "core", "溶剂"));
        ladder.add(row("烟酰胺", 1, "core", "美白提亮/屏障修护/控油"));

        Map<String, Object> whitening = find(service.verify(ladder, 0), "whitening");
        assertEquals("supported", whitening.get("status"));
        assertEquals("位次有支撑", whitening.get("statusText"));
        assertTrue(String.valueOf(whitening.get("summary")).contains("不等于浓度足够"));
    }

    @Test
    void noIngredientAndNoUnknownIsAbsent() {
        List<Map<String, Object>> ladder = new ArrayList<>();
        ladder.add(row("水", 0, "core", "溶剂"));
        ladder.add(row("甘油", 1, "core", "保湿/溶剂"));

        Map<String, Object> whitening = find(service.verify(ladder, 0), "whitening");
        assertEquals("absent", whitening.get("status"));
        assertEquals(0, list(whitening.get("matched")).size());

        // 同一份配方里，保湿这一条应该被甘油撑起来
        Map<String, Object> moisturizing = find(service.verify(ladder, 0), "moisturizing");
        assertEquals("supported", moisturizing.get("status"));
    }

    @Test
    void unknownIngredientMeansCannotSayAbsent() {
        List<Map<String, Object>> ladder = new ArrayList<>();
        ladder.add(row("水", 0, "core", "溶剂"));

        Map<String, Object> whitening = find(service.verify(ladder, 2), "whitening");
        assertEquals("unverified", whitening.get("status"));
        assertEquals("证据不足", whitening.get("statusText"));
        assertTrue(String.valueOf(whitening.get("summary")).contains("2 个成分未收录"));
    }

    @Test
    void mixedTailAndLeadingStillReportsBoth() {
        List<Map<String, Object>> ladder = new ArrayList<>();
        ladder.add(row("抗坏血酸", 2, "core", "美白"));
        ladder.add(row("熊果苷", 14, "tail", "美白"));

        Map<String, Object> whitening = find(service.verify(ladder, 0), "whitening");
        assertEquals("supported", whitening.get("status"));
        List<Map<String, Object>> matched = list(whitening.get("matched"));
        assertEquals(2, matched.size());
        assertTrue(String.valueOf(whitening.get("summary")).contains("后段"));
    }

    @Test
    void sameInputGivesSameRulesAndStatus() {
        List<Map<String, Object>> ladder = new ArrayList<>();
        ladder.add(row("视黄醇", 7, "middle", "抗老"));
        ladder.add(row("烟酰胺", 12, "tail", "美白提亮/屏障修护/控油"));

        List<Map<String, Object>> first = service.verify(ladder, 0);
        List<Map<String, Object>> second = service.verify(ladder, 0);
        assertEquals(first.toString(), second.toString());
        assertEquals("supported", find(first, "anti-aging").get("status"));
        assertEquals("concept", find(first, "whitening").get("status"));
    }

    private static Map<String, Object> row(String name, int index, String tier) {
        return row(name, index, tier, "功效");
    }

    private static Map<String, Object> row(String name, int index, String tier, String cat) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("name", name);
        m.put("index", index);
        m.put("tier", tier);
        m.put("role", "功效");
        m.put("cat", cat);
        return m;
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> list(Object value) {
        return (List<Map<String, Object>>) value;
    }

    private static Map<String, Object> find(List<Map<String, Object>> claims, String id) {
        return claims.stream().filter(c -> id.equals(c.get("id"))).findFirst().orElseThrow();
    }
}
