FROM eclipse-temurin:21-jdk

WORKDIR /app

COPY StreamflixApi.java .

RUN javac StreamflixApi.java

CMD ["sh", "-c", "java StreamflixApi"]
