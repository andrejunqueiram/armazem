FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /projeto
COPY pom.xml .
COPY src ./src
RUN mvn -B package && cp target/armazem-*.jar /tmp/armazem.jar

FROM eclipse-temurin:21-jre
WORKDIR /app
COPY --from=build /tmp/armazem.jar ./armazem.jar
USER 10001:10001
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/armazem.jar"]
