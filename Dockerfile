# -------- Build Stage --------
FROM maven:3.9.9-eclipse-temurin-17 AS build

WORKDIR /app

COPY pom.xml .
RUN mvn dependency:go-offline

COPY src ./src
RUN mvn clean package -DskipTests && \
    java -Djarmode=tools -jar target/expense-tracking-0.0.1-SNAPSHOT.jar extract --layers --destination target/extracted && \
    mkdir -p target/extracted/snapshot-dependencies target/libs-1/lib target/libs-2/lib target/libs-3/lib target/libs-4/lib && \
    i=0; \
    for f in $(LC_ALL=C ls target/extracted/dependencies/lib/*.jar); do \
      bucket=$(( (i % 4) + 1 )); \
      mv "$f" "target/libs-${bucket}/lib/"; \
      i=$((i + 1)); \
    done

# -------- Run Stage --------
FROM eclipse-temurin:17-jre-alpine

WORKDIR /app

COPY --from=build /app/target/libs-1/ ./
COPY --from=build /app/target/libs-2/ ./
COPY --from=build /app/target/libs-3/ ./
COPY --from=build /app/target/libs-4/ ./
COPY --from=build /app/target/extracted/dependencies/ ./
COPY --from=build /app/target/extracted/snapshot-dependencies/ ./
COPY --from=build /app/target/extracted/application/ ./

EXPOSE 8080

ENTRYPOINT ["java", "-jar", "expense-tracking-0.0.1-SNAPSHOT.jar"]