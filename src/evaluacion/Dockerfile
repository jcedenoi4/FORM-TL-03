# Etapa de compilación: JDK y Maven.
FROM maven:3.9.9-eclipse-temurin-21 AS build
WORKDIR /app
COPY pom.xml ./
RUN mvn -B -ntp dependency:go-offline
COPY src ./src
RUN mvn -B -ntp package -DskipTests

# Etapa de ejecución: solo JRE y el artefacto.
FROM eclipse-temurin:21.0.6_7-jre-alpine
WORKDIR /app
RUN apk add --no-cache curl && addgroup -S servicio && adduser -S -G servicio servicio
COPY --from=build --chown=servicio:servicio /app/target/evaluacion.jar ./evaluacion.jar
USER servicio
EXPOSE 8003
HEALTHCHECK --interval=2s --timeout=2s --start-period=30s --retries=15 \
    CMD curl -fsS http://127.0.0.1:8003/actuator/health >/dev/null || exit 1
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-jar", "evaluacion.jar"]
