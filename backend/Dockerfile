# Imagens fixadas por versão e digest (linux/amd64 incluído no índice). Para
# atualizar, troque a versão e o digest juntos e rode os testes antes do deploy.
FROM eclipse-temurin:21.0.13.1_2-jdk@sha256:a23dfdaf46f0fed2a5332565fe504fc02cfe0149ca68f6a58722ab96020cf68d AS build

WORKDIR /workspace

COPY .mvn .mvn
COPY mvnw pom.xml ./
RUN chmod +x mvnw && ./mvnw dependency:go-offline -B

COPY src src
RUN ./mvnw package -DskipTests -B

FROM eclipse-temurin:21.0.13.1_2-jre@sha256:29a28010cbba870b62ada5c495c258393aef8476c9ba886059de4901024bbd6b

WORKDIR /app

RUN useradd --system --uid 1001 aplicacao
COPY --from=build /workspace/target/*.jar app.jar

RUN mkdir -p /data/vistorias && chown -R aplicacao:aplicacao /data
USER aplicacao

EXPOSE 8080

ENTRYPOINT ["java", "-jar", "/app/app.jar"]