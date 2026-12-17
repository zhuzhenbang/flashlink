package com.flashlink.common.util;

import cn.hutool.core.util.StrUtil;
import cn.hutool.http.useragent.UserAgent;
import cn.hutool.http.useragent.UserAgentUtil;
import jakarta.servlet.http.HttpServletRequest;

/**
 * 请求 IP 与 User-Agent 设备信息解析工具类
 */
public class RequestParseUtil {

    private RequestParseUtil() {
    }

    public static String getClientIp(HttpServletRequest request) {
        String ip = request.getHeader("X-Forwarded-For");
        if (StrUtil.isNotBlank(ip) && !"unknown".equalsIgnoreCase(ip)) {
            int commaIdx = ip.indexOf(',');
            String resolved = commaIdx > 0 ? ip.substring(0, commaIdx).trim() : ip.trim();
            return StrUtil.subPre(resolved, 64);
        }
        ip = request.getHeader("X-Real-IP");
        if (StrUtil.isNotBlank(ip) && !"unknown".equalsIgnoreCase(ip)) {
            return StrUtil.subPre(ip.trim(), 64);
        }
        ip = request.getRemoteAddr();
        if ("0:0:0:0:0:0:0:1".equals(ip) || "::1".equals(ip)) {
            return "127.0.0.1";
        }
        return StrUtil.subPre(StrUtil.blankToDefault(ip, "127.0.0.1"), 64);
    }

    public static String parseOs(String userAgentHeader) {
        if (StrUtil.isBlank(userAgentHeader)) {
            return "Unknown";
        }
        UserAgent ua = UserAgentUtil.parse(userAgentHeader);
        if (ua == null || ua.getOs() == null || StrUtil.isBlank(ua.getOs().getName())) {
            return "Unknown";
        }
        String osName = ua.getOs().getName();
        if ("Windows 10 or Windows Server 2016".equals(osName)) {
            return "Windows 10";
        }
        return StrUtil.subPre(osName, 32);
    }

    public static String parseBrowser(String userAgentHeader) {
        if (StrUtil.isBlank(userAgentHeader)) {
            return "Unknown";
        }
        UserAgent ua = UserAgentUtil.parse(userAgentHeader);
        if (ua == null || ua.getBrowser() == null || StrUtil.isBlank(ua.getBrowser().getName())) {
            return "Unknown";
        }
        return StrUtil.subPre(ua.getBrowser().getName(), 32);
    }

    public static String parseDevice(String userAgentHeader) {
        if (StrUtil.isBlank(userAgentHeader)) {
            return "PC";
        }
        UserAgent ua = UserAgentUtil.parse(userAgentHeader);
        return (ua != null && ua.isMobile()) ? "Mobile" : "PC";
    }
}
