# Demonstração do Helplixo Web: servidor e telas num endereço só.
# Montar (dentro de web/): docker build -t helplixo-demo .

# 1. Compila as telas
FROM node:26-alpine AS telas
WORKDIR /telas
COPY telas/package.json telas/package-lock.json ./
RUN npm ci
COPY telas/ ./
RUN npm run build

# 2. Compila o servidor, com as telas dentro (os testes rodam antes, fora daqui)
FROM maven:3.9-eclipse-temurin-21 AS servidor
WORKDIR /servidor
COPY servidor/pom.xml ./
RUN mvn -q -B dependency:go-offline
COPY servidor/src ./src
COPY --from=telas /telas/dist ./src/main/resources/static
RUN mvn -q -B package -DskipTests

# 3. Imagem final: só o Java e o servidor, com um usuário sem privilégios
FROM eclipse-temurin:21-jre-alpine
RUN adduser -D -H helplixo
WORKDIR /app
COPY --from=servidor /servidor/target/helplixo-web-servidor-*.jar helplixo.jar
USER helplixo
ENV SPRING_PROFILES_ACTIVE=banco,nuvem \
    TZ=America/Sao_Paulo \
    JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=55 -XX:+UseSerialGC -XX:TieredStopAtLevel=1"
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "helplixo.jar"]
