package ru.spbstu.clothesadvisor.healthcheck;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

/**
 * REST-контроллер для проверки состояния приложения.
 *
 * @RestController означает, что результат метода сразу сериализуется в HTTP body,
 * а не ищет HTML-view. Endpoint должен быть доступен всегда и без авторизации.
 */
@RestController
@RequestMapping("/healthcheck")
public class HealthCheckController {

    @Value("${authors}")
    private String authorsRaw;

    @GetMapping
    public ResponseEntity<Map<String, Object>> healthCheck() {
        // ResponseEntity явно задаёт успешный HTTP 200 и JSON-тело ответа.
        List<String> authors = Arrays.asList(authorsRaw.split(","));
        return ResponseEntity.ok(Map.of(
                "status", "UP",
                "timestamp", LocalDateTime.now().toString(),
                "service", "Clothes Advisor Bot",
                "authors", authors
        ));
    }
}
