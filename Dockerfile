# ---------- Stage 1: build the Spring Boot jar ----------
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /build

# Download dependencies first, so Docker can cache them
COPY pom.xml .
RUN mvn -B -q dependency:go-offline || true

COPY src ./src

# application.properties is not committed, so build it from the example
RUN cp -n src/main/resources/application.properties.example src/main/resources/application.properties

RUN mvn -B -q -DskipTests package

# ---------- Stage 2: small runtime image ----------
FROM eclipse-temurin:21-jre
WORKDIR /app

# Run as a normal user, not root
RUN useradd --system --create-home appuser \
    && mkdir -p /app/uploads \
    && chown -R appuser:appuser /app
USER appuser

COPY --from=build --chown=appuser:appuser /build/target/*.jar app.jar

EXPOSE 8080
ENTRYPOINT ["java", "-jar", "app.jar"]
