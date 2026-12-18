# Stage 1: Build
FROM eclipse-temurin:17-jdk-alpine AS build
WORKDIR /app

# Copy Maven wrapper and pom.xml
COPY mvnw .
COPY .mvn .mvn
COPY pom.xml .

# Make mvnw executable
RUN chmod +x mvnw

# Download dependencies
RUN ./mvnw dependency:go-offline -B

# Copy source code
COPY src src

# Build the application
RUN ./mvnw package -DskipTests

# Stage 2: Run
FROM eclipse-temurin:17-jre-alpine
WORKDIR /app

# Esegue l'applicazione con un utente senza privilegi (non root)
RUN addgroup -S app && adduser -S app -G app

# Copy the jar from build stage
COPY --from=build /app/target/gestionale_auto-*.jar app.jar
RUN chown app:app app.jar
USER app

# Expose port (Render will override this with PORT env var)
EXPOSE 8080

# Opzioni JVM per container piccoli (es. 512 MB): usa la memoria del container, non quella dell'host.
# Si possono sovrascrivere con la variabile d'ambiente JAVA_OPTS.
ENV JAVA_OPTS="-XX:MaxRAMPercentage=70 -XX:+UseSerialGC -Djava.security.egd=file:/dev/./urandom"

# Run the application
ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS -jar app.jar"]
