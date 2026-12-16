# Build
FROM maven:3.9-eclipse-temurin-25 AS build
WORKDIR /src
COPY pom.xml .
RUN mvn -q -B dependency:go-offline
COPY src ./src
RUN mvn -q -B -DskipTests package

# Run
FROM eclipse-temurin:25-jre
ENV TZ=Asia/Karachi
RUN useradd --system --uid 10001 pos && mkdir -p /run/keys && chown pos /run/keys
WORKDIR /app
COPY --from=build /src/target/pos-*.jar app.jar
USER pos
EXPOSE 8080
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=70", "-jar", "/app/app.jar"]
