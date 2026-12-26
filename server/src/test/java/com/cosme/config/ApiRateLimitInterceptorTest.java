package com.cosme.config;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.junit.jupiter.api.Assertions.*;

/** 公开接口护栏：窗口、同时进行、每日预算与 demo 管理模式关闭。 */
class ApiRateLimitInterceptorTest {

    private static MockHttpServletRequest post(String path, String ip) {
        MockHttpServletRequest r = new MockHttpServletRequest("POST", path);
        r.setRequestURI(path);
        r.setRemoteAddr(ip);
        return r;
    }

    @Test
    void analyzeWindowBlocksAfterLimitAndRecoversNextMinute() throws Exception {
        ApiRateLimitInterceptor guard = new ApiRateLimitInterceptor(false, false, 1_000_000L);
        for (int i = 0; i < 120; i++) {
            MockHttpServletRequest req = post("/api/analyze", "10.0.0.1");
            MockHttpServletResponse res = new MockHttpServletResponse();
            assertTrue(guard.preHandle(req, res, new Object()), "第 " + i + " 次应放行");
            guard.afterCompletion(req, res, new Object(), null);
        }
        MockHttpServletResponse blocked = new MockHttpServletResponse();
        assertFalse(guard.preHandle(post("/api/analyze", "10.0.0.1"), blocked, new Object()));
        assertEquals(429, blocked.getStatus());
        assertTrue(blocked.getContentAsString().contains("请求太频繁"));

        // 另一个 IP 有自己的桶
        MockHttpServletRequest other = post("/api/analyze", "10.0.0.2");
        MockHttpServletResponse otherRes = new MockHttpServletResponse();
        assertTrue(guard.preHandle(other, otherRes, new Object()));
        guard.afterCompletion(other, otherRes, new Object(), null);

        // 同一实例把时钟推进 60 秒，窗口应恢复
        guard.advanceClockTo(1_060_000L);
        MockHttpServletRequest recovered = post("/api/analyze", "10.0.0.1");
        MockHttpServletResponse recoveredRes = new MockHttpServletResponse();
        assertTrue(guard.preHandle(recovered, recoveredRes, new Object()));
        guard.afterCompletion(recovered, recoveredRes, new Object(), null);
    }

    @Test
    void loginIsRateLimitedAgainstBruteForce() throws Exception {
        ApiRateLimitInterceptor guard = new ApiRateLimitInterceptor(false, false, 1_000_000L);
        for (int i = 0; i < 10; i++) {
            MockHttpServletRequest req = post("/api/admin/login", "10.0.0.9");
            MockHttpServletResponse res = new MockHttpServletResponse();
            assertTrue(guard.preHandle(req, res, new Object()));
            guard.afterCompletion(req, res, new Object(), null);
        }
        MockHttpServletResponse res = new MockHttpServletResponse();
        assertFalse(guard.preHandle(post("/api/admin/login", "10.0.0.9"), res, new Object()));
        assertEquals(429, res.getStatus());
    }

    @Test
    void inFlightIsReleasedAfterCompletion() throws Exception {
        ApiRateLimitInterceptor guard = new ApiRateLimitInterceptor(false, false, 1_000_000L);
        MockHttpServletRequest first = post("/api/vision", "10.0.0.3");
        MockHttpServletRequest second = post("/api/vision", "10.0.0.3");
        assertTrue(guard.preHandle(first, new MockHttpServletResponse(), new Object()));
        assertTrue(guard.preHandle(second, new MockHttpServletResponse(), new Object()));

        MockHttpServletResponse blocked = new MockHttpServletResponse();
        assertFalse(guard.preHandle(post("/api/vision", "10.0.0.3"), blocked, new Object()));
        assertEquals(429, blocked.getStatus());
        assertTrue(blocked.getContentAsString().contains("还在处理中"));

        guard.afterCompletion(first, new MockHttpServletResponse(), new Object(), null);
        assertTrue(guard.preHandle(post("/api/vision", "10.0.0.3"), new MockHttpServletResponse(), new Object()));
    }

    @Test
    void demoModeBlocksAdminAndTightensDailyBudget() throws Exception {
        ApiRateLimitInterceptor guard = new ApiRateLimitInterceptor(true, false, 1_000_000L);
        MockHttpServletResponse admin = new MockHttpServletResponse();
        assertFalse(guard.preHandle(post("/api/admin/login", "10.0.0.5"), admin, new Object()));
        assertEquals(403, admin.getStatus());

        int allowed = 0;
        for (int i = 0; i < 80; i++) {
            MockHttpServletRequest req = post("/api/vision", "10.1.0." + i);
            MockHttpServletResponse res = new MockHttpServletResponse();
            if (guard.preHandle(req, res, new Object())) {
                allowed++;
                guard.afterCompletion(req, res, new Object(), null);
            } else {
                assertEquals(429, res.getStatus());
                assertTrue(res.getContentAsString().contains("额度"));
                break;
            }
        }
        assertEquals(60, allowed, "demo 模式 vision 每日预算应收紧为 240/4=60");
    }

    @Test
    void forwardedHeaderIsIgnoredUnlessTrusted() throws Exception {
        ApiRateLimitInterceptor untrusted = new ApiRateLimitInterceptor(false, false, 1_000_000L);
        for (int i = 0; i < 120; i++) {
            MockHttpServletRequest req = post("/api/analyze", "10.0.0.7");
            req.addHeader("X-Forwarded-For", "1.1.1." + i);
            MockHttpServletResponse res = new MockHttpServletResponse();
            assertTrue(untrusted.preHandle(req, res, new Object()));
            untrusted.afterCompletion(req, res, new Object(), null);
        }
        MockHttpServletResponse blocked = new MockHttpServletResponse();
        assertFalse(untrusted.preHandle(post("/api/analyze", "10.0.0.7"), blocked, new Object()));

        ApiRateLimitInterceptor trusted = new ApiRateLimitInterceptor(false, true, 1_000_000L);
        MockHttpServletRequest req = post("/api/analyze", "127.0.0.1");
        req.addHeader("X-Forwarded-For", "8.8.8.8");
        assertTrue(trusted.preHandle(req, new MockHttpServletResponse(), new Object()));
    }
}
