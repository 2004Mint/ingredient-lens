package com.cosme.service;

import org.springframework.stereotype.Service;

import java.util.*;

/**
 * 宣称核验：广告说了什么，成分表里有没有对应的责任成分，排在第几。
 *
 * <p>它只回答「位次证据」，不验证实际功效，也不测浓度。规则是确定性的：
 * 一条宣称 → 一组责任成分（按成分库的功效分类/标准名匹配）→ 在本瓶里的排位。
 * 模型不参与这一步。这样同一个配方每次都会得到同一个核验结果。</p>
 *
 * <p>三档结论：前段有对应成分 / 概念添加（只在后段）/ 没有对应成分。
 * 如果配方里还有未收录成分，且没有匹配到已知责任成分，结论是「证据不足」而不是「没有」。</p>
 */
@Service
public class ClaimService {

    /** 成分表前 10 位视为「前段」：与现有概念添加阈值保持一致（index >= 10 为后段）。 */
    static final int TAIL_FROM_INDEX = 10;

    /** 一条可核验的宣称。 */
    private static final class Claim {
        final String id;
        final String label;
        final String question;
        final List<String> categoryKeywords;
        final Set<String> names;
        final String ruleText;

        Claim(String id, String label, String question,
              List<String> categoryKeywords, Set<String> names, String ruleText) {
            this.id = id;
            this.label = label;
            this.question = question;
            this.categoryKeywords = categoryKeywords;
            this.names = names;
            this.ruleText = ruleText;
        }
    }

    private static final List<Claim> CLAIMS = Arrays.asList(
            new Claim("whitening", "美白提亮", "广告说能美白，成分表里是谁在负责？",
                    Arrays.asList("美白"),
                    new LinkedHashSet<>(Arrays.asList("烟酰胺", "抗坏血酸", "熊果苷", "曲酸", "传明酸")),
                    "功效分类含「美白」，或属于常见美白成分（烟酰胺、抗坏血酸、熊果苷、曲酸、传明酸）。"),
            new Claim("anti-aging", "抗老紧致", "说是抗老，抗老成分排在哪里？",
                    Arrays.asList("抗老", "抗皱", "紧致"),
                    new LinkedHashSet<>(Arrays.asList("视黄醇", "视黄醇棕榈酸酯", "N-棕榈酰羟基脯氨酸鲸蜡酯")),
                    "功效分类含「抗老 / 抗皱 / 紧致」，或属于视黄醇类、紧致肽类成分。"),
            new Claim("moisturizing", "保湿滋润", "说保湿，真正负责保湿的是哪些成分？",
                    Arrays.asList("保湿"),
                    Collections.emptySet(),
                    "功效或成分分类含「保湿」的成分（含保湿剂、封闭剂、润肤剂）。"),
            new Claim("soothing", "舒缓修护", "说修护屏障，配方里有哪些对应成分？",
                    Arrays.asList("舒缓", "修护", "屏障"),
                    new LinkedHashSet<>(Arrays.asList("神经酰胺", "泛醇", "尿囊素", "β-葡聚糖")),
                    "功效分类含「舒缓 / 修护 / 屏障」，或属于神经酰胺、泛醇等修护类成分。"),
            new Claim("oil-control", "控油", "说控油，配方里有对应成分吗？",
                    Arrays.asList("控油"),
                    new LinkedHashSet<>(Arrays.asList("烟酰胺", "绿茶提取物")),
                    "功效分类含「控油」，或属于烟酰胺、绿茶提取物等常见控油成分。"),
            new Claim("antioxidant", "抗氧化", "说抗氧化，成分表里谁在负责？",
                    Arrays.asList("抗氧化"),
                    Collections.emptySet(),
                    "功效分类含「抗氧化」的成分。"),
            new Claim("sunscreen", "防晒", "说是防晒产品，防晒剂在哪里？",
                    Arrays.asList("防晒"),
                    Collections.emptySet(),
                    "角色为「防晒」或分类含「防晒」的防晒剂（物理防晒剂、紫外线吸收剂）。"),
            new Claim("exfoliating", "去角质", "说能去角质、改善闭口，靠什么成分？",
                    Arrays.asList("去角质"),
                    new LinkedHashSet<>(Arrays.asList("水杨酸", "羟基乙酸", "乳酸")),
                    "功效分类含「去角质」的成分（水杨酸、果酸类）。")
    );

    /**
     * 对完整配方逐条核验上面所有宣称。
     *
     * @param ladder       已经按真实排位排好的已识别成分；每项含 name/index/tier/role/cat
     * @param unknownCount 还没被成分库收录的成分数
     */
    public List<Map<String, Object>> verify(List<Map<String, Object>> ladder, int unknownCount) {
        List<Map<String, Object>> out = new ArrayList<>();
        List<Map<String, Object>> rows = ladder == null ? Collections.emptyList() : ladder;
        int unknown = Math.max(0, unknownCount);

        for (Claim claim : CLAIMS) {
            List<Map<String, Object>> matched = new ArrayList<>();
            for (Map<String, Object> row : rows) {
                if (row == null) continue;
                String cat = str(row.get("cat"));
                String name = str(row.get("name"));
                boolean byCat = claim.categoryKeywords.stream().anyMatch(cat::contains);
                boolean byName = claim.names.contains(name);
                if (!byCat && !byName) continue;

                Map<String, Object> item = new LinkedHashMap<>();
                item.put("name", name);
                item.put("index", row.get("index"));
                item.put("position", indexOf(row) + 1);
                item.put("tier", row.get("tier"));
                item.put("role", row.get("role"));
                item.put("cat", cat);
                item.put("why", byCat ? "成分分类含「" + matchedKeyword(cat, claim) + "」" : "常见对应成分");
                item.put("conceptAdded", indexOf(row) >= TAIL_FROM_INDEX);
                matched.add(item);
            }
            matched.sort(Comparator.comparingInt(m -> indexOf(m)));

            Map<String, Object> result = new LinkedHashMap<>();
            result.put("id", claim.id);
            result.put("label", claim.label);
            result.put("question", claim.question);
            result.put("rule", claim.ruleText);
            result.put("ruleId", "claim." + claim.id + ".v1");
            result.put("matched", matched);
            result.put("unknownCount", unknown);

            if (matched.isEmpty()) {
                if (unknown > 0) {
                    result.put("status", "unverified");
                    result.put("statusText", "证据不足");
                    result.put("summary", "没有匹配到已收录的对应成分，但配方里还有 " + unknown
                            + " 个成分未收录。在它们被查清之前，不能下「没有对应成分」的结论。");
                } else {
                    result.put("status", "absent");
                    result.put("statusText", "无对应成分");
                    result.put("summary", "在已识别的成分里，没有找到承担这条宣称的已知功效成分。");
                }
            } else {
                List<String> leading = new ArrayList<>();
                List<String> trailing = new ArrayList<>();
                for (Map<String, Object> m : matched) {
                    String one = str(m.get("name")) + "（第 " + m.get("position") + " 位）";
                    if (Boolean.TRUE.equals(m.get("conceptAdded"))) trailing.add(one);
                    else leading.add(one);
                }
                if (!leading.isEmpty()) {
                    result.put("status", "supported");
                    result.put("statusText", "位次有支撑");
                    StringBuilder sb = new StringBuilder();
                    sb.append("配方前段有 ").append(leading.size()).append(" 个对应成分：")
                            .append(String.join("、", leading)).append("。");
                    if (!trailing.isEmpty()) {
                        sb.append("另有 ").append(trailing.size()).append(" 个同类成分排在配方后段（")
                                .append(String.join("、", trailing)).append("）。");
                    }
                    sb.append("这只说明配方给了它位置，不等于浓度足够或功效已经证实。");
                    result.put("summary", sb.toString());
                } else {
                    result.put("status", "concept");
                    result.put("statusText", "疑似概念添加");
                    result.put("summary", "找到 " + trailing.size() + " 个对应成分，但都排在配方后段："
                            + String.join("、", trailing)
                            + "。按含量降序规则，它们通常不是这瓶的主要功效来源——位次判断，不是浓度测量。");
                }
            }
            out.add(result);
        }
        return out;
    }

    private static String matchedKeyword(String cat, Claim claim) {
        for (String kw : claim.categoryKeywords) {
            if (cat.contains(kw)) return kw;
        }
        return "";
    }

    private static int indexOf(Map<String, Object> row) {
        Object v = row.get("index");
        if (v instanceof Number) return ((Number) v).intValue();
        try {
            return Integer.parseInt(String.valueOf(v));
        } catch (Exception e) {
            return Integer.MAX_VALUE;
        }
    }

    private static String str(Object v) {
        return v == null ? "" : v.toString();
    }
}
