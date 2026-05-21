package ru.spbstu.clothesadvisor.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.converter.HttpMessageConverter;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerAdapter;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import java.util.List;

/**
 * MVC-конфигурация для дочернего web-context.
 *
 * Именно эта конфигурация включает Spring REST: @RestController, @RequestMapping,
 * сериализацию Java-объектов в JSON и преобразование HTTP-запросов в вызовы методов контроллеров.
 */
@Configuration
@EnableWebMvc
public class WebMvcConfig implements WebMvcConfigurer {

    private final ObjectMapper objectMapper;

    public WebMvcConfig(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    @Override
    public void configureMessageConverters(List<HttpMessageConverter<?>> converters) {
        // Один ObjectMapper используется и в MVC, и в остальных модулях, чтобы формат дат был одинаковым.
        // Для REST это ключевой converter: он превращает Map/DTO из ResponseEntity в JSON-ответ.
        converters.add(new MappingJackson2HttpMessageConverter(objectMapper));
    }

    @Bean
    public RequestMappingHandlerMapping requestMappingHandlerMapping() {
        // Mapping нужен для поиска методов @GetMapping/@DeleteMapping в HealthCheckController и AdminController.
        // Например, GET /healthcheck будет сопоставлен с методом healthCheck().
        RequestMappingHandlerMapping mapping = new RequestMappingHandlerMapping();
        mapping.setOrder(0);
        return mapping;
    }

    @Bean
    public RequestMappingHandlerAdapter requestMappingHandlerAdapter() {
        // Adapter отвечает за вызов найденного controller method и преобразование результата в HTTP-ответ.
        // ResponseEntity из контроллера здесь превращается в status code, headers и JSON body.
        RequestMappingHandlerAdapter adapter = new RequestMappingHandlerAdapter();
        adapter.setMessageConverters(
                List.of(new MappingJackson2HttpMessageConverter(objectMapper))
        );
        return adapter;
    }
}
