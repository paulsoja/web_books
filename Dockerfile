# Stage 1: Build
FROM gradle:8.4-jdk17 AS builder
WORKDIR /app
COPY . .
RUN chmod +x ./gradlew
RUN ./gradlew installDist

# Stage 2: Run
FROM eclipse-temurin:17-jre
WORKDIR /app
COPY --from=builder /app/build/install/web /app
COPY AppleRootCA-G3.cer /app/AppleRootCA-G3.cer
CMD ["/app/bin/web"]
