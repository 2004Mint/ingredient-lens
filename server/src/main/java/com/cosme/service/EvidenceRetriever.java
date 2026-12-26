package com.cosme.service;

import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.stereotype.Service;

import java.text.Normalizer;
import java.util.*;
import java.util.regex.Pattern;

/**
 * 证据检索器（RAG 的 R）。
 *
 * <p>它只在「知识片段」里做召回，不参与实体识别：这瓶里是什么成分，仍然由
 * IngredientRepository 的精确名 / 别名规则决定。检索层的输入是用户的问题，
 * 输出是带来源编号的成分知识片段；知识片段再和本次报告的规则事实一起交给模型。</p>
 *
 * <p>检索采用 BM25（中文按相邻二字切分，英文数字按词），并给「问题里出现
 * 更长的成分名」一个有限加权：'水杨酸辛酯' 的问题不会把 '水杨酸' 顶到最前。
 * 这一步是故意可解释的：每一个命中都能回到成分库里。</p>
 */
@Service
public class EvidenceRetriever {

    private static final double K1 = 1.5;
    private static final double B = 0.75;
    private static final int MAX_SNIPPET = 520;

    private static final Pattern HAN = Pattern.compile("\\p{IsHan}");
    private static final Pattern ALNUM = Pattern.compile("[A-Za-z0-9]");

    /**
     * 问句里的「元词」：它们不携带成分知识，却容易在成分库描述里偶然撞词。
     * 例如「这份报告为什么得出这个结论」曾召回「山嵛醇」——纯属二元词噪声。
     * 只过滤这些固定的问句二元词，不做语义猜测；如果滤完没有词，就只让规则事实回答。
     */
    private static final Set<String> QUERY_STOP_WORDS = new HashSet<>(Arrays.asList(
            "这份", "份报", "报告", "告的", "的结", "个结", "结论", "论是", "是怎", "怎么",
            "么得", "得出", "出这", "这个", "为什", "什么", "么来", "来的", "可以", "以用",
            "用吗", "适合", "有哪", "哪些", "哪种", "哪个", "需要", "给出", "出需"
    ));

    private final IngredientRepository repository;

    public EvidenceRetriever(IngredientRepository repository) {
        this.repository = repository;
    }

    /** 给前端与评测用的检索入口：返回前 limit 条命中，带可读来源。 */
    public List<Map<String, Object>> search(String query, int limit) {
        if (query == null || query.trim().isEmpty()) return Collections.emptyList();
        List<Doc> docs = buildDocs(repository.active());
        List<Hit> hits = rank(docs, query, Math.max(1, Math.min(limit, 10)));
        List<Map<String, Object>> out = new ArrayList<>();
        for (Hit h : hits) out.add(h.toMap());
        return out;
    }

    /** 供测试与评测直接使用：从成分库 JSON 构建文档。 */
    static List<Doc> buildDocs(List<JsonNode> active) {
        List<Doc> docs = new ArrayList<>();
        for (JsonNode n : active) {
            if (n == null || !n.isObject()) continue;
            String name = n.path("n").asText("").trim();
            if (name.isEmpty()) continue;
            docs.add(fromNode(name, n));
        }
        return docs;
    }

    private static Doc fromNode(String name, JsonNode n) {
        List<String> aliases = new ArrayList<>();
        for (JsonNode a : n.path("a")) {
            String s = a.asText("").trim();
            if (!s.isEmpty() && !s.equals(name)) aliases.add(s);
        }
        String role = n.path("r").asText("");
        String cat = n.path("c").asText("");
        String function = n.path("f").asText("");
        String description = n.path("ds").asText("");
        int comedo = n.path("cd").asInt();
        String irrit = n.path("ir").asText("");
        String preg = n.path("pg").asText("");
        String sensitive = n.path("sn").asText("");
        String limit = n.path("lm").asText("");
        String note = n.path("nt").asText("");
        String basis = n.path("rv").asText("");
        String model = n.path("rm").asText("");
        Double confidence = n.hasNonNull("rc") ? n.path("rc").asDouble() : null;
        boolean ai = "ai".equals(n.path("sr").asText(""));

        StringBuilder content = new StringBuilder();
        content.append("标准名：").append(name).append("。");
        if (!aliases.isEmpty()) content.append("别名：").append(String.join("、", aliases)).append("。");
        if (!role.isEmpty()) content.append("成分角色：").append(role).append("。");
        if (!cat.isEmpty()) content.append("功效分类：").append(cat).append("。");
        if (!function.isEmpty()) content.append("一句话作用：").append(function).append("。");
        if (!description.isEmpty()) content.append("深度描述：").append(description).append("。");
        if (comedo >= 3) content.append("致痘性标注：").append(comedo).append(" / 5。");
        if ("high".equals(irrit)) content.append("刺激性标注：强刺激，屏障受损时留意。");
        else if ("medium".equals(irrit)) content.append("刺激性标注：中等。");
        if ("avoid".equals(preg)) content.append("孕期标注：建议避开。");
        else if ("caution".equals(preg)) content.append("孕期标注：需谨慎。");
        if ("avoid".equals(sensitive)) content.append("敏感肌标注：建议避开。");
        else if ("caution".equals(sensitive)) content.append("敏感肌标注：需留意。");
        if (!limit.isEmpty()) content.append("法规限量：").append(limit).append("。");
        if (!note.isEmpty()) content.append("使用提示：").append(note).append("。");
        if (!basis.isEmpty()) {
            content.append("研究依据原句：").append(basis).append("。");
            if (confidence != null) {
                content.append("模型自评置信度：").append(Math.round(confidence * 100)).append("%（不是准确率）。");
            }
            if (!model.isEmpty()) content.append("研究模型：").append(model).append("。");
        }

        String source;
        if (ai) {
            source = "成分库 · AI 研究收录";
            if ("confirmed".equals(n.path("st").asText(""))) source += " · 已确认";
            else source += " · 待人工复核";
            if (!model.isEmpty()) source += " · " + model;
        } else {
            source = "成分库 · 内置条目（未逐条标注法规出处）";
        }

        Doc d = new Doc();
        d.id = "ingredient:" + name;
        d.title = name;
        d.name = name;
        d.aliases = aliases;
        d.kind = "ingredient";
        d.source = source;
        d.content = content.toString();
        d.snippet = snippet(content.toString(), MAX_SNIPPET);
        d.ref = "成分库 / " + name;
        return d;
    }

    private static String snippet(String text, int max) {
        String t = text == null ? "" : text.trim();
        return t.length() <= max ? t : t.substring(0, max) + "…";
    }

    /** 单篇成分知识文档 + 预先算好的词频。 */
    static final class Doc {
        String id;
        String title;
        String name;
        List<String> aliases = Collections.emptyList();
        String kind;
        String source;
        String content;
        String snippet;
        String ref;
        Map<String, Integer> tf = Collections.emptyMap();
        int length;
    }

    static final class Hit {
        Doc doc;
        double score;

        Map<String, Object> toMap() {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", doc.id);
            m.put("title", doc.title);
            m.put("kind", doc.kind);
            m.put("source", doc.source);
            m.put("snippet", doc.snippet);
            m.put("content", doc.content);
            m.put("ref", doc.ref);
            m.put("score", Math.round(score * 1000.0) / 1000.0);
            return m;
        }
    }

    /**
     * BM25 排序。查询和文档共用同一套分词：中文连续字串切成相邻二元词，
     * 英文/数字按词保留。纯代码、纯标点的片段不会产生 token。
     */
    static List<Hit> rank(List<Doc> docs, String query, int limit) {
        if (docs == null || docs.isEmpty() || query == null || query.trim().isEmpty()) {
            return Collections.emptyList();
        }
        List<String> qTokens = new ArrayList<>(new LinkedHashSet<>(tokenize(query)));
        qTokens.removeIf(QUERY_STOP_WORDS::contains);
        if (qTokens.isEmpty()) return Collections.emptyList();

        // 每个文档只建一次词频表（一次请求里复用）
        Map<Doc, Map<String, Integer>> tfCache = new IdentityHashMap<>();
        Map<Doc, Integer> lenCache = new IdentityHashMap<>();
        long totalLen = 0;
        Map<String, Integer> df = new HashMap<>();
        for (Doc d : docs) {
            if (d.tf == null || d.tf.isEmpty()) {
                Map<String, Integer> tf = new LinkedHashMap<>();
                List<String> tokens = tokenize(weightedText(d));
                for (String t : tokens) tf.merge(t, 1, Integer::sum);
                d.tf = tf;
                d.length = tokens.size();
            }
            tfCache.put(d, d.tf);
            lenCache.put(d, d.length);
            totalLen += d.length;
            for (String term : d.tf.keySet()) df.merge(term, 1, Integer::sum);
        }
        double avgdl = Math.max(1.0, (double) totalLen / docs.size());
        int n = docs.size();

        // 问题里出现的最长成分名：只有和最长匹配长度相同的文档才有加权，
        // 防止「水杨酸辛酯」把「水杨酸」误顶到前面。
        String nq = normalizeText(query);
        int longest = 0;
        for (Doc d : docs) {
            for (String candidate : namesOf(d)) {
                String nn = normalizeText(candidate);
                if (nn.length() >= 2 && nq.contains(nn)) longest = Math.max(longest, nn.length());
            }
        }

        List<Hit> scored = new ArrayList<>();
        for (Doc d : docs) {
            Map<String, Integer> tf = tfCache.get(d);
            int dl = lenCache.get(d);
            double score = 0.0;
            for (String term : qTokens) {
                int f = tf.getOrDefault(term, 0);
                if (f == 0) continue;
                int docFreq = df.getOrDefault(term, 0);
                double idf = Math.log(1.0 + (n - docFreq + 0.5) / (docFreq + 0.5));
                score += idf * (f * (K1 + 1.0)) / (f + K1 * (1.0 - B + B * dl / avgdl));
            }
            if (score <= 0) continue;
            if (longest >= 2) {
                for (String candidate : namesOf(d)) {
                    String nn = normalizeText(candidate);
                    if (nn.length() == longest && nq.contains(nn)) {
                        score += 2.0 + nn.length() * 0.35;
                        break;
                    }
                }
            }
            Hit h = new Hit();
            h.doc = d;
            h.score = score;
            scored.add(h);
        }
        scored.sort((a, b) -> {
            int c = Double.compare(b.score, a.score);
            return c != 0 ? c : a.doc.name.compareTo(b.doc.name);
        });

        // 如果问题里明确点名了成分（完整名称或别名），只把这些成分作为知识来源。
        // 不然「烟酰胺」的二元词会顺带召回各种「酰胺」类表活与聚合物，把上下文变吵。
        List<Hit> named = new ArrayList<>();
        for (Hit h : scored) {
            for (String candidate : namesOf(h.doc)) {
                String nn = normalizeText(candidate);
                if (nn.length() >= 2 && nq.contains(nn)) {
                    named.add(h);
                    break;
                }
            }
        }
        if (!named.isEmpty()) scored = named;

        return scored.size() <= limit ? scored : new ArrayList<>(scored.subList(0, limit));
    }

    private static List<String> namesOf(Doc d) {
        List<String> names = new ArrayList<>();
        names.add(d.name);
        if (d.aliases != null) names.addAll(d.aliases);
        return names;
    }

    /** 索引文本：标题与别名加一次权，因为用户问的通常就是成分名。 */
    private static String weightedText(Doc d) {
        StringBuilder sb = new StringBuilder();
        sb.append(d.title).append(' ').append(d.title).append(' ');
        if (d.aliases != null) sb.append(String.join(" ", d.aliases)).append(' ');
        sb.append(d.content).append(' ').append(d.source);
        return sb.toString();
    }

    /**
     * 中文用相邻二元词（"视黄醇" → "视黄"、"黄醇"），英文/数字用整词。
     * 单字中文保留为单字 token；连字拉丁按数字字母边界切成小词。
     */
    static List<String> tokenize(String raw) {
        List<String> out = new ArrayList<>();
        if (raw == null || raw.isEmpty()) return out;
        String s = normalizeText(raw);
        StringBuilder han = new StringBuilder();
        StringBuilder latin = new StringBuilder();
        for (int i = 0; i < s.length(); ) {
            int cp = s.codePointAt(i);
            i += Character.charCount(cp);
            String ch = new String(Character.toChars(cp));
            if (HAN.matcher(ch).matches()) {
                flushLatin(latin, out);
                han.appendCodePoint(cp);
            } else if (ALNUM.matcher(ch).matches()) {
                flushHan(han, out);
                latin.appendCodePoint(cp);
            } else {
                flushHan(han, out);
                flushLatin(latin, out);
            }
        }
        flushHan(han, out);
        flushLatin(latin, out);
        return out;
    }

    private static void flushHan(StringBuilder han, List<String> out) {
        if (han.length() == 0) return;
        String seq = han.toString();
        if (seq.length() == 1) {
            out.add(seq);
        } else {
            for (int i = 0; i + 1 < seq.length(); i++) out.add(seq.substring(i, i + 2));
        }
        han.setLength(0);
    }

    private static void flushLatin(StringBuilder latin, List<String> out) {
        if (latin.length() == 0) return;
        String w = latin.toString().toLowerCase(Locale.ROOT);
        if (w.length() >= 2) out.add(w);
        else if (!w.trim().isEmpty()) out.add(w);
        latin.setLength(0);
    }

    static String normalizeText(String t) {
        if (t == null) return "";
        String s = Normalizer.normalize(t, Normalizer.Form.NFKC).toLowerCase(Locale.ROOT);
        // 只保留中英文数字，空白与标点当分隔符
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < s.length(); ) {
            int cp = s.codePointAt(i);
            i += Character.charCount(cp);
            String ch = new String(Character.toChars(cp));
            if (HAN.matcher(ch).matches() || ALNUM.matcher(ch).matches()) sb.appendCodePoint(cp);
            else sb.append(' ');
        }
        return sb.toString().replaceAll("\\s+", " ").trim();
    }
}
