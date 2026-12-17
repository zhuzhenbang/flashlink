package com.flashlink.controller;

import cn.hutool.core.util.IdUtil;
import com.flashlink.common.ratelimit.SlidingWindowRateLimiter;
import com.flashlink.common.result.Result;
import com.flashlink.common.util.RequestParseUtil;
import com.flashlink.dto.CreateLinkReqDTO;
import com.flashlink.dto.CreateLinkRespDTO;
import com.flashlink.dto.LinkAccessEventDTO;
import com.flashlink.mq.LinkAccessEventProducer;
import com.flashlink.service.ShortLinkService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.io.IOException;

@RestController
@RequiredArgsConstructor
public class ShortLinkController {

    private final ShortLinkService shortLinkService;
    private final LinkAccessEventProducer linkAccessEventProducer;
    private final SlidingWindowRateLimiter slidingWindowRateLimiter;

    /**
     * 创建短链（单 IP 每 60 秒最多创建 10 条，防恶意刷爆库与布隆过滤器）
     */
    @PostMapping("/api/links")
    public Result<CreateLinkRespDTO> create(@Valid @RequestBody CreateLinkReqDTO req,
                                            HttpServletRequest request) {
        String clientIp = RequestParseUtil.getClientIp(request);
        if (!slidingWindowRateLimiter.tryAcquire("create", clientIp, 10, 60)) {
            return Result.fail(429, "创建短链过于频繁，请稍后再试");
        }
        return Result.success(shortLinkService.createShortLink(req));
    }

    /**
     * 短链 302 跳转（正则限制仅匹配 1~16 位字母数字，避免拦截 /favicon.ico 等路径）
     */
    @GetMapping("/{shortCode:[a-zA-Z0-9]{1,16}}")
    public void redirect(@PathVariable String shortCode,
                         HttpServletRequest request,
                         HttpServletResponse response) throws IOException {
        String originUrl = shortLinkService.resolveOriginUrl(shortCode);
        if (originUrl == null) {
            response.setStatus(HttpServletResponse.SC_NOT_FOUND);
            response.setContentType("text/plain;charset=UTF-8");
            response.getWriter().write("短链接不存在或已失效");
            return;
        }

        String userAgent = request.getHeader("User-Agent");
        LinkAccessEventDTO event = LinkAccessEventDTO.builder()
                .msgId(IdUtil.fastSimpleUUID())
                .shortCode(shortCode)
                .ip(RequestParseUtil.getClientIp(request))
                .os(RequestParseUtil.parseOs(userAgent))
                .browser(RequestParseUtil.parseBrowser(userAgent))
                .device(RequestParseUtil.parseDevice(userAgent))
                .accessTimestamp(System.currentTimeMillis())
                .build();
        linkAccessEventProducer.sendAccessEvent(event);

        // 302 临时重定向
        response.sendRedirect(originUrl);
    }
}
