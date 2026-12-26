package com.cosme.service;

import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.*;

/**
 * 有依据的追问（RAG）编排：
 *
 * <pre>
 *  用户问题 + 原始成分表
 *      → AnalyzeService 重新计算报告（不信任浏览器回传的事实）
 *      → 规则事实作为来源 [1]
 *      → EvidenceRetriever 从成分库召回 Top-K 作为来源 [2..]
 *      → ExplainService 只拿编号来源生成回答 → 引用/数字/医疗边界校验
 * </pre>
 *
 * <p>关键边界：检索只决定「给模型看哪些资料」，不决定「这瓶里有什么成分」。
 * 这瓶的成分仍然只由 AnalyzeService 按精确匹配算出；所以向量/BM25 的模糊召回
 * 不会污染安全判定。</p>
 */
@Service
public class EvidenceQaService {

    private static final int TOP_K = 4;
    private static final int MAX_SOURCE_CHARS = 1800;

    private final AnalyzeService analyzeService;
    private final ExplainService explainService;
    private final EvidenceRetriever retriever;

    public EvidenceQaService(AnalyzeService analyzeService,
                             ExplainService explainService,
                             EvidenceRetriever retriever) {
        this.analyzeService = analyzeService;
        this.explainService = explainService;
        this.retriever = retriever;
    }

    /** 用原始文本重新分析，再用「规则事实 + 检索证据」回答问题。 */
    public SseEmitter stream(String question, String text, Map<String, Object> profile) {
        Map<String, Object> safeProfile = profile == null ? Collections.emptyMap() : profile;
        Map<String, Object> report = analyzeService.analyze(text, safeProfile);
        Map<String, Object> facts = explainService.buildReportFacts(report, safeProfile);

        List<Map<String, Object>> sources = new ArrayList<>();
        sources.add(reportSource(facts));

        int n = 2;
        for (Map<String, Object> hit : retriever.search(question, TOP_K)) {
            Map<String, Object> src = new LinkedHashMap<>(hit);
            src.put("n", n++);
            String content = str(src.get("content"));
            if (content.length() > MAX_SOURCE_CHARS) {
                src.put("content", content.substring(0, MAX_SOURCE_CHARS) + "…");
            }
            sources.add(src);
        }

        String fallback = fallback(question, report, facts, sources.size());
        return explainService.evidenceStream(question, facts, sources, fallback);
    }

    /** 与浏览器回传无关：报告事实一律由服务端重新分析得到。 */
    private Map<String, Object> reportSource(Map<String, Object> facts) {
        StringBuilder sb = new StringBuilder();
        sb.append("本次报告结论：").append(str(facts.get("结论标题")))
                .append("（").append(str(facts.get("结论等级"))).append("）。");
        sb.append("用户档案：").append(str(facts.get("用户档案"))).append("。");
        sb.append("成分总数：").append(str(facts.get("成分总数")))
                .append("；已识别：").append(str(facts.get("已识别")))
                .append("；未识别：").append(str(facts.get("未识别"))).append("。");

        for (Object item : asList(facts.get("风险项"))) {
            Map<?, ?> f = asMap(item);
            sb.append("风险项：类型「").append(str(f.get("类型")))
                    .append("」，等级「").append(str(f.get("等级")))
                    .append("」，涉及成分：").append(joinNames(f.get("成分")))
                    .append("。说明：").append(str(f.get("说明"))).append("。");
        }
        for (Object item : asList(facts.get("功效成分"))) {
            Map<?, ?> a = asMap(item);
            sb.append("功效成分：").append(str(a.get("名称")))
                    .append("，").append(str(a.get("排位")))
                    .append("，").append(str(a.get("梯队")));
            String cat = str(a.get("分类"));
            if (!cat.isEmpty()) sb.append("，分类：").append(cat);
            sb.append("。");
        }
        List<?> tail = asList(facts.get("排在后段功效成分"));
        if (!tail.isEmpty()) {
            sb.append("排在配方后段的功效成分：");
            for (int i = 0; i < tail.size(); i++) {
                if (i > 0) sb.append("、");
                sb.append(str(tail.get(i)));
            }
            sb.append("。");
        }
        List<?> claimFacts = asList(facts.get("宣称核验"));
        for (Object item : claimFacts) {
            Map<?, ?> c = asMap(item);
            sb.append("宣称核验：").append(str(c.get("宣称")))
                    .append(" → ").append(str(c.get("结论"))).append("。");
            String names = joinNames(c.get("对应成分"));
            if (!names.isEmpty()) sb.append("对应成分：").append(names).append("。");
            String note = str(c.get("说明"));
            if (!note.isEmpty()) sb.append(note).append("。");
        }

        String content = sb.toString();
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("n", 1);
        m.put("title", "本次报告 · 规则事实");
        m.put("kind", "report");
        m.put("source", "服务端重新计算 · 规则引擎 · 未调用模型");
        m.put("content", content);
        m.put("snippet", content.length() <= 420 ? content : content.substring(0, 420) + "…");
        m.put("ref", "本次分析（由服务端按原始成分表重算）");
        m.put("score", 1.0);
        return m;
    }

    /** 模型不可用 / 校验失败时的确定性兜底：只复述报告结论与检索条数，不编造。 */
    private String fallback(String question, Map<String, Object> report, Map<String, Object> facts, int sourceCount) {
        Map<?, ?> verdict = asMap(report.get("verdict"));
        String summary = str(verdict.get("summary"));
        StringBuilder sb = new StringBuilder();
        sb.append("先给结论：").append(str(facts.get("结论标题"))).append("。");
        if (!summary.isEmpty()) sb.append(summary);
        sb.append(" 这里先展示规则结论与检索到的编号来源（共 ").append(sourceCount)
                .append(" 条），没有让模型自由发挥。");
        sb.append("你可以直接核对下方来源，尤其是标为「待人工复核」的 AI 研究条目。");
        return sb.toString();
    }

    private static String joinNames(Object value) {
        if (value instanceof List) {
            List<String> names = new ArrayList<>();
            for (Object v : (List<?>) value) {
                String s = str(v);
                if (!s.isEmpty()) names.add(s);
            }
            return String.join("、", names);
        }
        return str(value);
    }

    private static List<?> asList(Object value) {
        return value instanceof List ? (List<?>) value : Collections.emptyList();
    }

    private static Map<?, ?> asMap(Object value) {
        return value instanceof Map ? (Map<?, ?>) value : Collections.emptyMap();
    }

    private static String str(Object value) {
        return value == null ? "" : String.valueOf(value).trim();
    }
}
