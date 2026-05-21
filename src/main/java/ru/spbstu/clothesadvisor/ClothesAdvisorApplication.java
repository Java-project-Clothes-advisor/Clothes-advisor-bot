package ru.spbstu.clothesadvisor;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import ru.spbstu.clothesadvisor.config.AppConfig;
import ru.spbstu.clothesadvisor.config.TomcatServer;

/**
 * Точка входа приложения.
 *
 * Корневой Spring Context создаётся вручную,
 * HTTP-сервер Tomcat запускается отдельным компонентом, Telegram polling стартует после него.
 */
public class ClothesAdvisorApplication {

    private static final Logger log = LoggerFactory.getLogger(ClothesAdvisorApplication.class);

    public static void main(String[] args) throws Exception {
        log.info("Starting Clothes Advisor Bot...");

        var context = new AnnotationConfigApplicationContext(AppConfig.class);
        context.registerShutdownHook();

        // HTTP endpoints нужны независимо от Telegram-бота: /healthcheck доступен даже без авторизации.
        TomcatServer tomcatServer = context.getBean(TomcatServer.class);
        tomcatServer.start();

        // Long polling запускаем после инициализации БД и HTTP-части, чтобы бот сразу был готов к командам.
        var botRunner = context.getBean(ru.spbstu.clothesadvisor.handler.BotRunner.class);
        botRunner.start();

        log.info("Clothes Advisor Bot started successfully.");
        Thread.currentThread().join();
    }
}
