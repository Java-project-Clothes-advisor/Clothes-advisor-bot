package ru.spbstu.clothesadvisor.handler;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.telegram.telegrambots.meta.TelegramBotsApi;
import org.telegram.telegrambots.meta.exceptions.TelegramApiException;
import org.telegram.telegrambots.updatesreceivers.DefaultBotSession;

@Component
public class BotRunner {

    private static final Logger log = LoggerFactory.getLogger(BotRunner.class);

    private final ClothesAdvisorBot bot;

    public BotRunner(ClothesAdvisorBot bot) {
        this.bot = bot;
    }

    public void start() {
        try {
            TelegramBotsApi botsApi = new TelegramBotsApi(DefaultBotSession.class);
            botsApi.registerBot(bot);
            log.info("Telegram bot registered successfully");
        } catch (TelegramApiException e) {
            log.error("Failed to register Telegram bot", e);
            throw new RuntimeException("Failed to start Telegram bot", e);
        }
    }
}
