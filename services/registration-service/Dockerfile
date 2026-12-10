# Build context is the repo root: the services share the root parent pom.
FROM maven:3.10.0-eclipse-temurin-27 AS builder

WORKDIR /app

COPY pom.xml .
COPY services services

RUN --mount=type=cache,target=/root/.m2 \
    mvn -B -q -pl services/registration-service clean package -DskipTests

FROM eclipse-temurin:21.0.13.1_2-jre AS runner

WORKDIR /app

COPY --from=builder /app/services/registration-service/target/*.jar ./app.jar

EXPOSE 4002

# The base image's non-root "ubuntu" user; compose and k8s probe /actuator/health.
USER 1000

ENTRYPOINT ["java", "-jar", "app.jar"]
