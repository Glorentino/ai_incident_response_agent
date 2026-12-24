# ---- Build stage: has the JDK and Maven, used only to produce the jar ----
FROM eclipse-temurin:21-jdk AS build
WORKDIR /app

# Copy only what dependency resolution needs first, so this layer is cached
COPY mvnw pom.xml ./
COPY .mvn .mvn
RUN ./mvnw dependency:go-offline -q

COPY src src
RUN ./mvnw package -DskipTests -q

# ---- Runtime stage: just a JRE and the jar ----
FROM eclipse-temurin:21-jre
WORKDIR /app

RUN useradd --system --no-create-home app
USER app

COPY --from=build /app/target/*.jar app.jar

EXPOSE 8081 9081
ENTRYPOINT ["java", "-jar", "app.jar"]