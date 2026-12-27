# syntax=docker/dockerfile:1
# One Dockerfile for every service:
#   docker build --build-arg SERVICE=user-service -t user-service .

# Builds all services once. Docker reuses this stage for each image.
FROM --platform=$BUILDPLATFORM eclipse-temurin:25-jdk AS build
WORKDIR /src
COPY . .
RUN --mount=type=cache,target=/root/.m2 ./mvnw -B -ntp -T1C -DskipTests package

# Splits the jar so that dependencies, which rarely change, get their own image layer
FROM build AS layers
ARG SERVICE
RUN java -Djarmode=tools -jar ${SERVICE}/target/${SERVICE}.jar extract --layers --application-filename app.jar --destination /layers

FROM eclipse-temurin:25-jre-noble
# Security updates that came out after the image above was made
RUN apt-get update && apt-get upgrade -y && rm -rf /var/lib/apt/lists/*
WORKDIR /app
COPY --from=layers /layers/dependencies/ ./
COPY --from=layers /layers/spring-boot-loader/ ./
COPY --from=layers /layers/snapshot-dependencies/ ./
COPY --from=layers /layers/application/ ./
COPY docker/healthcheck.sh ./
USER 10001
ENV SERVER_PORT=8080 JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=75"
HEALTHCHECK --interval=5s --timeout=3s --start-period=60s --retries=10 \
	CMD ["/app/healthcheck.sh"]
ENTRYPOINT ["java", "-jar", "app.jar"]
