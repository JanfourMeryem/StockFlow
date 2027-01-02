# syntax=docker/dockerfile:1
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /build
COPY .mvn/ .mvn/
COPY mvnw pom.xml ./
RUN sed -i 's/\r$//' mvnw && chmod 0755 mvnw
COPY src/main/ src/main/
RUN --mount=type=cache,target=/root/.m2,sharing=locked \
    ./mvnw -B -ntp -Dmaven.test.skip=true package && \
    cp target/stockflow-*.jar /tmp/stockflow.jar

FROM eclipse-temurin:21-jre-jammy AS runtime
RUN groupadd --gid 10001 stockflow && \
    useradd --uid 10001 --gid stockflow --no-create-home --no-log-init stockflow && \
    command -v curl
WORKDIR /opt/stockflow
COPY --from=build /tmp/stockflow.jar app.jar
USER 10001:10001
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "app.jar"]
