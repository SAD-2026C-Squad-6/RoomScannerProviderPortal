# syntax=docker/dockerfile:1

# Stage 1: Build the application
FROM eclipse-temurin:21-jdk-alpine AS build
WORKDIR /roomscanner_catalogueservice

# Copy Maven wrapper files and pom.xml and ensure execution perms of the wrapper
COPY .mvn/ .mvn/
COPY mvnw pom.xml ./
RUN chmod +x mvnw

# Download dependencies
RUN ./mvnw dependency:go-offline

# Copy source code and package the application
COPY src ./src
RUN ./mvnw clean package -DskipTests

# Stage 2: Create the runtime image
FROM eclipse-temurin:21-jre-alpine
WORKDIR /app

# Create a user for spring app
RUN addgroup -S spring && adduser -S spring -G spring

# The service's rolling log file (10 MB x 7); mount a volume here to keep it across container restarts
RUN mkdir -p /var/log/catalogue && chown spring:spring /var/log/catalogue
ENV CATALOGUE_LOG_FILE=/var/log/catalogue/catalogue.log

# Room images when IMAGE_STORAGE is local (development only); mount a volume here to keep them
RUN mkdir -p /var/lib/catalogue/images && chown spring:spring /var/lib/catalogue/images
ENV IMAGE_LOCAL_DIR=/var/lib/catalogue/images
USER spring:spring

# Copy only the built JAR from the build stage
COPY --from=build /roomscanner_catalogueservice/target/*.jar app.jar

EXPOSE 8081
ENTRYPOINT ["java", "-jar", "app.jar"]