FROM eclipse-temurin:17-jre-alpine

RUN addgroup -S app && adduser -S app -G app \
    && mkdir -p /app/logs && chown -R app:app /app

WORKDIR /app
COPY target/scheduler-0.0.1-SNAPSHOT.jar app.jar

USER app
EXPOSE 8080

ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-XX:+ExitOnOutOfMemoryError", "-Duser.timezone=Asia/Shanghai", "-jar", "app.jar"]
