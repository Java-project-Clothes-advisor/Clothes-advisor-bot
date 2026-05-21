package ru.spbstu.clothesadvisor.config;

import org.apache.catalina.Context;
import org.apache.catalina.LifecycleException;
import org.apache.catalina.connector.Connector;
import org.apache.catalina.startup.Tomcat;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationContext;
import org.springframework.stereotype.Component;
import org.springframework.web.context.support.AnnotationConfigWebApplicationContext;
import org.springframework.web.servlet.DispatcherServlet;

import java.io.File;

/**
 * Ручной запуск embedded Tomcat для REST API.
 *
 * В Spring Boot DispatcherServlet и web-context создаются автоматически.
 * Здесь мы делаем это явно: создаём дочерний AnnotationConfigWebApplicationContext,
 * регистрируем MVC-конфигурацию и REST-контроллеры, затем подключаем DispatcherServlet к Tomcat.
 */
@Component
public class TomcatServer {

    private static final Logger log = LoggerFactory.getLogger(TomcatServer.class);

    @Value("${server.port:8080}")
    private int port;

    private final ApplicationContext rootContext;

    public TomcatServer(ApplicationContext rootContext) {
        this.rootContext = rootContext;
    }

    public void start() throws LifecycleException {
        Tomcat tomcat = new Tomcat();
        tomcat.setBaseDir(createTempDir());

        Connector connector = new Connector();
        connector.setPort(port);
        tomcat.getService().addConnector(connector);

        Context context = tomcat.addContext("", null);

        // Web-context наследует rootContext, поэтому REST-контроллеры видят repository/service beans.
        AnnotationConfigWebApplicationContext webContext = new AnnotationConfigWebApplicationContext();
        webContext.setParent(rootContext);
        webContext.setServletContext(context.getServletContext());
        webContext.register(WebMvcConfig.class);
        // Здесь явно перечислены REST-контроллеры, которые будут доступны через HTTP.
        webContext.register(
                ru.spbstu.clothesadvisor.healthcheck.HealthCheckController.class,
                ru.spbstu.clothesadvisor.admin.AdminController.class
        );
        webContext.refresh();

        // DispatcherServlet — центральная точка Spring MVC/REST: он принимает HTTP-запрос и вызывает нужный controller method.
        DispatcherServlet dispatcher = new DispatcherServlet(webContext);

        var wrapper = Tomcat.addServlet(context, "dispatcher", dispatcher);
        wrapper.setLoadOnStartup(1);
        // Все HTTP paths отправляются в Spring MVC, а дальше выбираются по @RequestMapping/@GetMapping/@DeleteMapping.
        wrapper.addMapping("/");

        tomcat.start();
        log.info("HTTP server started on port {}", port);
    }

    private String createTempDir() {
        try {
            File tempDir = File.createTempFile("tomcat.", ".base");
            tempDir.delete();
            tempDir.mkdirs();
            tempDir.deleteOnExit();
            return tempDir.getAbsolutePath();
        } catch (Exception e) {
            return System.getProperty("java.io.tmpdir");
        }
    }
}
