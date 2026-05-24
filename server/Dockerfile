FROM eclipse-temurin:17-jre-alpine

WORKDIR /app

RUN addgroup -S duey && adduser -S duey -G duey && mkdir -p /app/logs && chown -R duey:duey /app

COPY server/build/libs/*.jar /app/app.jar

EXPOSE 8080

ENV SPRING_PROFILES_ACTIVE=stage

USER duey

ENTRYPOINT ["java", "-jar", "/app/app.jar"]
