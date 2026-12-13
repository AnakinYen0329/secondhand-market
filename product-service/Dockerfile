FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /app
COPY . .
RUN mvn -B -pl common,product-service -am -Dmaven.test.skip=true package
FROM eclipse-temurin:21-jre
WORKDIR /app
RUN useradd -r -u 10001 app
COPY --from=build /app/product-service/target/product-service-1.0.0.jar app.jar
USER app
ENTRYPOINT ["java","-jar","app.jar"]
