# Base image containing the Java 25 runtime.
# We only need the JRE because Maven already built the application JAR.
FROM eclipse-temurin:25-jdk AS builder

# Set /build as the working directory inside the container.
WORKDIR /build

COPY .mvn/ .mvn
COPY mvnw pom.xml ./
RUN ./mvnw dependency:go-offline -B
COPY src/ src/
RUN ./mvnw package -DskipTests -B


FROM eclipse-temurin:25-jre
WORKDIR /app
RUN useradd --system --create-home appuser
USER appuser
# Copy the Spring Boot executable JAR from the host's target/
COPY --from=builder /build/target/*.jar app.jar
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/app.jar"]