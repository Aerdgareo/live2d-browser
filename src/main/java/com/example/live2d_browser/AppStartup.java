package com.example.live2d_browser;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.boot.web.servlet.context.ServletWebServerApplicationContext;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import java.awt.Desktop;
import java.net.URI;

/**
 * 启动完成后自动打开浏览器，双击 exe 就能直接看到页面。
 * 关闭方式：关掉黑色控制台窗口，或任务管理器结束进程。
 */
@Component
public class AppStartup {

    private static final Logger log = LoggerFactory.getLogger(AppStartup.class);

    private final boolean openBrowser;

    public AppStartup(@Value("${app.open-browser:true}") boolean openBrowser) {
        this.openBrowser = openBrowser;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void openBrowser(ApplicationReadyEvent event) {
        int port = 8090;
        if (event.getApplicationContext() instanceof ServletWebServerApplicationContext context
                && context.getWebServer() != null) {
            port = context.getWebServer().getPort();
        }
        String url = "http://127.0.0.1:" + port + "/";
        log.info("Live2D 模型浏览器已启动：{}", url);
        if (!openBrowser) {
            return;
        }
        try {
            if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)) {
                Desktop.getDesktop().browse(URI.create(url));
            } else {
                new ProcessBuilder("rundll32", "url.dll,FileProtocolHandler", url).start();
            }
        } catch (Exception e) {
            log.warn("自动打开浏览器失败，请手动访问 {}", url);
        }
    }
}
