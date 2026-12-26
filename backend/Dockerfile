# syntax=docker/dockerfile:1
# Kosh backend image: packages a jar that was already built and tested OUTSIDE Docker.
#   cd backend && ./mvnw package -DskipTests      (or scripts/build.ps1, which does both apps)
#   docker build -t kosh-backend .
#
# Why not compile inside Docker (a multi-stage build)? That is the textbook approach and makes the image fully
# self-contained, but on the machine this was built on, downloads inside containers were ~12x slower than on the host
# (measured: 4.6 MB in 107 s vs 9 s), so Maven timed out after 34 minutes. Building on the host reuses the local Maven
# repository; in CI the workflow builds and tests the jar first, then packages it. Cost: the image depends on a build
# step outside it, so `docker compose up --build` needs the jar to exist (the script handles that).
FROM eclipse-temurin:21-jre

# Never run as root: if the app is ever exploited, the attacker gets an unprivileged user, not root in the container.
RUN groupadd --system kosh && useradd --system --gid kosh --uid 10001 --no-create-home kosh
WORKDIR /app
# .dockerignore sends only target/kosh-*.jar from the build output; exactly one jar must match.
COPY --chown=kosh:kosh target/kosh-*.jar app.jar
USER kosh

# Java 21 reads the container's memory limit; use 75% of it for the heap instead of the default 25%.
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=75"
# Documentation only: the port the app listens on (SERVER_PORT, default 8081). Compose decides what is published.
EXPOSE 8081
# Exec form (a JSON array): java is PID 1 and receives SIGTERM directly, so Spring shuts down gracefully on `docker stop`.
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
