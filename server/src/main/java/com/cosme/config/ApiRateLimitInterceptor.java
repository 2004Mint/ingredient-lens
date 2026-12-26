package com.cosme.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.AsyncHandlerInterceptor;

import javax.servlet.AsyncContext;
import javax.servlet.AsyncEvent;
import javax.servlet.AsyncListener;
import javax.servlet.DispatcherType;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.LocalDate;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 公开接口的「敢放到公网」护栏：
 *
 * <ul>
 *   <li>按 IP + 接口桶做每分钟滑动窗口；</li>
 *   <li>按 IP + 全站限制同时在飞的请求，防止 SSE / 视觉请求把线程与额度打满；</li>
 *   <li>对会真实调用模型（花钱）的接口加全站每日预算；</li>
 *   <li>demo 模式下自动收紧限额，并整体关闭管理台 API。</li>
 * </ul>
 *
 * 全部内存计数，足以保护单机演示部署；多实例生产环境应换成 Redis / 网关限流。
 */
@Component
public class ApiRateLimitInterceptor implements AsyncHandlerInterceptor {

    private static final String ATTR_KEY = ApiRateLimitInterceptor.class.getName() + ".lease";

    /** 滑动窗口、同时进行上限、全站每日预算；dailyCap=0 表示不设每日预算。 */
    private static final class Rule {
        final int perMinute;
        final int inFlight;
        final int dailyCap;

        Rule(int perMinute, int inFlight, int dailyCap) {
            this.perMinute = perMinute;
            this.inFlight = inFlight;
            this.dailyCap = dailyCap;
        }
    }

    private static final Map<String, Rule> RULES = new HashMap<>();

    static {
        // 分析与评测会对同一份输入连续调用多次（22 个场景 + 可复现性复算），
        // 本机默认窗口放宽到 120/分钟；demo 模式自动收紧为一半。
        RULES.put("analyze", new Rule(120, 16, 0));
        RULES.put("vision", new Rule(8, 2, 240));
        RULES.put("explain", new Rule(30, 3, 1500));
        RULES.put("qa", new Rule(20, 3, 800));
        RULES.put("search", new Rule(60, 4, 0));
        RULES.put("feedback", new Rule(6, 2, 0));
        RULES.put("reports", new Rule(20, 2, 0));
        RULES.put("login", new Rule(10, 2, 0));
    }

    private final boolean demoMode;
    private final boolean trustForwarded;
    private long now; // 仅测试可注入模拟时钟；生产走 System.currentTimeMillis()

    private final Map<String, Deque<Long>> windows = new HashMap<>();
    private final Map<String, AtomicInteger> inFlight = new ConcurrentHashMap<>();
    private final Map<String, AtomicInteger> daily = new ConcurrentHashMap<>();
    private volatile LocalDate currentDay = LocalDate.now();

    @Autowired
    public ApiRateLimitInterceptor(@Value("${cosme.demo-mode:false}") boolean demoMode,
                                   @Value("${cosme.rate-limit.trust-forwarded:false}") boolean trustForwarded) {
        this(demoMode, trustForwarded, -1L);
    }

    /** 测试用：now 传入固定毫秒时间，<=0 时使用系统时钟。 */
    ApiRateLimitInterceptor(boolean demoMode, boolean trustForwarded, long now) {
        this.demoMode = demoMode;
        this.trustForwarded = trustForwarded;
        this.now = now;
    }

    /** 测试用：推进模拟时钟。 */
    void advanceClockTo(long millis) {
        this.now = millis;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler)
            throws IOException {
        // SSE 完成后容器会做一次 ASYNC 派发再走一遍 HandlerInterceptor；那不是新请求，
        // 既不能重新计数，也不能在已经提交的响应上写 429。
        if (request.getDispatcherType() == DispatcherType.ASYNC) return true;

        String path = request.getRequestURI();

        if (demoMode && path.startsWith("/api/admin")) {
            return reject(response, 403, "演示环境不开放管理台", 0);
        }

        String bucket = bucketOf(request.getMethod(), path);
        if (bucket == null) return true;

        Rule rule = RULES.get(bucket);
        String ip = clientIp(request);
        long t = now > 0 ? now : System.currentTimeMillis();
        String key = bucket + "|" + ip;

        long retryAfterMs = takeWindow(key, rule, t);
        if (retryAfterMs > 0) {
            return reject(response, 429, "请求太频繁了，请稍后再试", Math.max(1, (retryAfterMs + 999) / 1000));
        }

        // 每日预算（全站）：只需要对会花钱的桶生效；先过窗口再记预算，
        // 被频率限制挡下的重试不会白白消耗全站额度。
        if (rule.dailyCap > 0 && !takeDaily(bucket, rule)) {
            return reject(response, 429, "今日模型调用额度已用完，请明天再试；规则分析仍可使用", 3600);
        }

        AtomicInteger perIpFlight = inFlight.computeIfAbsent("ip|" + key, k -> new AtomicInteger());
        if (perIpFlight.incrementAndGet() > rule.inFlight) {
            perIpFlight.decrementAndGet();
            return reject(response, 429, "你上一个请求还在处理中，请稍等片刻再试", 3);
        }
        AtomicInteger bucketFlight = inFlight.computeIfAbsent("all|" + bucket, k -> new AtomicInteger());
        int globalCap = Math.max(rule.inFlight, rule.inFlight * (demoMode ? 6 : 16));
        if (bucketFlight.incrementAndGet() > globalCap) {
            bucketFlight.decrementAndGet();
            perIpFlight.decrementAndGet();
            return reject(response, 429, "当前使用人数较多，请稍后再试", 3);
        }

        // 让 afterCompletion 能精确释放刚才占的计数
        request.setAttribute(ATTR_KEY, new String[]{key, bucket});
        return true;
    }

    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response,
                                Object handler, Exception ex) {
        releaseLease(request);
    }

    /**
     * SSE 请求进入异步处理后，普通请求的 afterCompletion 要走完异步派发才回来；
     * 对 emitter 来说可能是几十秒后。此时把「释放并发名额」挂到 Servlet 的
     * AsyncListener 上，连接完成/超时/出错都会归还名额，不能把名额永久占着。
     */
    @Override
    public void afterConcurrentHandlingStarted(HttpServletRequest request,
                                               HttpServletResponse response, Object handler) {
        if (!(request.getAttribute(ATTR_KEY) instanceof String[])) return;
        try {
            AsyncContext ctx = request.getAsyncContext();
            ctx.addListener(new AsyncListener() {
                @Override
                public void onComplete(AsyncEvent event) {
                    releaseLease(request);
                }

                @Override
                public void onTimeout(AsyncEvent event) {
                    releaseLease(request);
                }

                @Override
                public void onError(AsyncEvent event) {
                    releaseLease(request);
                }

                @Override
                public void onStartAsync(AsyncEvent event) throws IOException {
                    event.getAsyncContext().addListener(this);
                }
            });
        } catch (Exception e) {
            // 拿不到异步上下文时不能把名额卡死：立即归还，宁可少一层并发保护
            releaseLease(request);
        }
    }

    /** 幂等：先移除标记，再减计数；afterCompletion 与 AsyncListener 谁先到都只减一次。 */
    private void releaseLease(HttpServletRequest request) {
        Object attr = request.getAttribute(ATTR_KEY);
        if (!(attr instanceof String[])) return;
        String[] lease = (String[]) attr;
        request.removeAttribute(ATTR_KEY);
        AtomicInteger perIp = inFlight.get("ip|" + lease[0]);
        if (perIp != null) perIp.decrementAndGet();
        AtomicInteger all = inFlight.get("all|" + lease[1]);
        if (all != null) all.decrementAndGet();
    }

    /** 滑动窗口：放行返回 0，超限返回还需等待的毫秒数。 */
    private long takeWindow(String key, Rule rule, long t) {
        int limit = demoMode ? Math.max(2, rule.perMinute / 2) : rule.perMinute;
        long windowMs = 60_000L;
        synchronized (windows) {
            Deque<Long> hits = windows.computeIfAbsent(key, k -> new ArrayDeque<>());
            while (!hits.isEmpty() && t - hits.peekFirst() >= windowMs) hits.pollFirst();
            if (hits.size() >= limit) {
                return Math.max(1L, windowMs - (t - hits.peekFirst()));
            }
            hits.addLast(t);
            // 防内存被伪造 IP 撑爆：偶尔清掉空队列
            if (windows.size() > 5000) {
                windows.entrySet().removeIf(e -> e.getValue().isEmpty());
            }
            return 0;
        }
    }

    private boolean takeDaily(String bucket, Rule rule) {
        LocalDate today = now > 0 ? java.time.Instant.ofEpochMilli(now).atZone(java.time.ZoneId.systemDefault()).toLocalDate()
                : LocalDate.now();
        synchronized (this) {
            if (!today.equals(currentDay)) {
                currentDay = today;
                daily.clear();
            }
        }
        int cap = demoMode ? Math.max(20, rule.dailyCap / 4) : rule.dailyCap;
        AtomicInteger counter = daily.computeIfAbsent(bucket, k -> new AtomicInteger());
        return counter.incrementAndGet() <= cap;
    }

    /** 只对写操作和会被刷的读接口设桶；其余静态资源、只读接口直接放行。 */
    private static String bucketOf(String method, String path) {
        if (path == null) return null;
        if ("POST".equalsIgnoreCase(method) && "/api/analyze".equals(path)) return "analyze";
        if ("POST".equalsIgnoreCase(method) && "/api/vision".equals(path)) return "vision";
        if ("POST".equalsIgnoreCase(method) && path.startsWith("/api/explain/")) return "explain";
        if ("POST".equalsIgnoreCase(method) && path.startsWith("/api/qa/")) return "qa";
        if ("GET".equalsIgnoreCase(method) && "/api/qa/search".equals(path)) return "search";
        if ("POST".equalsIgnoreCase(method) && "/api/feedback".equals(path)) return "feedback";
        if ("POST".equalsIgnoreCase(method) && "/api/reports".equals(path)) return "reports";
        if ("POST".equalsIgnoreCase(method) && "/api/admin/login".equals(path)) return "login";
        return null;
    }

    private String clientIp(HttpServletRequest request) {
        if (trustForwarded) {
            String xff = request.getHeader("X-Forwarded-For");
            if (xff != null && !xff.trim().isEmpty()) {
                return xff.split(",")[0].trim();
            }
            String real = request.getHeader("X-Real-IP");
            if (real != null && !real.trim().isEmpty()) return real.trim();
        }
        return request.getRemoteAddr() == null ? "unknown" : request.getRemoteAddr();
    }

    private boolean reject(HttpServletResponse response, int status, String message, long retryAfterSeconds)
            throws IOException {
        response.setStatus(status);
        if (retryAfterSeconds > 0) response.setHeader("Retry-After", String.valueOf(retryAfterSeconds));
        response.setCharacterEncoding("UTF-8");
        response.setContentType("application/json;charset=UTF-8");
        response.getWriter().write("{\"error\":\"" + message.replace("\"", "\\\"") + "\"}");
        return false;
    }
}
