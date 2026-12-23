# The phone version of RDV USTO, for an online host (Render). Render builds this file by itself.
# 1) build the app with Maven
FROM maven:3.9-eclipse-temurin-17 AS build
WORKDIR /src
COPY pom.xml .
RUN mvn -q -B dependency:go-offline || true
COPY src ./src
RUN mvn -q -B package -Dmaven.test.skip=true

# 2) a small image that only runs it
FROM eclipse-temurin:17-jre
WORKDIR /app
COPY --from=build /src/target/classes ./classes
COPY --from=build /src/target/libs ./libs
# Algeria's time, so "today" and the free times are right (the server's clock is in UTC)
ENV TZ=Africa/Algiers
# the free plan has 512 MB of memory
ENV JAVA_TOOL_OPTIONS="-Xmx300m -XX:+UseSerialGC -Duser.timezone=Africa/Algiers -Djava.awt.headless=true"
# Render gives the port in the variable PORT; the database comes from RDV_DB_URL, RDV_DB_USER, RDV_DB_PASSWORD
CMD ["java", "-cp", "classes:libs/*", "web.WebServer"]
