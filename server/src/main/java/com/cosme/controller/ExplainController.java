package com.cosme.controller;

import com.cosme.service.AnalyzeService;
import com.cosme.service.ExplainService;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.Collections;
import java.util.Map;

/**
 * 生成式解释的流式入口。
 *
 * <p>用 POST + SSE 而不是 GET EventSource：报告结构较大，塞进 query 不合理；
 * 前端用 fetch + ReadableStream 读取，断开时 AbortController 直接取消。</p>
 */
@RestController
@RequestMapping("/api")
public class ExplainController {

    private final ExplainService explainService;
    private final AnalyzeService analyzeService;

    public ExplainController(ExplainService explainService, AnalyzeService analyzeService) {
        this.explainService = explainService;
        this.analyzeService = analyzeService;
    }

    /**
     * A：结论解释。
     *
     * <p>安全边界：事实必须由服务端重新分析原始成分表得到，不再直接采信浏览器
     * 回传的 report。否则任何人都可以伪造一份「结论」让模型照着念，既污染
     * 可解释性，也绕过了「规则给结论、模型只解释」的产品原则。</p>
     */
    @PostMapping(value = "/explain/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE + ";charset=UTF-8")
    public SseEmitter explainReport(@RequestBody(required = false) Map<String, Object> body) {
        Map<String, Object> source = body == null ? Collections.emptyMap() : body;
        Map<String, Object> profile = asMap(source.get("profile"));
        String text = str(source.get("text")).trim();
        if (text.isEmpty()) {
            // report-only 的旧调用不再被信任：走 notice 分支，提示刷新后重试
            return explainService.reportStream(Collections.emptyMap(), profile);
        }
        if (text.length() > 6000) {
            throw new ResponseStatusException(HttpStatus.PAYLOAD_TOO_LARGE, "成分表太长了（上限 6000 字）");
        }
        Map<String, Object> report = analyzeService.analyze(text, profile);
        return explainService.reportStream(report, profile);
    }

    /** B：单个成分解释，点开详情才调用。 */
    @PostMapping(value = "/explain/ingredient/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE + ";charset=UTF-8")
    public SseEmitter explainIngredient(@RequestBody(required = false) Map<String, Object> body) {
        Map<String, Object> source = body == null ? Collections.emptyMap() : body;
        return explainService.ingredientStream(source);
    }

    private Map<String, Object> asMap(Object value) {
        if (!(value instanceof Map)) return Collections.emptyMap();
        @SuppressWarnings("unchecked")
        Map<String, Object> map = (Map<String, Object>) value;
        return map;
    }

    private static String str(Object value) {
        return value == null ? "" : String.valueOf(value);
    }
}
