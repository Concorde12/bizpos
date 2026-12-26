# BizPOS - production container image
# Build:  docker build -t bizpos .
# Run:    docker run -p 8080:8080 --env-file .env -e HOST=0.0.0.0 bizpos
FROM maven:3.9-eclipse-temurin-17 AS build
WORKDIR /app
COPY pom.xml .
COPY public/ public/
COPY src/ src/
RUN mvn -q -DskipTests package

FROM eclipse-temurin:17-jre
WORKDIR /app
COPY --from=build /app/target/bizpos-1.0.0.jar app.jar
ENV HOST=0.0.0.0
ENV FORWARD_HEADERS_STRATEGY=framework
ENV COOKIE_SECURE=true
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
