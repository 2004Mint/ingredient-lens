package com.cosme.controller;

import com.cosme.service.EvidenceQaService;
import com.cosme.service.EvidenceRetriever;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 有依据的追问（RAG）与检索验收接口。
 *
 * <p>请求只接受「问题 + 原始成分表 + 档案」；不接受浏览器回传的报告结论——
 * 服务端重新分析，避免用伪造的 report 把模型引到别的事实上。</p>
 */
@RestController
@RequestMapping("/api/qa")
public class EvidenceQaController {

    private static final int MAX_QUESTION = 160;
    private static final int MAX_TEXT = 6000;

    private final EvidenceQaService qaService;
    private final EvidenceRetriever retriever;

    public EvidenceQaController(EvidenceQaService qaService, EvidenceRetriever retriever) {
        this.qaService = qaService;
        this.retriever = retriever;
    }

    @PostMapping(value = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE + ";charset=UTF-8")
    public SseEmitter stream(@RequestBody(required = false) Map<String, Object> body) {
        Map<String, Object> source = body == null ? Collections.emptyMap() : body;
        String question = str(source.get("question")).replaceAll("\\s+", " ").trim();
        String text = str(source.get("text")).trim();
        if (question.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "先写下一个问题");
        }
        if (question.length() > MAX_QUESTION) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "问题请控制在 " + MAX_QUESTION + " 字以内");
        }
        if (text.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "缺少原始成分表，无法核对报告事实");
        }
        if (text.length() > MAX_TEXT) {
            throw new ResponseStatusException(HttpStatus.PAYLOAD_TOO_LARGE,
                    "成分表太长了（上限 " + MAX_TEXT + " 字）");
        }
        Map<String, Object> profile = source.get("profile") instanceof Map
                ? castMap(source.get("profile")) : Collections.emptyMap();
        return qaService.stream(question, text, profile);
    }

    /** 只读检索入口：给评测、调试和「检索依据」展示用，不调用模型。 */
    @GetMapping("/search")
    public Map<String, Object> search(@RequestParam("q") String query,
                                      @RequestParam(value = "k", defaultValue = "5") int k) {
        String q = query == null ? "" : query.trim();
        if (q.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "缺少检索词");
        }
        if (q.length() > MAX_QUESTION) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "检索词请控制在 " + MAX_QUESTION + " 字以内");
        }
        List<Map<String, Object>> items = retriever.search(q, Math.max(1, Math.min(k, 10)));
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("query", q);
        out.put("strategy", "BM25(中文二元词) + 最长成分名加权");
        out.put("count", items.size());
        out.put("items", items);
        return out;
    }

    private static String str(Object value) {
        return value == null ? "" : String.valueOf(value);
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> castMap(Object value) {
        return (Map<String, Object>) value;
    }
}
