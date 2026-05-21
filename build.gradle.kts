import com.github.jengelman.gradle.plugins.shadow.tasks.ShadowJar

plugins {
    java
    id("com.gradleup.shadow") version "9.4.1"
}

group = "ru.spbstu"
version = "1.0.0"

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(25)
    }
}

repositories {
    mavenCentral()
}

val springVersion        = "7.0.6"
val springDataVersion    = "4.0.4"
val springModulithVersion = "2.0.3"
val hibernateVersion     = "7.2.0.Final"
val jacksonVersion       = "2.18.2"
val telegramVersion      = "6.8.0"
val tomcatVersion        = "11.0.22"
val postgresVersion      = "42.7.4"
val slf4jVersion         = "2.0.16"
val logbackVersion       = "1.5.12"

dependencies {
    // Spring Framework Core (NO Spring Boot)
    implementation("org.springframework:spring-context:$springVersion")
    implementation("org.springframework:spring-web:$springVersion")
    implementation("org.springframework:spring-webmvc:$springVersion")
    implementation("org.springframework:spring-tx:$springVersion")
    implementation("org.springframework:spring-orm:$springVersion")

    // Spring Data JPA (без Boot)
    implementation("org.springframework.data:spring-data-jpa:$springDataVersion")

    // Spring Modulith core
    implementation("org.springframework.modulith:spring-modulith-core:$springModulithVersion")

    // Hibernate ORM
    implementation("org.hibernate.orm:hibernate-core:$hibernateVersion")

    // Embedded Tomcat 11 (Jakarta EE 11, без Boot)
    implementation("org.apache.tomcat.embed:tomcat-embed-core:$tomcatVersion")
    implementation("org.apache.tomcat.embed:tomcat-embed-jasper:$tomcatVersion")

    // Telegram Bot API
    implementation("org.telegram:telegrambots:$telegramVersion")
    implementation("org.telegram:telegrambots-meta:$telegramVersion")

    // Jackson JSON
    implementation("com.fasterxml.jackson.core:jackson-databind:$jacksonVersion")
    implementation("com.fasterxml.jackson.core:jackson-annotations:$jacksonVersion")
    implementation("com.fasterxml.jackson.datatype:jackson-datatype-jsr310:$jacksonVersion")

    // PostgreSQL Driver
    implementation("org.postgresql:postgresql:$postgresVersion")

    // Connection Pool
    implementation("com.zaxxer:HikariCP:5.1.0")

    // HTTP Client (for GigaChat & OpenWeatherMap)
    implementation("org.apache.httpcomponents.client5:httpclient5:5.3.1")

    // Logging
    implementation("org.slf4j:slf4j-api:$slf4jVersion")
    implementation("ch.qos.logback:logback-classic:$logbackVersion")

    // Jakarta APIs
    implementation("jakarta.servlet:jakarta.servlet-api:6.1.0")
    implementation("jakarta.persistence:jakarta.persistence-api:3.2.0")
    implementation("jakarta.annotation:jakarta.annotation-api:3.0.0")
    implementation("jakarta.transaction:jakarta.transaction-api:2.0.1")
}

tasks.named<ShadowJar>("shadowJar") {
    archiveBaseName.set("clothes-advisor-bot")
    archiveClassifier.set("")
    archiveVersion.set("1.0.0")
    manifest {
        attributes["Main-Class"] = "ru.spbstu.clothesadvisor.ClothesAdvisorApplication"
    }
    mergeServiceFiles()
}

tasks.named("build") {
    dependsOn("shadowJar")
}
