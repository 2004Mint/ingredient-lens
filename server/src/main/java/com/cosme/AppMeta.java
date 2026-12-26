package com.cosme;

/** 版本号的单一来源：公开接口、管理台概览、报告编号都用这里。 */
public final class AppMeta {
    public static final String APP_VERSION = "1.1.0";
    // 2026.12：加入「宣称核验」规则（确定性，不调用模型）
    public static final String RULES_VERSION = "2026.12";
    public static final String LIBRARY_VERSION = "2026.10";

    private AppMeta() {
    }
}
