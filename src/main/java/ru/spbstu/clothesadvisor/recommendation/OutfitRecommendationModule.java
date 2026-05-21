package ru.spbstu.clothesadvisor.recommendation;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.InlineKeyboardMarkup;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.buttons.InlineKeyboardButton;
import org.telegram.telegrambots.meta.exceptions.TelegramApiException;
import ru.spbstu.clothesadvisor.common.entity.OutfitRecommendation;
import ru.spbstu.clothesadvisor.common.entity.User;
import ru.spbstu.clothesadvisor.common.entity.UserActivity;
import ru.spbstu.clothesadvisor.common.entity.UserProfile;
import ru.spbstu.clothesadvisor.common.entity.WardrobeItem;
import ru.spbstu.clothesadvisor.common.repository.OutfitRecommendationRepository;
import ru.spbstu.clothesadvisor.common.repository.UserActivityRepository;
import ru.spbstu.clothesadvisor.common.repository.UserProfileRepository;
import ru.spbstu.clothesadvisor.common.repository.UserRepository;
import ru.spbstu.clothesadvisor.handler.ClothesAdvisorBot;
import ru.spbstu.clothesadvisor.llm.LLMSolverModule;
import ru.spbstu.clothesadvisor.profile.ProfileModule;
import ru.spbstu.clothesadvisor.wardrobe.WardrobeModule;
import ru.spbstu.clothesadvisor.weather.WeatherModule;

import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;

@Component
public class OutfitRecommendationModule {

    private static final Logger log = LoggerFactory.getLogger(OutfitRecommendationModule.class);
    // Явный часовой пояс нужен, чтобы today/tomorrow не зависели от локали Docker-контейнера.
    private static final ZoneId BOT_ZONE = ZoneId.of("Europe/Moscow");

    private final ProfileModule profileModule;
    private final WeatherModule weatherModule;
    private final WardrobeModule wardrobeModule;
    private final LLMSolverModule llmSolverModule;
    private final UserProfileRepository profileRepository;
    private final OutfitRecommendationRepository recommendationRepository;
    private final UserRepository userRepository;
    private final UserActivityRepository userActivityRepository;

    public OutfitRecommendationModule(ProfileModule profileModule,
                                      WeatherModule weatherModule,
                                      WardrobeModule wardrobeModule,
                                      LLMSolverModule llmSolverModule,
                                      UserProfileRepository profileRepository,
                                      OutfitRecommendationRepository recommendationRepository,
                                      UserRepository userRepository,
                                      UserActivityRepository userActivityRepository) {
        this.profileModule = profileModule;
        this.weatherModule = weatherModule;
        this.wardrobeModule = wardrobeModule;
        this.llmSolverModule = llmSolverModule;
        this.profileRepository = profileRepository;
        this.recommendationRepository = recommendationRepository;
        this.userRepository = userRepository;
        this.userActivityRepository = userActivityRepository;
    }

    public void recommend(long chatId, String command, ClothesAdvisorBot bot) {
        askActivityForRecommendation(chatId, command, false, bot);
    }

    public void recommendFromWardrobe(long chatId, String command, ClothesAdvisorBot bot) {
        askActivityForRecommendation(chatId, command, true, bot);
    }

    public void startRecommendationMenu(long chatId, boolean wardrobeBased, ClothesAdvisorBot bot) {
        String prefix = wardrobeBased ? "recommendwardrobe" : "recommend";
        // Один метод обслуживает два сценария: общую рекомендацию и рекомендацию из гардероба.
        var today = InlineKeyboardButton.builder().text("Сегодня").callbackData(prefix + ":today").build();
        var tomorrow = InlineKeyboardButton.builder().text("Завтра").callbackData(prefix + ":tomorrow").build();
        var date = InlineKeyboardButton.builder().text("Выбрать дату").callbackData(prefix + ":date").build();

        SendMessage msg = SendMessage.builder()
                .chatId(String.valueOf(chatId))
                .text(wardrobeBased
                        ? "Выберите дату для образа из гардероба:"
                        : "Выберите дату для рекомендации:")
                .replyMarkup(InlineKeyboardMarkup.builder()
                        .keyboard(List.of(List.of(today, tomorrow), List.of(date)))
                        .build())
                .build();
        try {
            bot.execute(msg);
        } catch (TelegramApiException e) {
            bot.sendText(chatId, "Не удалось показать меню рекомендаций.");
        }
    }

    public void askActivityForRecommendation(long chatId, String command, boolean wardrobeBased, ClothesAdvisorBot bot) {
        LocalDate targetDate;
        try {
            targetDate = parseDate(command);
        } catch (InvalidRecommendationDateException e) {
            bot.sendText(chatId, "Такой даты нет. Введите дату в формате /recommend date ДД.ММ. Например: /recommend date 22.05");
            return;
        }

        // Активность выбирается из профиля, чтобы рекомендация соответствовала реальным сценариям пользователя.
        List<UserActivity> activities = userActivityRepository.findByUserChatId(chatId);
        if (activities.isEmpty()) {
            bot.sendText(chatId, "Сначала выберите активности в профиле: /profile.");
            return;
        }

        List<List<InlineKeyboardButton>> rows = new ArrayList<>();
        String type = wardrobeBased ? "wardrobe" : "general";
        for (UserActivity userActivity : activities) {
            String activity = userActivity.getActivity().getActivityName();
            rows.add(List.of(InlineKeyboardButton.builder()
                    .text(profileModule.translateActivity(activity))
                    .callbackData("rec:" + type + ":" + targetDate + ":" + activity)
                    .build()));
        }

        SendMessage msg = SendMessage.builder()
                .chatId(String.valueOf(chatId))
                .text("Выберите активность для рекомендации:")
                .replyMarkup(InlineKeyboardMarkup.builder().keyboard(rows).build())
                .build();
        try {
            bot.execute(msg);
        } catch (TelegramApiException e) {
            bot.sendText(chatId, "Не удалось показать выбор активности.");
        }
    }

    public void handleRecommendationActivityCallback(long chatId, String data, ClothesAdvisorBot bot) {
        // Callback собирается в askActivityForRecommendation и несёт все данные, нужные для финального запроса.
        String[] parts = data.split(":", 4);
        if (parts.length < 4) {
            bot.sendText(chatId, "Не удалось распознать выбор активности.");
            return;
        }

        LocalDate targetDate = LocalDate.parse(parts[2]);
        String activity = parts[3];
        if ("wardrobe".equals(parts[1])) {
            generateWardrobeRecommendation(chatId, targetDate, activity, bot);
        } else {
            generateGeneralRecommendation(chatId, targetDate, activity, bot);
        }
    }

    public void recommendShopping(long chatId, ClothesAdvisorBot bot) {
        List<WardrobeItem> items = wardrobeModule.getActiveItems(chatId);
        // Даже пустой гардероб отправляем как явный контекст, чтобы нейронка дала базовый список покупок.
        String wardrobeSummary = items.isEmpty()
                ? "Гардероб пуст"
                : buildWardrobeSummary(items);

        bot.sendText(chatId, "Анализирую ваш гардероб...");

        String prompt = String.format("""
                Пользователь просит рекомендации по покупкам для гардероба.

                Текущий гардероб:
                %s

                Проанализируй гардероб и порекомендуй, какие вещи стоит купить, чтобы гардероб стал более универсальным.
                Ориентируйся на полноценные образы по категориям: базовый слой, промежуточный слой, верхняя одежда, низ, обувь, головные уборы и аксессуары.
                Учитывай сочетания цветов по кругу Иттена: комплементарные, аналоговые и нейтральные сочетания.
                Дай конкретные рекомендации с объяснением.
                """, wardrobeSummary);

        String response = llmSolverModule.ask(systemPrompt(), prompt);
        bot.sendText(chatId, "*Рекомендации по покупкам*\n\n" + response);
    }

    public void handleFreeQuestion(long chatId, String question, ClothesAdvisorBot bot) {
        bot.sendText(chatId, "Думаю над ответом...");
        String response = llmSolverModule.ask(systemPrompt(), question);
        bot.sendText(chatId, response);
    }

    public void showHistory(long chatId, ClothesAdvisorBot bot) {
        List<OutfitRecommendation> history = recommendationRepository
                .findByUserChatIdOrderByCreatedAtDesc(chatId);

        if (history.isEmpty()) {
            bot.sendText(chatId, "История рекомендаций пуста.");
            return;
        }

        StringBuilder sb = new StringBuilder("*История рекомендаций:*\n\n");
        // В Telegram показываем краткую историю, чтобы сообщение не стало слишком длинным.
        int limit = Math.min(history.size(), 5);
        for (int i = 0; i < limit; i++) {
            OutfitRecommendation r = history.get(i);
            sb.append("*").append(i + 1).append(". ")
                    .append(r.getCreatedAt().toLocalDate()).append("*\n")
                    .append(r.getLlmResponse() != null
                            ? r.getLlmResponse().substring(0, Math.min(200, r.getLlmResponse().length())) + "..."
                            : "нет данных")
                    .append("\n\n");
        }
        bot.sendText(chatId, sb.toString());
    }

    private void generateGeneralRecommendation(long chatId, LocalDate targetDate, String activity, ClothesAdvisorBot bot) {
        UserProfile profile = profileRepository.findByChatId(chatId).orElse(null);
        if (profile == null || (profile.getCity() == null && profile.getLatitude() == null)) {
            // Без местоположения нельзя получить погоду, а значит рекомендация будет слишком общей.
            bot.sendText(chatId, "Сначала укажите город или геопозицию: /sendlocation");
            return;
        }

        bot.sendText(chatId, "Формирую рекомендацию...");

        try {
            WeatherModule.WeatherData weather = weatherForDate(profile, targetDate);
            String profileSummary = profileModule.getProfileSummary(chatId);
            // В обычном сценарии гардероб намеренно не передаётся в prompt.
            String prompt = buildGeneralPrompt(profileSummary, weather, targetDate, activity);
            String response = llmSolverModule.ask(systemPrompt(), prompt);

            saveRecommendation(chatId, prompt, response, weather, null, targetDate);
            bot.sendText(chatId, "*Рекомендация одежды*\n\n" + response);
        } catch (Exception e) {
            log.error("Recommendation failed for chatId {}", chatId, e);
            bot.sendText(chatId, "Не удалось сформировать рекомендацию. Попробуйте позже.");
        }
    }

    private void generateWardrobeRecommendation(long chatId, LocalDate targetDate, String activity, ClothesAdvisorBot bot) {
        UserProfile profile = profileRepository.findByChatId(chatId).orElse(null);
        if (profile == null || (profile.getCity() == null && profile.getLatitude() == null)) {
            bot.sendText(chatId, "Сначала укажите город или геопозицию: /sendlocation");
            return;
        }

        List<WardrobeItem> items = wardrobeModule.getActiveItems(chatId);
        if (items.isEmpty()) {
            // Сценарий "из гардероба" не имеет смысла без хотя бы одной сохранённой вещи.
            bot.sendText(chatId, "Ваш гардероб пуст. Добавьте вещи командой /addclothingelement.");
            return;
        }

        bot.sendText(chatId, "Формирую образ из вашего гардероба...");

        try {
            WeatherModule.WeatherData weather = weatherForDate(profile, targetDate);
            String profileSummary = profileModule.getProfileSummary(chatId);
            String wardrobeSummary = buildWardrobeSummary(items);
            String prompt = buildWardrobePrompt(profileSummary, weather, wardrobeSummary, targetDate, activity);
            String response = llmSolverModule.ask(systemPrompt(), prompt);

            saveRecommendation(chatId, prompt, response, weather, items, targetDate);
            bot.sendText(chatId, "*Образ из вашего гардероба*\n\n" + response);
        } catch (Exception e) {
            log.error("Wardrobe recommendation failed for chatId {}", chatId, e);
            bot.sendText(chatId, "Не удалось сформировать рекомендацию. Попробуйте позже.");
        }
    }

    private WeatherModule.WeatherData weatherForDate(UserProfile profile, LocalDate date) throws Exception {
        long days = ChronoUnit.DAYS.between(today(), date);
        if (days == 0) {
            return weatherModule.fetchCurrentWeather(profile);
        }
        if (days > 0 && days <= 5) {
            return weatherModule.fetchWeatherForDate(profile, date);
        }
        // Бесплатный прогноз OpenWeatherMap короткий, поэтому дальние даты оцениваем по сезону.
        return seasonalWeather(date, profile);
    }

    private WeatherModule.WeatherData seasonalWeather(LocalDate date, UserProfile profile) {
        // Эти значения не претендуют на прогноз; они нужны как сезонный ориентир для дальних дат.
        String city = profile.getCity() != null ? profile.getCity() : "ваш город";
        int month = date.getMonthValue();
        if (month == 12 || month <= 2) {
            return new WeatherModule.WeatherData(-5, -10, 80, "ориентир на зимнюю погоду", 4, city);
        }
        if (month >= 3 && month <= 5) {
            return new WeatherModule.WeatherData(8, 5, 65, "ориентир на весеннюю погоду", 4, city);
        }
        if (month >= 6 && month <= 8) {
            return new WeatherModule.WeatherData(22, 22, 55, "ориентир на летнюю погоду", 3, city);
        }
        return new WeatherModule.WeatherData(7, 3, 75, "ориентир на осеннюю погоду", 5, city);
    }

    private LocalDate parseDate(String command) {
        String lower = command.toLowerCase();
        if (lower.contains("tomorrow") || lower.contains("завтра")) {
            return today().plusDays(1);
        }
        if (lower.contains("today") || lower.contains("сегодня")) {
            return today();
        }

        if (lower.contains("date") || lower.contains("дата")) {
            String[] parts = command.trim().split("\\s+");
            for (String part : parts) {
                if (part.matches("\\d{1,2}\\.\\d{1,2}(\\.\\d{4})?")) {
                    return parseExplicitDate(part);
                }
            }
            throw new InvalidRecommendationDateException();
        }
        return today();
    }

    private LocalDate parseExplicitDate(String value) {
        // Если год не указан, используем текущий московский год; некорректные даты отсекает LocalDate.
        String[] pieces = value.split("\\.");
        int year = pieces.length == 3
                ? Integer.parseInt(pieces[2])
                : today().getYear();
        try {
            return LocalDate.of(year, Integer.parseInt(pieces[1]), Integer.parseInt(pieces[0]));
        } catch (DateTimeException e) {
            throw new InvalidRecommendationDateException();
        }
    }

    private LocalDate today() {
        return LocalDate.now(BOT_ZONE);
    }

    private String buildGeneralPrompt(String profile, WeatherModule.WeatherData weather, LocalDate date, String activity) {
        return String.format("""
                Дата: %s
                Сезон: %s
                Город: %s
                Погода: %s, температура %.1f°C, ощущается как %.1f°C, ветер %.1f м/с, влажность %d%%
                Профиль пользователя: %s
                Выбранная активность: %s

                Порекомендуй подходящий образ одежды для этой даты и активности.
                Создай полноценный образ по категориям: базовый слой, промежуточный слой, верхняя одежда, низ, обувь, головные уборы и аксессуары.
                Не используй гардероб пользователя.
                Обязательно учитывай сезон по дате: если дата зимой, не советуй летнюю одежду даже при неточном прогнозе.
                Если точный прогноз недоступен, учитывай типичный климат указанного города и сезон.
                Учитывай сочетания цветов по кругу Иттена: комплементарные, аналоговые и нейтральные сочетания.
                Дай конкретные типы вещей, ткани, обувь и короткое объяснение.
                """,
                date, season(date), weather.cityName(), weather.description(), weather.temp(), weather.feelsLike(),
                weather.windSpeed(), weather.humidity(), profile, profileModule.translateActivity(activity));
    }

    private String buildWardrobePrompt(String profile, WeatherModule.WeatherData weather, String wardrobe,
                                       LocalDate date, String activity) {
        return String.format("""
                Дата: %s
                Сезон: %s
                Город: %s
                Погода: %s, температура %.1f°C, ветер %.1f м/с
                Профиль: %s
                Выбранная активность: %s

                Гардероб пользователя:
                %s

                Составь полноценный образ только из вещей, которые есть в гардеробе: базовый слой, промежуточный слой, верхняя одежда, низ, обувь, головные уборы и аксессуары.
                Если подходящих вещей для даты, сезона или активности не хватает, сначала предложи лучший возможный образ из имеющихся вещей, затем отдельным блоком "Что докупить" перечисли недостающие вещи.
                Обязательно учитывай сезон по дате: если дата зимой, не советуй летнюю одежду.
                Если точный прогноз недоступен, учитывай типичный климат указанного города и сезон.
                Учитывай сочетания цветов по кругу Иттена: комплементарные, аналоговые и нейтральные сочетания.
                """,
                date, season(date), weather.cityName(), weather.description(), weather.temp(), weather.windSpeed(),
                profile, profileModule.translateActivity(activity), wardrobe);
    }

    private String buildWardrobeSummary(List<WardrobeItem> items) {
        StringBuilder sb = new StringBuilder();
        // Список вещей передаём нейронке в простом текстовом виде, без внутренних id из базы.
        for (WardrobeItem item : items) {
            sb.append("- ").append(item.getCategory().getCategoryName());
            if (item.getColor() != null) {
                sb.append(", цвет: ").append(item.getColor().getColorName());
            }
            if (item.getSeason() != null) {
                sb.append(", сезон: ").append(item.getSeason().getSeasonName());
            }
            sb.append("\n");
        }
        return sb.toString();
    }

    private String season(LocalDate date) {
        int month = date.getMonthValue();
        if (month == 12 || month <= 2) {
            return "зима";
        }
        if (month >= 3 && month <= 5) {
            return "весна";
        }
        if (month >= 6 && month <= 8) {
            return "лето";
        }
        return "осень";
    }

    private String systemPrompt() {
        return """
                Ты персональный стилист-консультант. Отвечай на русском языке.
                Давай практичные и конкретные советы по одежде с учётом даты, сезона, погоды, активности и профиля пользователя.
                Собирай полноценный образ по категориям: базовый слой, промежуточный слой, верхняя одежда, низ, обувь, головные уборы и аксессуары.
                Учитывай сочетания цветов по кругу Иттена: комплементарные, аналоговые и нейтральные сочетания.
                Если дата зимняя, не предлагай летнюю одежду. Если дата летняя, не предлагай тяжёлую зимнюю одежду.
                """;
    }

    private void saveRecommendation(long chatId, String prompt, String response,
                                    WeatherModule.WeatherData weather, List<WardrobeItem> items,
                                    LocalDate recommendationDate) {
        try {
            // Сохраняем и промпт, и ответ: это позволяет объяснить, на каких входных данных строилась рекомендация.
            User user = userRepository.findByChatId(chatId).orElseThrow();
            OutfitRecommendation rec = new OutfitRecommendation();
            rec.setUser(user);
            rec.setUserPrompt(prompt);
            rec.setLlmResponse(response);
            rec.setWeatherTemp(weather.temp());
            rec.setRecommendationDate(recommendationDate);
            if (items != null) {
                rec.setItems(items);
            }
            recommendationRepository.save(rec);
        } catch (Exception e) {
            log.error("Failed to save recommendation", e);
        }
    }

    private static class InvalidRecommendationDateException extends RuntimeException {
    }
}
