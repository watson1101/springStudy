# workflow-center 构建：Camunda 8 流程中心
# 构建上下文是 microservice-learn 根目录（与 flowable-service / service-goods 保持一致）
FROM maven:3.9-eclipse-temurin-17 AS build
WORKDIR /build
COPY pom.xml .
COPY common common
COPY workflow-center workflow-center
RUN mvn -q -pl workflow-center -am clean package -DskipTests

FROM eclipse-temurin:17-jre
WORKDIR /app
COPY --from=build /build/workflow-center/target/*.jar /app/app.jar
RUN useradd -u 1000 -r -s /bin/false appuser \
 && chown -R 1000:1000 /app
USER 1000

# Camunda Java 客户端 + Nacos 客户端对内存有一定需求，保留与其它模块一致的参数
ENV JAVA_OPTS="-XX:MaxRAMPercentage=75.0 -XX:+UseG1GC -XX:+ExitOnOutOfMemoryError"

EXPOSE 8010
ENTRYPOINT [ "sh", "-c", "java $JAVA_OPTS -jar /app/app.jar" ]
