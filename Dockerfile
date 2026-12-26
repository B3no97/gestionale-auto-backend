# Stage 1: Build
FROM eclipse-temurin:17-jdk AS build
WORKDIR /app
COPY mvnw .
COPY .mvn .mvn
COPY pom.xml .
RUN chmod +x mvnw
RUN ./mvnw dependency:go-offline -B
COPY src src
RUN ./mvnw package -DskipTests

# Stage 2: Runtime con Tesseract OCR e lingua italiana
FROM eclipse-temurin:17-jre
WORKDIR /app
RUN apt-get update && apt-get install -y --no-install-recommends tesseract-ocr tesseract-ocr-ita     && rm -rf /var/lib/apt/lists/*     && groupadd --system app && useradd --system --gid app app
COPY --from=build /app/target/gestionale_auto-*.jar app.jar
RUN chown app:app app.jar
USER app
EXPOSE 8080
ENV JAVA_OPTS="-Xms64m -Xmx224m -XX:MaxMetaspaceSize=112m -XX:ReservedCodeCacheSize=24m -XX:MaxDirectMemorySize=16m -Xss512k -XX:+UseSerialGC -XX:+ExitOnOutOfMemoryError -Djava.security.egd=file:/dev/./urandom"
ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS -jar app.jar"]
