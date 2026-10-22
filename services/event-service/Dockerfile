FROM maven:3.9.9-eclipse-temurin-21 AS builder

WORKDIR /app

COPY pom.xml .

RUN mvn dependency:go-offline -B

COPY src ./src

RUN mvn clean package -DskipTests

FROM eclipse-temurin:21-jre AS runner

WORKDIR /app

COPY --from=builder /app/target/*.jar ./app.jar

EXPOSE 4000

# The base image's non-root "ubuntu" user; compose and k8s probe /actuator/health.
USER 1000

ENTRYPOINT ["java", "-jar", "app.jar"]
