package ru.spbstu.clothesadvisor.handler;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.telegram.telegrambots.bots.TelegramLongPollingBot;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;
import org.telegram.telegrambots.meta.api.objects.Update;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.InlineKeyboardMarkup;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.ReplyKeyboardMarkup;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.buttons.InlineKeyboardButton;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.buttons.KeyboardRow;
import org.telegram.telegrambots.meta.exceptions.TelegramApiException;
import ru.spbstu.clothesadvisor.common.entity.User;
import ru.spbstu.clothesadvisor.common.repository.UserRepository;
import ru.spbstu.clothesadvisor.profile.ProfileModule;
import ru.spbstu.clothesadvisor.recommendation.OutfitRecommendationModule;
import ru.spbstu.clothesadvisor.user.UserDeletionService;
import ru.spbstu.clothesadvisor.wardrobe.WardrobeModule;
import ru.spbstu.clothesadvisor.weather.WeatherModule;

import java.util.List;

@Component
public class ClothesAdvisorBot extends TelegramLongPollingBot {

    private static final Logger log = LoggerFactory.getLogger(ClothesAdvisorBot.class);

    private final String botUsername;
    private final UserRepository userRepository;
    private final ProfileModule profileModule;
    private final WardrobeModule wardrobeModule;
    private final WeatherModule weatherModule;
    private final OutfitRecommendationModule recommendationModule;
    private final UserDeletionService userDeletionService;
    private final UserStateManager stateManager;

    public ClothesAdvisorBot(
            @Value("${telegram.bot.token}") String botToken,
            @Value("${telegram.bot.username}") String botUsername,
            UserRepository userRepository,
            ProfileModule profileModule,
            WardrobeModule wardrobeModule,
            WeatherModule weatherModule,
            OutfitRecommendationModule recommendationModule,
            UserDeletionService userDeletionService,
            UserStateManager stateManager) {
        super(botToken);
        this.botUsername = botUsername;
        this.userRepository = userRepository;
        this.profileModule = profileModule;
        this.wardrobeModule = wardrobeModule;
        this.weatherModule = weatherModule;
        this.recommendationModule = recommendationModule;
        this.userDeletionService = userDeletionService;
        this.stateManager = stateManager;
    }

    @Override
    public String getBotUsername() {
        return botUsername;
    }

    @Override
    public void onUpdateReceived(Update update) {
        try {
            // Telegram присылает либо обычное сообщение, либо callback от inline-кнопки.
            if (update.hasMessage()) {
                handleMessage(update);
            } else if (update.hasCallbackQuery()) {
                handleCallbackQuery(update);
            }
        } catch (Exception e) {
            log.error("Error processing update {}", update.getUpdateId(), e);
        }
    }

    private void handleMessage(Update update) {
        var message = update.getMessage();
        long chatId = message.getChatId();
        String username = message.getFrom().getUserName();

        // /start и /help доступны до профиля: без них пользователь не сможет войти в сценарий настройки.
        if (message.hasText() && message.getText().startsWith("/start")) {
            handleStart(chatId, username);
            return;
        }

        if (message.hasText() && isHelpRequest(message.getText())) {
            sendHelp(chatId);
            return;
        }

        if (!ensureUserExists(chatId)) {
            // Запись users создаётся только через /start, чтобы все дальнейшие таблицы имели внешний ключ.
            sendText(chatId, "Сначала нажмите /start.");
            return;
        }

        String rawText = message.hasText() ? message.getText().trim() : "";
        String command = message.hasText() ? normalizedCommand(rawText) : "";
        // Большинство команд требуют профиль, чтобы рекомендации не строились без пола и активностей.
        if (!command.equals("/profile") && !command.equals("/deleteprofile") && !profileModule.isProfileComplete(chatId)) {
            sendText(chatId, "Сначала заполните профиль: нажмите /profile и выберите пол и активности.");
            return;
        }

        if (message.hasLocation()) {
            // Геопозиция может прийти не текстом, поэтому обрабатывается до проверки text-команд.
            weatherModule.handleLocation(chatId, message.getLocation(), this);
            return;
        }

        if (!message.hasText()) {
            sendText(chatId, """
                    Формат не для разбора.
                    
                    Отправьте команду, текстовый вопрос через /ask или геопозицию для погоды.
                    """);
            return;
        }

        String text = message.getText().trim();
        UserState state = stateManager.getState(chatId);

        if (command.equals("/profile")) {
            profileModule.startProfileSetup(chatId, this);
        } else if (command.equals("/deleteprofile")) {
            requestProfileDeletion(chatId);
        } else if (command.equals("/sendlocation")) {
            weatherModule.requestLocation(chatId, this);
        } else if (command.equals("/getweather")) {
            // /getweather Санкт-Петербург не меняет сохранённый город, а делает разовый запрос погоды.
            String city = commandArgument(text);
            if (city.isBlank()) {
                weatherModule.getWeather(chatId, this);
            } else {
                weatherModule.getWeatherForCity(chatId, city, this);
            }
        } else if (command.equals("/addclothingelement")) {
            wardrobeModule.startAddItem(chatId, this);
        } else if (command.equals("/getwardrobe")) {
            wardrobeModule.showWardrobe(chatId, this);
        } else if (command.equals("/deleteclothingelement")) {
            wardrobeModule.startDeleteItem(chatId, this);
        } else if (command.equals("/recommendwardrobe")) {
            // Без аргументов показываем меню даты, с аргументами сразу продолжаем сценарий рекомендации.
            if (commandArgument(text).isBlank()) {
                recommendationModule.startRecommendationMenu(chatId, true, this);
            } else {
                recommendationModule.recommendFromWardrobe(chatId, text, this);
            }
        } else if (command.equals("/recommendshopping")) {
            recommendationModule.recommendShopping(chatId, this);
        } else if (command.equals("/recommend")) {
            // Обычная рекомендация не использует гардероб, но всё равно учитывает профиль, погоду и активность.
            if (commandArgument(text).isBlank()) {
                recommendationModule.startRecommendationMenu(chatId, false, this);
            } else {
                recommendationModule.recommend(chatId, text, this);
            }
        } else if (command.equals("/history")) {
            recommendationModule.showHistory(chatId, this);
        } else if (command.equals("/ask")) {
            // Свободные вопросы явно отделены от команд, чтобы случайный текст не уходил в нейронку без намерения пользователя.
            String question = text.length() > 4 ? text.substring(4).trim() : "";
            if (question.isBlank()) {
                sendText(chatId, "Напишите вопрос после /ask. Например: /ask Что надеть в дождливую погоду?");
            } else {
                recommendationModule.handleFreeQuestion(chatId, question, this);
            }
        } else if (state != UserState.IDLE) {
            routeByState(chatId, text, state);
        } else {
            sendText(chatId, "Команда не найдена. Нажмите Помощь или используйте /help. Вопросы в свободной форме пишите через /ask.");
        }
    }

    private void routeByState(long chatId, String text, UserState state) {
        // Если пользователь находится в многошаговом сценарии, обычный текст продолжаем трактовать как следующий шаг.
        switch (state) {
            case AWAITING_CITY -> weatherModule.handleCityInput(chatId, text, this);
            case AWAITING_GENDER, AWAITING_ACTIVITY -> profileModule.handleInput(chatId, text, this);
            case AWAITING_WARDROBE_CATEGORY, AWAITING_WARDROBE_COLOR,
                    AWAITING_WARDROBE_SEASON, AWAITING_WARDROBE_LAYER_CATEGORY -> wardrobeModule.handleInput(chatId, text, this);
            case AWAITING_DELETE_INDEX -> wardrobeModule.handleDeleteInput(chatId, text, this);
            case AWAITING_DELETE_PROFILE_CONFIRM -> sendText(chatId, "Подтвердите удаление профиля кнопкой.");
            default -> sendText(chatId, "Команда не найдена. Нажмите Помощь или используйте /help.");
        }
    }

    private void handleCallbackQuery(Update update) {
        var query = update.getCallbackQuery();
        long chatId = query.getMessage().getChatId();
        String data = query.getData();

        answerCallback(query.getId());

        if (!ensureUserExists(chatId)) {
            return;
        }

        // Кнопки настройки профиля и удаления профиля разрешены даже при неполном профиле.
        boolean setupCallback = data.startsWith("gender:")
                || data.startsWith("activity:")
                || data.equals("profile_done")
                || data.startsWith("profile_delete:");
        if (!setupCallback && !profileModule.isProfileComplete(chatId)) {
            sendText(chatId, "Сначала заполните профиль: /profile.");
            return;
        }

        if (data.startsWith("gender:")) {
            profileModule.handleGenderCallback(chatId, data, this);
        } else if (data.equals("profile_delete:confirm")) {
            deleteProfile(chatId);
        } else if (data.equals("profile_delete:cancel")) {
            stateManager.resetState(chatId);
            sendText(chatId, "Удаление профиля отменено.");
        } else if (data.startsWith("activity:")) {
            profileModule.handleActivityCallback(chatId, data, this);
        } else if (data.startsWith("wardrobe_season:")) {
            wardrobeModule.handleSeasonCallback(chatId, data, this);
        } else if (data.startsWith("wardrobe_category:")) {
            wardrobeModule.handleLayerCategoryCallback(chatId, data, this);
        } else if (data.startsWith("category:")) {
            wardrobeModule.handleCategoryCallback(chatId, data, this);
        } else if (data.startsWith("color:")) {
            wardrobeModule.handleColorCallback(chatId, data, this);
        } else if (data.startsWith("season:")) {
            wardrobeModule.handleSeasonCallback(chatId, data, this);
        } else if (data.startsWith("delete:")) {
            wardrobeModule.handleDeleteCallback(chatId, data, this);
        } else if (data.equals("profile_done")) {
            profileModule.finishSetup(chatId, this);
        } else if (data.startsWith("rec:")) {
            // rec содержит тип рекомендации, дату и выбранную активность: rec:{general|wardrobe}:{date}:{activity}.
            recommendationModule.handleRecommendationActivityCallback(chatId, data, this);
        } else if (data.equals("recommend:today")) {
            recommendationModule.recommend(chatId, "/recommend today", this);
        } else if (data.equals("recommend:tomorrow")) {
            recommendationModule.recommend(chatId, "/recommend tomorrow", this);
        } else if (data.equals("recommend:date")) {
            sendText(chatId, "Введите дату так: /recommend date ДД.ММ. Например: /recommend date 22.05");
        } else if (data.equals("recommendwardrobe:today")) {
            recommendationModule.recommendFromWardrobe(chatId, "/recommendwardrobe today", this);
        } else if (data.equals("recommendwardrobe:tomorrow")) {
            recommendationModule.recommendFromWardrobe(chatId, "/recommendwardrobe tomorrow", this);
        } else if (data.equals("recommendwardrobe:date")) {
            sendText(chatId, "Введите дату так: /recommendwardrobe date ДД.ММ. Например: /recommendwardrobe date 22.05");
        }
    }

    private void answerCallback(String callbackQueryId) {
        try {
            // Telegram ждёт короткий ответ на callback, иначе у пользователя остаётся индикатор загрузки на кнопке.
            var answer = new org.telegram.telegrambots.meta.api.methods.AnswerCallbackQuery();
            answer.setCallbackQueryId(callbackQueryId);
            execute(answer);
        } catch (TelegramApiException e) {
            log.error("Failed to answer callback", e);
        }
    }

    private void handleStart(long chatId, String username) {
        boolean isNew = userRepository.findByChatId(chatId).isEmpty();
        if (isNew) {
            // chatId используем как первичный ключ: он стабилен для диалога пользователя с ботом.
            userRepository.save(new User(chatId, username));
            sendText(chatId, """
                    Привет! Это Clothes Advisor Bot.

                    Начните с /profile. После настройки профиля нажмите Помощь или /help, чтобы увидеть команды.
                    """);
        } else {
            sendText(chatId, "С возвращением. Нажмите Помощь или используйте /help, чтобы увидеть команды.");
        }
    }

    private void sendHelp(long chatId) {
        SendMessage msg = SendMessage.builder()
                .chatId(String.valueOf(chatId))
                .text("""
                        *Помощь Clothes Advisor Bot*

                        *Профиль*
                        /profile - создать или изменить профиль
                        /deleteprofile - удалить свой профиль в этом боте

                        *Погода*
                        /sendlocation - указать город или отправить геопозицию
                        /getweather - показать текущую погоду
                        /getweather город - показать погоду в указанном городе

                        *Гардероб*
                        /addclothingelement - добавить вещь
                        /getwardrobe - показать гардероб
                        /deleteclothingelement - удалить вещь

                        *Рекомендации*
                        /recommend - выбрать дату и активность для рекомендации
                        /recommend today - рекомендация на сегодня
                        /recommend tomorrow - рекомендация на завтра
                        /recommend date ДД.ММ - рекомендация на выбранную дату
                        /recommendwardrobe - образ из вашего гардероба
                        /recommendshopping - совет для покупки одежды
                        /history - история рекомендаций

                        *Вопрос стилисту*
                        /ask ваш вопрос - вопрос в свободной форме
                        Например: /ask Что надеть в дождливую погоду?

                        *Ограничения*
                        В гардеробе может быть максимум 100 активных вещей.
                        До заполнения профиля доступны только /start, /profile и /help.
                        Точный прогноз погоды доступен только на ближайшие 5 дней. Для более дальних дат бот ориентируется примерно по сезону.
                        """)
                .parseMode("Markdown")
                .replyMarkup(quickRecommendationKeyboard())
                .build();
        try {
            execute(msg);
        } catch (TelegramApiException e) {
            log.error("Failed to send help to {}", chatId, e);
        }
    }

    private InlineKeyboardMarkup quickRecommendationKeyboard() {
        // В help оставлены только частые быстрые действия; произвольная дата вводится текстовой командой.
        var today = InlineKeyboardButton.builder().text("Рекомендация сегодня").callbackData("recommend:today").build();
        var tomorrow = InlineKeyboardButton.builder().text("Рекомендация завтра").callbackData("recommend:tomorrow").build();
        var wardrobeToday = InlineKeyboardButton.builder().text("Гардероб сегодня").callbackData("recommendwardrobe:today").build();
        var wardrobeTomorrow = InlineKeyboardButton.builder().text("Гардероб завтра").callbackData("recommendwardrobe:tomorrow").build();
        return InlineKeyboardMarkup.builder()
                .keyboard(List.of(
                        List.of(today),
                        List.of(tomorrow),
                        List.of(wardrobeToday),
                        List.of(wardrobeTomorrow)))
                .build();
    }

    private void requestProfileDeletion(long chatId) {
        stateManager.setState(chatId, UserState.AWAITING_DELETE_PROFILE_CONFIRM);

        // Удаление профиля необратимо для данных бота, поэтому команда требует отдельного подтверждения.
        var confirm = InlineKeyboardButton.builder()
                .text("Да, удалить профиль")
                .callbackData("profile_delete:confirm")
                .build();
        var cancel = InlineKeyboardButton.builder()
                .text("Отмена")
                .callbackData("profile_delete:cancel")
                .build();

        SendMessage msg = SendMessage.builder()
                .chatId(String.valueOf(chatId))
                .text("""
                        Удалить ваш профиль в этом боте?

                        Будут удалены профиль, активности, гардероб и история рекомендаций. Telegram-аккаунт и чат не удаляются.
                        """)
                .replyMarkup(InlineKeyboardMarkup.builder().keyboardRow(List.of(confirm, cancel)).build())
                .build();
        try {
            execute(msg);
        } catch (TelegramApiException e) {
            log.error("Failed to send profile deletion confirmation to {}", chatId, e);
            sendText(chatId, "Не удалось показать подтверждение удаления профиля.");
        }
    }

    private void deleteProfile(long chatId) {
        UserDeletionService.DeletionResult result = userDeletionService.deleteUserData(chatId);
        stateManager.resetState(chatId);
        if (!result.deleted()) {
            sendText(chatId, "Профиль в этом боте уже удалён. Чтобы начать заново, нажмите /start.");
            return;
        }

        sendText(chatId, """
                Профиль в этом боте удалён.

                Удалены ваши настройки, активности, гардероб и история рекомендаций.
                Telegram-аккаунт и чат не тронуты.

                Чтобы начать заново, нажмите /start.
                """);
    }

    private boolean isHelpRequest(String text) {
        String value = text == null ? "" : text.trim();
        return value.equalsIgnoreCase("/help")
                || value.equalsIgnoreCase("help")
                || value.equalsIgnoreCase("помощь")
                || value.equalsIgnoreCase("меню");
    }

    private String normalizedCommand(String text) {
        // Поддерживаем оба варианта команд: /delete_clothing_element и /deleteclothingelement.
        String firstToken = text.strip().split("\\s+", 2)[0].toLowerCase();
        return firstToken.replace("_", "");
    }

    private String commandArgument(String text) {
        String[] parts = text.strip().split("\\s+", 2);
        return parts.length == 2 ? parts[1].trim() : "";
    }

    private boolean ensureUserExists(long chatId) {
        return userRepository.findByChatId(chatId).isPresent();
    }

    public void sendText(long chatId, String text) {
        SendMessage msg = SendMessage.builder()
                .chatId(String.valueOf(chatId))
                .text(text)
                .parseMode("Markdown")
                .replyMarkup(mainMenuKeyboard())
                .build();
        try {
            execute(msg);
        } catch (TelegramApiException e) {
            log.error("Failed to send message to {}", chatId, e);
        }
    }

    private ReplyKeyboardMarkup mainMenuKeyboard() {
        KeyboardRow row = new KeyboardRow();
        row.add("Помощь");
        return ReplyKeyboardMarkup.builder()
                .keyboard(List.of(row))
                .resizeKeyboard(true)
                .selective(false)
                .build();
    }
}
