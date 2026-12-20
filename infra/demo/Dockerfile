FROM application AS app
FROM eclipse-temurin:21-jdk-jammy@sha256:d8f38a1b0dd10ea48bfdd161614157d29ef6154ca86371446dcd54cadcda8faf AS compile
WORKDIR /work
COPY --from=app /opt/drivehub/app.jar .
RUN jar xf app.jar BOOT-INF/lib && mkdir lib && cp BOOT-INF/lib/mysql-connector-j-*.jar BOOT-INF/lib/spring-security-crypto-*.jar BOOT-INF/lib/commons-logging-*.jar lib/
COPY Demo.java .
RUN javac -cp 'lib/*' Demo.java
FROM application
COPY --from=compile /work/lib/ lib/
COPY --from=compile /work/Demo.class .
COPY fixtures.sql .
USER root
HEALTHCHECK NONE
ENTRYPOINT ["java","-cp",".:lib/*","Demo"]
