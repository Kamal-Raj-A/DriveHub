FROM --platform=$BUILDPLATFORM eclipse-temurin:21-jdk-jammy@sha256:d8f38a1b0dd10ea48bfdd161614157d29ef6154ca86371446dcd54cadcda8faf AS build
RUN apt-get update && apt-get upgrade -y && rm -rf /var/lib/apt/lists/*
WORKDIR /build
COPY .mvn .mvn
COPY mvnw pom.xml ./
COPY src/main src/main
RUN --mount=type=cache,target=/root/.m2 sh mvnw -B -ntp -DskipTests package

FROM eclipse-temurin:21-jre-alpine@sha256:5d7689f47d670aca766b9503a70bccc2d73b4eb9221ae8f714ae958313c4ce70 AS runtime-amd64
RUN apk upgrade --no-cache

# Keep the existing ARM64 runtime until Alpine publishes the aarch64 fixes.
FROM eclipse-temurin:21-jre-jammy@sha256:a1f290685211bdddc1bae17d9de360807e6e2c21db84111d9420416786905e9c AS runtime-arm64
RUN apt-get update && apt-get upgrade -y && rm -rf /var/lib/apt/lists/*

FROM runtime-${TARGETARCH}
WORKDIR /opt/drivehub
COPY --from=build /build/target/drivehub-backend-*.jar app.jar
USER 10001:10001
EXPOSE 8080
HEALTHCHECK --interval=10s --timeout=5s --start-period=90s --retries=6 CMD wget -q -T 4 -O - http://127.0.0.1:8080/actuator/health | grep -Fq '"status":"UP"'
ENTRYPOINT ["java","-XX:MaxRAMPercentage=70","-jar","app.jar"]
