# ── Build stage ───────────────────────────────────────────────
FROM eclipse-temurin:25-jdk AS builder

WORKDIR /app

# Copy build descriptors first (layer caching)
COPY build.gradle.kts settings.gradle.kts gradle.properties ./
COPY gradle/ gradle/
COPY gradlew gradlew.bat ./

# Resolve dependencies
RUN ./gradlew dependencies --no-daemon -q || true

# Copy sources and build fat JAR
COPY src/ src/
RUN ./gradlew shadowJar --no-daemon -x test

# ── Runtime stage ─────────────────────────────────────────────
FROM eclipse-temurin:25-jre-alpine

WORKDIR /app
COPY --from=builder /app/build/libs/clothes-advisor-bot-1.0.0.jar app.jar

EXPOSE 8080

ENTRYPOINT ["java", "-jar", "app.jar"]
