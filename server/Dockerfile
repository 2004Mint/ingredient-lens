# syntax=docker/dockerfile:1
# 后端镜像：Maven 构建 -> JRE 运行（不依赖本机 JDK 11）
FROM maven:3.9-eclipse-temurin-17 AS build
WORKDIR /src
COPY pom.xml .
RUN mvn -B -q dependency:go-offline
COPY src ./src
RUN mvn -B -q -DskipTests package

FROM eclipse-temurin:17-jre
WORKDIR /app
COPY --from=build /src/target/cosme-backend-1.0.0.jar /app/app.jar
ENV COSME_DATA_DIR=/data
VOLUME ["/data"]
EXPOSE 8082
# 生产/演示参数通过 compose 的 environment 注入；不要在镜像里写 Key
ENTRYPOINT ["java", "-Dfile.encoding=UTF-8", "-jar", "/app/app.jar"]
