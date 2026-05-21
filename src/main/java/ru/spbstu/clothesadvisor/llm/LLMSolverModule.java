package ru.spbstu.clothesadvisor.llm;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.apache.hc.client5.http.classic.methods.HttpPost;
import org.apache.hc.client5.http.entity.UrlEncodedFormEntity;
import org.apache.hc.client5.http.impl.classic.CloseableHttpClient;
import org.apache.hc.client5.http.impl.classic.HttpClients;
import org.apache.hc.client5.http.ssl.NoopHostnameVerifier;
import org.apache.hc.client5.http.ssl.SSLConnectionSocketFactory;
import org.apache.hc.core5.http.NameValuePair;
import org.apache.hc.core5.http.io.entity.StringEntity;
import org.apache.hc.core5.http.message.BasicNameValuePair;
import org.apache.hc.core5.ssl.SSLContextBuilder;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Отвечает за OAuth2-токен GigaChat и отправку промптов в chat/completions.
 */
@Component
public class LLMSolverModule {

    private static final Logger log = LoggerFactory.getLogger(LLMSolverModule.class);

    @Value("${gigachat.auth.url}")
    private String authUrl;

    @Value("${gigachat.api.url}")
    private String apiUrl;

    @Value("${gigachat.client.credentials}")
    private String clientCredentials;

    @Value("${gigachat.scope}")
    private String scope;

    private String accessToken;
    private long tokenExpiresAt = 0;

    private final ObjectMapper objectMapper;

    public LLMSolverModule(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public String ask(String systemPrompt, String userMessage) {
        try {
            // Каждый запрос к модели требует действующий OAuth token; обновление спрятано внутри модуля.
            ensureValidToken();
            return sendChatRequest(systemPrompt, userMessage);
        } catch (Exception e) {
            // Пользователю не показываем технические ошибки GigaChat, подробности остаются в логах.
            log.error("GigaChat request failed", e);
            return "Извините, сервис временно недоступен. Попробуйте позже.";
        }
    }

    private synchronized void ensureValidToken() throws Exception {
        // synchronized защищает от параллельного обновления токена несколькими Telegram-запросами.
        if (accessToken != null && Instant.now().getEpochSecond() < tokenExpiresAt - 30) {
            return;
        }
        refreshToken();
    }

    private void refreshToken() throws Exception {
        try (CloseableHttpClient client = createTrustAllClient()) {
            HttpPost post = new HttpPost(authUrl);
            post.setHeader("Authorization", "Basic " + clientCredentials);
            post.setHeader("RqUID", UUID.randomUUID().toString());
            post.setHeader("Content-Type", "application/x-www-form-urlencoded");
            post.setHeader("Accept", "application/json");

            List<NameValuePair> params = List.of(new BasicNameValuePair("scope", scope));
            post.setEntity(new UrlEncodedFormEntity(params, StandardCharsets.UTF_8));

            String response = client.execute(post, resp -> {
                if (resp.getCode() != 200) {
                    throw new RuntimeException("GigaChat auth failed: " + resp.getCode());
                }
                return new String(resp.getEntity().getContent().readAllBytes(), StandardCharsets.UTF_8);
            });

            JsonNode json = objectMapper.readTree(response);
            accessToken = json.get("access_token").asText();
            // GigaChat отдаёт expires_at в миллисекундах, а Instant.now() сравнивается в секундах.
            tokenExpiresAt = json.get("expires_at").asLong() / 1000;
            log.debug("GigaChat token refreshed, expires at {}", tokenExpiresAt);
        }
    }

    private String sendChatRequest(String systemPrompt, String userMessage) throws Exception {
        try (CloseableHttpClient client = createTrustAllClient()) {
            HttpPost post = new HttpPost(apiUrl + "/chat/completions");
            post.setHeader("Authorization", "Bearer " + accessToken);
            post.setHeader("Content-Type", "application/json");
            post.setHeader("Accept", "application/json");

            ObjectNode body = objectMapper.createObjectNode();
            body.put("model", "GigaChat");
            // Ограничиваем длину ответа, чтобы рекомендация помещалась в Telegram и не разрасталась в БД.
            body.put("max_tokens", 3072);

            ArrayNode messages = body.putArray("messages");

            if (systemPrompt != null && !systemPrompt.isBlank()) {
                // System message задаёт роль и общие правила поведения стилиста.
                ObjectNode sysMsg = messages.addObject();
                sysMsg.put("role", "system");
                sysMsg.put("content", systemPrompt);
            }

            // User message содержит конкретные входные данные: дату, погоду, профиль, активность и иногда гардероб.
            ObjectNode userMsg = messages.addObject();
            userMsg.put("role", "user");
            userMsg.put("content", userMessage);

            post.setEntity(new StringEntity(objectMapper.writeValueAsString(body), StandardCharsets.UTF_8));

            String response = client.execute(post, resp -> {
                if (resp.getCode() != 200) {
                    String body2 = new String(resp.getEntity().getContent().readAllBytes(), StandardCharsets.UTF_8);
                    throw new RuntimeException("GigaChat API error " + resp.getCode() + ": " + body2);
                }
                return new String(resp.getEntity().getContent().readAllBytes(), StandardCharsets.UTF_8);
            });

            JsonNode json = objectMapper.readTree(response);
            return json.path("choices").get(0).path("message").path("content").asText();
        }
    }

    /**
     * В учебном окружении доверяем сертификату GigaChat программно;**/
    private CloseableHttpClient createTrustAllClient() throws Exception {
        var sslContext = SSLContextBuilder.create().loadTrustMaterial((chain, authType) -> true).build();
        var socketFactory = new SSLConnectionSocketFactory(sslContext, NoopHostnameVerifier.INSTANCE);
        return HttpClients.custom().setConnectionManager(
            org.apache.hc.client5.http.impl.io.PoolingHttpClientConnectionManagerBuilder.create()
                .setSSLSocketFactory(socketFactory)
                .build()
        ).build();
    }
}
