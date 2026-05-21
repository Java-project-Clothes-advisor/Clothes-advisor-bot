package ru.spbstu.clothesadvisor.admin;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import ru.spbstu.clothesadvisor.common.entity.User;
import ru.spbstu.clothesadvisor.common.repository.AdminApiKeyRepository;
import ru.spbstu.clothesadvisor.common.repository.UserRepository;
import ru.spbstu.clothesadvisor.user.UserDeletionService;

import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;

/**
 * REST-контроллер для админских HTTP-операций.
 *
 * Базовый path /users задаётся через @RequestMapping, а конкретные операции
 * разделяются HTTP-методами: GET читает список, DELETE удаляет данные пользователя в боте.
 */
@RestController
@RequestMapping("/users")
public class AdminController {

    private final AdminApiKeyRepository adminApiKeyRepository;
    private final UserRepository userRepository;
    private final UserDeletionService userDeletionService;

    public AdminController(AdminApiKeyRepository adminApiKeyRepository,
                           UserRepository userRepository,
                           UserDeletionService userDeletionService) {
        this.adminApiKeyRepository = adminApiKeyRepository;
        this.userRepository = userRepository;
        this.userDeletionService = userDeletionService;
    }

    @GetMapping
    public ResponseEntity<?> listUsers(
            @RequestHeader(value = "Authorization", required = false) String authHeader) {

        // REST-авторизация здесь ручная: проверяем Bearer token из HTTP header Authorization.
        if (!isAuthorized(authHeader)) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(Map.of("error", "Unauthorized. Provide Authorization: Bearer <API_KEY>"));
        }

        List<User> users = userRepository.findAll();
        // Наружу отдаём только безопасные поля, без профиля, гардероба и истории рекомендаций.
        List<Map<String, Object>> result = users.stream()
                .map(u -> Map.<String, Object>of(
                        "chat_id", u.getChatId(),
                        "telegram_username", u.getTelegramUsername() != null ? u.getTelegramUsername() : "",
                        "created_at", u.getCreatedAt().toString()
                ))
                .toList();

        return ResponseEntity.ok(Map.of(
                "total", result.size(),
                "users", result
        ));
    }

    @DeleteMapping("/{chatId}")
    public ResponseEntity<?> deleteUser(
            @PathVariable("chatId") Long chatId,
            @RequestHeader(value = "Authorization", required = false) String authHeader) {

        // Удаление через HTTP доступно только администратору, в отличие от /deleteprofile в Telegram.
        if (!isAuthorized(authHeader)) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(Map.of("error", "Unauthorized. Provide Authorization: Bearer <API_KEY>"));
        }

        // @PathVariable связывает часть URL /users/{chatId} с параметром метода.
        UserDeletionService.DeletionResult deletion = userDeletionService.deleteUserData(chatId);
        if (!deletion.deleted()) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(Map.of("error", "User not found", "chat_id", chatId));
        }

        return ResponseEntity.ok(Map.of(
                "status", "deleted",
                "chat_id", chatId,
                "deleted_recommendations", deletion.deletedRecommendations(),
                "deleted_wardrobe_items", deletion.deletedWardrobeItems()
        ));
    }

    private boolean isAuthorized(String authHeader) {
        if (authHeader == null || !authHeader.startsWith("Bearer ")) return false;
        String token = authHeader.substring(7).trim();
        // В БД лежит SHA-256, поэтому открытый admin key не хранится ни в схеме, ни в коде.
        String hash = sha256(token);
        return adminApiKeyRepository.findByKeyHashAndActiveTrue(hash).isPresent();
    }

    private String sha256(String input) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] bytes = digest.digest(input.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(bytes);
        } catch (Exception e) {
            throw new RuntimeException("SHA-256 not available", e);
        }
    }
}
