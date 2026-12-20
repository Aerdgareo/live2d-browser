package com.example.live2d_browser.controller;

import jakarta.annotation.PostConstruct;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.SpringApplication;
import org.springframework.context.ApplicationContext;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * 桌面运行时的退出控制。
 *
 * - 页面打开时定时报到 /app/alive；关页面时用 sendBeacon 通知 /app/bye
 * - 收到 bye 后等几秒再退出，刷新页面或切模型会立刻重新报到，从而取消退出
 * - 页面上的「退出」入口可以直接调用 /app/quit
 */
@RestController
@RequestMapping("/app")
public class AppLifecycleController {

    /** 关页面后再等这么久，给刷新、切换模型留出空档 */
    private static final long EXIT_DELAY = 8000L;

    private final ApplicationContext context;
    private final boolean exitOnPageClose;

    private volatile long pendingExitAt = 0L;

    public AppLifecycleController(ApplicationContext context,
                                  @Value("${app.exit-on-page-close:true}") boolean exitOnPageClose) {
        this.context = context;
        this.exitOnPageClose = exitOnPageClose;
    }

    @PostMapping("/alive")
    public Map<String, Object> alive() {
        pendingExitAt = 0L;
        return Map.of("ok", true);
    }

    @PostMapping("/bye")
    public Map<String, Object> bye() {
        if (exitOnPageClose) {
            pendingExitAt = System.currentTimeMillis() + EXIT_DELAY;
        }
        return Map.of("ok", true);
    }

    @PostMapping("/quit")
    public Map<String, Object> quit() {
        shutdown();
        return Map.of("ok", true);
    }

    /** 定时检查是否有到期的退出请求 */
    @PostConstruct
    public void watch() {
        Thread thread = new Thread(() -> {
            while (true) {
                try {
                    Thread.sleep(500L);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return;
                }
                long at = pendingExitAt;
                if (at > 0 && System.currentTimeMillis() >= at) {
                    shutdown();
                }
            }
        }, "app-exit-watch");
        thread.setDaemon(true);
        thread.start();
    }

    private void shutdown() {
        pendingExitAt = 0L;
        Thread thread = new Thread(() -> {
            int code = SpringApplication.exit(context, () -> 0);
            System.exit(code);
        }, "app-exit");
        thread.setDaemon(true);
        thread.start();
    }
}
