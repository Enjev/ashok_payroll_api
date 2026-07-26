# Multi-stage build for JeevanTech Payroll API
# Stage 1: Build
FROM maven:3.9.5-eclipse-temurin-21 AS build

ARG BUILD_ENV=production
ARG APP_VERSION=1.0.0

WORKDIR /app

# Copy pom.xml and download dependencies (cached layer)
COPY pom.xml .
RUN mvn dependency:go-offline -B

# Copy source code and build
COPY src ./src
RUN mvn clean package -DskipTests -Drevision=${APP_VERSION}

# Stage 2: Runtime
FROM eclipse-temurin:21-jre-alpine

# Build arguments
ARG BUILD_ENV=production
ARG APP_VERSION=1.0.0

# Labels
LABEL maintainer="JeevanTech <support@jeevantech.com>"
LABEL version="${APP_VERSION}"
LABEL description="JeevanTech Payroll API - HR Payroll Management System"
LABEL environment="${BUILD_ENV}"

WORKDIR /app

# Install required packages for health checks
RUN apk add --no-cache wget curl tzdata && \
    cp /usr/share/zoneinfo/Asia/Kolkata /etc/localtime && \
    echo "Asia/Kolkata" > /etc/timezone && \
    apk del tzdata

# Create a non-root user for security
RUN addgroup -S appgroup && adduser -S appuser -G appgroup

# Create directories for logs and temp files
RUN mkdir -p /app/logs /app/tmp && \
    chown -R appuser:appgroup /app

# Copy the built jar from build stage
COPY --from=build /app/target/payroll-api-1.0.0.jar app.jar
RUN chown appuser:appgroup app.jar

# Create version file
RUN echo "${APP_VERSION}" > /app/version.txt

# Switch to non-root user
USER appuser

# Expose port (matches SERVER_PORT env var, default 8080)
EXPOSE 8080

# Health check using Spring Boot Actuator
HEALTHCHECK --interval=30s --timeout=10s --start-period=60s --retries=3 \
  CMD wget --no-verbose --tries=1 --spider http://localhost:8080/actuator/health || exit 1

# JVM options for containerized environment
ENV JAVA_OPTS="-XX:+UseContainerSupport \
  -XX:MaxRAMPercentage=75.0 \
  -XX:+UseG1GC \
  -XX:+HeapDumpOnOutOfMemoryError \
  -XX:HeapDumpPath=/app/logs/heapdump.hprof \
  -Djava.security.egd=file:/dev/./urandom \
  -Dfile.encoding=UTF-8"

# Entry point with JVM options
ENTRYPOINT ["sh", "-c", "java $JAVA_OPTS -jar app.jar"]
