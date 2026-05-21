package ru.spbstu.clothesadvisor.weather;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.hc.client5.http.classic.methods.HttpGet;
import org.apache.hc.client5.http.impl.classic.CloseableHttpClient;
import org.apache.hc.client5.http.impl.classic.HttpClients;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.telegram.telegrambots.meta.api.objects.Location;
import ru.spbstu.clothesadvisor.common.entity.UserProfile;
import ru.spbstu.clothesadvisor.common.repository.UserProfileRepository;
import ru.spbstu.clothesadvisor.handler.ClothesAdvisorBot;
import ru.spbstu.clothesadvisor.handler.UserState;
import ru.spbstu.clothesadvisor.handler.UserStateManager;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;

/**
 * Хранит местоположение пользователя и получает погоду из OpenWeatherMap.
 */
@Component
public class WeatherModule {

    private static final Logger log = LoggerFactory.getLogger(WeatherModule.class);

    @Value("${openweathermap.api.key}")
    private String apiKey;

    @Value("${openweathermap.base.url}")
    private String baseUrl;

    private final UserProfileRepository profileRepository;
    private final UserStateManager stateManager;
    private final ObjectMapper objectMapper;
    private final ru.spbstu.clothesadvisor.common.repository.UserRepository userRepository;

    public WeatherModule(UserProfileRepository profileRepository,
                         UserStateManager stateManager,
                         ObjectMapper objectMapper,
                         ru.spbstu.clothesadvisor.common.repository.UserRepository userRepository) {
        this.profileRepository = profileRepository;
        this.stateManager = stateManager;
        this.objectMapper = objectMapper;
        this.userRepository = userRepository;
    }

    public void requestLocation(long chatId, ClothesAdvisorBot bot) {
        // Следующее текстовое сообщение после /sendlocation считаем названием города.
        stateManager.setState(chatId, UserState.AWAITING_CITY);
        bot.sendText(chatId, "📍 Отправьте название города или геолокацию через скрепку (📎).");
    }

    public void handleLocation(long chatId, Location location, ClothesAdvisorBot bot) {
        UserProfile profile = getOrCreateProfile(chatId);
        profile.setLatitude(location.getLatitude().doubleValue());
        profile.setLongitude(location.getLongitude().doubleValue());
        // Координаты точнее города, поэтому при геолокации старое текстовое название сбрасываем.
        profile.setCity(null);
        profileRepository.save(profile);

        stateManager.resetState(chatId);
        getWeather(chatId, bot);
        bot.sendText(chatId, "✅ Геолокация сохранена! Используйте /get_weather для проверки.");
    }

    public void handleCityInput(long chatId, String city, ClothesAdvisorBot bot) {
        UserProfile profile = getOrCreateProfile(chatId);
        // При ручном вводе города координаты сбрасываются, чтобы источник местоположения был однозначным.
        profile.setCity(city);
        profile.setLatitude(null);
        profile.setLongitude(null);
        profileRepository.save(profile);

        stateManager.resetState(chatId);
        bot.sendText(chatId, "✅ Город сохранён: *" + city + "*");
    }

    public void getWeather(long chatId, ClothesAdvisorBot bot) {
        UserProfile profile = profileRepository.findByChatId(chatId).orElse(null);
        if (profile == null || (profile.getCity() == null && profile.getLatitude() == null)) {
            // Если город ещё не задан, сразу переводим пользователя в сценарий ввода местоположения.
            requestLocation(chatId, bot);
            return;
        }

        try {
            WeatherData weather = fetchCurrentWeather(profile);
            bot.sendText(chatId, formatWeather(weather));
        } catch (Exception e) {
            log.error("Failed to fetch weather for chatId {}", chatId, e);
            bot.sendText(chatId, "❌ Не удалось получить данные о погоде. Попробуйте позже.");
        }
    }

    public void getWeatherForCity(long chatId, String city, ClothesAdvisorBot bot) {
        UserProfile profile = new UserProfile();
        profile.setCity(city);

        try {
            // Разовый запрос по городу не перезаписывает сохранённый город пользователя.
            WeatherData weather = fetchCurrentWeather(profile);
            bot.sendText(chatId, formatWeather(weather));
        } catch (Exception e) {
            log.error("Failed to fetch weather for chatId {} and city {}", chatId, city, e);
            bot.sendText(chatId, "Не удалось найти погоду для города: " + city + ". Проверьте название города.");
        }
    }

    public WeatherData fetchCurrentWeather(UserProfile profile) throws Exception {
        String url = buildWeatherUrl("/weather", profile);
        return parseWeatherResponse(httpGet(url));
    }

    public WeatherData fetchWeatherForDate(UserProfile profile, LocalDate date) throws Exception {
        // В бесплатном прогнозе OpenWeatherMap доступны интервалы на ближайшие несколько дней.
        String url = buildWeatherUrl("/forecast", profile);
        String json = httpGet(url);
        JsonNode root = objectMapper.readTree(json);
        JsonNode list = root.get("list");

        // Берём первый прогнозный слот нужной даты: для одежды важнее дневной ориентир, чем точная минута.
        for (JsonNode entry : list) {
            String dt = entry.get("dt_txt").asText();
            if (dt.startsWith(date.toString())) {
                return parseWeatherNode(entry);
            }
        }
        // Если API не вернул нужный день, отдаём ближайший прогноз вместо пустого ответа.
        return parseWeatherNode(list.get(0));
    }

    private String buildWeatherUrl(String endpoint, UserProfile profile) throws Exception {
        StringBuilder url = new StringBuilder(baseUrl).append(endpoint).append("?");
        if (profile.getCity() != null) {
            // Название города кодируем, чтобы пробелы и русские буквы корректно попали в URL.
            url.append("q=").append(URLEncoder.encode(profile.getCity(), StandardCharsets.UTF_8));
        } else {
            url.append("lat=").append(profile.getLatitude()).append("&lon=").append(profile.getLongitude());
        }
        url.append("&appid=").append(apiKey).append("&units=metric&lang=ru");
        return url.toString();
    }

    private String httpGet(String url) throws Exception {
        try (CloseableHttpClient client = HttpClients.createDefault()) {
            HttpGet request = new HttpGet(url);
            return client.execute(request, response -> {
                if (response.getCode() != 200) {
                    throw new RuntimeException("OpenWeatherMap returned " + response.getCode());
                }
                return new String(response.getEntity().getContent().readAllBytes(), StandardCharsets.UTF_8);
            });
        }
    }

    private WeatherData parseWeatherResponse(String json) throws Exception {
        JsonNode root = objectMapper.readTree(json);
        return parseWeatherNode(root);
    }

    private WeatherData parseWeatherNode(JsonNode node) {
        // WeatherData — компактная модель только с теми полями, которые нужны рекомендациям и выводу пользователю.
        double temp = node.path("main").path("temp").asDouble();
        double feelsLike = node.path("main").path("feels_like").asDouble();
        int humidity = node.path("main").path("humidity").asInt();
        String description = node.path("weather").get(0).path("description").asText();
        double windSpeed = node.path("wind").path("speed").asDouble();
        String cityName = node.has("name") ? node.path("name").asText() : "Ваш город";
        return new WeatherData(temp, feelsLike, humidity, description, windSpeed, cityName);
    }

    private String formatWeather(WeatherData w) {
        return String.format("""
                🌤 *Погода в %s*
                
                🌡 Температура: %.1f°C (ощущается как %.1f°C)
                💧 Влажность: %d%%
                💨 Ветер: %.1f м/с
                ☁️ %s
                """,
                w.cityName(), w.temp(), w.feelsLike(), w.humidity(), w.windSpeed(),
                capitalize(w.description()));
    }

    private String capitalize(String s) {
        if (s == null || s.isEmpty()) return s;
        return s.substring(0, 1).toUpperCase() + s.substring(1);
    }

    private UserProfile getOrCreateProfile(long chatId) {
        return profileRepository.findByChatId(chatId).orElseGet(() -> {
            var user = userRepository.findByChatId(chatId).orElseThrow();
            UserProfile p = new UserProfile();
            p.setUser(user);
            return p;
        });
    }

    public record WeatherData(
            double temp,
            double feelsLike,
            int humidity,
            String description,
            double windSpeed,
            String cityName
    ) {}
}
