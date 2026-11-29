# syntax=docker/dockerfile:1

# Base images are pinned by multi-arch index digest for reproducible builds; Dependabot proposes digest updates.

FROM node:26-bookworm-slim@sha256:0042e17d232a87a2cd485be1da7900fca4d10a4ad11b29e9285da1d2e54798c9 AS frontend
WORKDIR /build/frontend
COPY frontend/package.json frontend/package-lock.json ./
RUN npm ci --no-audit --no-fund
COPY frontend/ ./
RUN npm run build

FROM eclipse-temurin:24-jdk-noble@sha256:dacac8e9a0df0d2bd24e702b4431132875c249930b70555ebd7ca285b5bee684 AS backend
WORKDIR /build
COPY backend/.mvn/ .mvn/
COPY backend/mvnw backend/pom.xml ./
# Dependencies live in their own layer, so source-only changes rebuild in seconds.
RUN ./mvnw -B -q dependency:go-offline
COPY backend/src/main/ src/main/
COPY --from=frontend /build/frontend/dist/ src/main/resources/static/
RUN ./mvnw -B -q -Dmaven.test.skip=true package \
    && java -Djarmode=tools -jar target/leavedesk.jar extract --layers --launcher --destination /build/extracted

FROM eclipse-temurin:24-jre-noble@sha256:b416d02335e702b0403ff280de9475a3348e29382285969c9d4e17862ce632e7
RUN groupadd --system --gid 10001 leavedesk \
    && useradd --system --uid 10001 --gid leavedesk --no-create-home --shell /usr/sbin/nologin leavedesk
WORKDIR /app
# Least-frequently-changing layers first, so a code change ships only the small application layer.
COPY --from=backend /build/extracted/dependencies/ ./
COPY --from=backend /build/extracted/spring-boot-loader/ ./
COPY --from=backend /build/extracted/snapshot-dependencies/ ./
COPY --from=backend /build/extracted/application/ ./
# Sized for a 512 MB container: see DEPLOYMENT.md "Memory on 512 MB" for the measurements behind these flags.
ENV SPRING_PROFILES_ACTIVE=prod \
    PORT=10000 \
    JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=60 -XX:+UseSerialGC -XX:TieredStopAtLevel=1 -Xss512k -XX:ReservedCodeCacheSize=64m -XX:MaxMetaspaceSize=160m -XX:+ExitOnOutOfMemoryError"
USER 10001:10001
EXPOSE 10000
ENTRYPOINT ["java", "org.springframework.boot.loader.launch.JarLauncher"]
