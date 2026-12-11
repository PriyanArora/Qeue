FROM maven:3.10.2-eclipse-temurin-25 AS builder
WORKDIR /app
COPY pom.xml ./
COPY services services
ARG SERVICE
RUN --mount=type=cache,target=/root/.m2,sharing=locked \
    mvn -B -q -pl services/${SERVICE:?} -Dmaven.test.skip=true package \
    && cp services/${SERVICE}/target/*.jar app.jar

FROM eclipse-temurin:25.0.5.1_2-jre
WORKDIR /app
COPY --from=builder /app/app.jar .
# The heap takes three quarters of the container memory limit
ENV JAVA_TOOL_OPTIONS=-XX:MaxRAMPercentage=75
# The base image's non-root ubuntu user
USER 1000
ENTRYPOINT ["java", "-jar", "app.jar"]
