FROM eclipse-temurin:17-jdk-jammy AS build

WORKDIR /workspace
COPY backend/pom.xml backend/pom.xml
COPY backend/mvnw backend/mvnw
COPY backend/.mvn backend/.mvn
COPY backend/src backend/src
RUN chmod +x backend/mvnw \
    && cd backend \
    && ./mvnw -q -DskipTests package

FROM eclipse-temurin:17-jre-jammy

RUN apt-get update \
    && apt-get install -y --no-install-recommends curl \
    && rm -rf /var/lib/apt/lists/* \
    && groupadd --system --gid 10001 spm \
    && useradd --system --uid 10001 --gid spm --home-dir /app spm \
    && mkdir -p /app /var/lib/spm/data /var/lib/spm/uploads \
    && chown -R spm:spm /app /var/lib/spm

WORKDIR /app
COPY --from=build /workspace/backend/target/spm-backend-*.jar /app/app.jar

USER spm
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
