FROM eclipse-temurin:21-jre-alpine

WORKDIR /app

# 将构建好的 jar 复制进镜像
# 前置步骤：mvn package -DskipTests
COPY target/*.jar app.jar

EXPOSE 8081

ENTRYPOINT ["java", "-jar", "app.jar"]
