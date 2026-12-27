FROM maven:3.9-eclipse-temurin-21 AS build

WORKDIR /app

COPY . .

RUN chmod +x mvnw
RUN ./mvnw -DskipTests package

FROM eclipse-temurin:21-jre

WORKDIR /app

COPY --from=build /app/target/twiggy-genie-backend-0.0.1-SNAPSHOT.jar app.jar
COPY --from=build /app/data ./data/

EXPOSE 10000

ENV SERVER_PORT=10000
# Render free tier is 512MB; balance heap + metaspace + native/thread/OS overhead.
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=45.0 -XX:InitialRAMPercentage=20.0 -XX:+UseSerialGC -XX:MaxMetaspaceSize=128m -Xss256k -XX:+ExitOnOutOfMemoryError"

ENTRYPOINT ["java", "-jar", "app.jar"]