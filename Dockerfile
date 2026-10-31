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
RUN apk add --no-cache wget curl tzdata setpriv libcap && \
    cp /usr/share/zoneinfo/Asia/Kolkata /etc/localtime && \
    echo "Asia/Kolkata" > /etc/timezone && \
    apk del tzdata

# OpenTelemetry Java agent: ships logs, traces and metrics to SigNoz (https://signoz.enjev.com).
# Inert until JAVA_TOOL_OPTIONS loads it; deploy.yml sets that, plus the OTEL_* settings, for
# production only. Pinned by checksum so a re-published release cannot change what runs.
ARG OTEL_AGENT_VERSION=2.32.0
ARG OTEL_AGENT_SHA256=f787eb6c7f3d18e69a431e108a15278d25ee37f83d68b678f621e063f3988f82
RUN mkdir -p /otel && \
    wget -q -O /otel/opentelemetry-javaagent.jar \
      "https://github.com/open-telemetry/opentelemetry-java-instrumentation/releases/download/v${OTEL_AGENT_VERSION}/opentelemetry-javaagent.jar" && \
    echo "${OTEL_AGENT_SHA256}  /otel/opentelemetry-javaagent.jar" | sha256sum -c -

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

# Application port
EXPOSE 80

# Runtime port configuration
# The deployment workflow (deploy.yml) sets SERVER_PORT=80 for the container, and
# deployment/staging.env uses APP_PORT=80; application.yml defaults to 8080 only for local runs.
ENV SERVER_PORT=80
ENV APP_PORT=80

# Health check using Spring Boot Actuator
HEALTHCHECK --interval=30s --timeout=30s --start-period=120s --retries=5 \
  CMD wget --no-verbose --tries=1 --spider http://localhost:80/actuator/health || exit 1

# JVM options for containerized environment
ENV JAVA_OPTS="-XX:+UseContainerSupport \
  -XX:MaxRAMPercentage=75.0 \
  -XX:+UseG1GC \
  -XX:+HeapDumpOnOutOfMemoryError \
  -XX:HeapDumpPath=/app/logs/heapdump.hprof \
  -Djava.security.egd=file:/dev/./urandom \
  -Dfile.encoding=UTF-8 \
  -Duser.timezone=Asia/Kolkata"

# Container starts as root so setpriv can drop to appuser while keeping
# the ambient CAP_NET_BIND_SERVICE capability needed for port 80.
ENTRYPOINT ["sh", "-c", "setpriv --reuid=appuser --regid=appgroup --clear-groups --inh-caps=+net_bind_service --ambient-caps=+net_bind_service -- java $JAVA_OPTS -jar app.jar"]
