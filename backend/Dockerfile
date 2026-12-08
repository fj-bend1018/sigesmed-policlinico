FROM maven:3.9.9-eclipse-temurin-21 AS build

WORKDIR /workspace
COPY pom.xml ./
COPY src/main ./src/main
RUN mvn -B -ntp -P '!local' -Dmaven.test.skip=true package

FROM eclipse-temurin:21-jre-jammy AS runtime

RUN groupadd --system --gid 10001 sigesmed \
    && useradd --system --uid 10001 --gid sigesmed --home-dir /app --shell /usr/sbin/nologin sigesmed

WORKDIR /app
COPY --from=build --chown=sigesmed:sigesmed /workspace/target/sigesmed-api-0.1.0-SNAPSHOT.jar /app/sigesmed.jar

ENV SPRING_PROFILES_ACTIVE=prod \
    JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=45.0 -XX:InitialRAMPercentage=10.0 -XX:MaxMetaspaceSize=144m -XX:ReservedCodeCacheSize=32m -XX:MaxDirectMemorySize=32m -Xss512k -XX:ActiveProcessorCount=1 -XX:+UseSerialGC -XX:+ExitOnOutOfMemoryError -Dfile.encoding=UTF-8"

EXPOSE 8081
USER sigesmed
ENTRYPOINT ["sh", "-c", "exec java -Dserver.port=\"${PORT:-8081}\" -jar /app/sigesmed.jar"]
