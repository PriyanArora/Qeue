FROM eclipse-temurin:25.0.5.1_2-jdk AS builder
# The wrapper unpacks the Maven zip whose checksum it verifies
RUN apt-get update && apt-get install -y --no-install-recommends unzip && rm -rf /var/lib/apt/lists/*
WORKDIR /app
COPY mvnw pom.xml ./
COPY .mvn .mvn
COPY services services
ARG SERVICE
RUN --mount=type=cache,target=/root/.m2,sharing=locked \
    ./mvnw -B -q -pl services/${SERVICE:?} -Dmaven.test.skip=true package \
    && cp services/${SERVICE}/target/*.jar app.jar

FROM eclipse-temurin:25.0.5.1_2-jre
WORKDIR /app
COPY --from=builder /app/app.jar .
# The heap takes three quarters of the container memory limit
ENV JAVA_TOOL_OPTIONS=-XX:MaxRAMPercentage=75
# The base image's non-root ubuntu user
USER 1000
ENTRYPOINT ["java", "-jar", "app.jar"]
