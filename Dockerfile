# 배포 서버에서는 빌드하지 않는다 (교수님 규칙 1). 내 PC 에서 만든 jar 를 복사해 실행만 한다.
#   내 PC:  .\gradlew bootJar  →  build\libs\sumteo-api-0.0.1-SNAPSHOT.jar  →  이름을 app.jar 로 바꿔 이 파일 옆에 둔다
FROM eclipse-temurin:21-jre
WORKDIR /app
COPY app.jar app.jar
# -Xmx320m: 팀 전체 메모리 900MB 안에 들도록 자바가 쓰는 메모리를 줄인다 (규칙 3)
# user.timezone: 쉼터가 "지금 열려 있는지"를 한국 시각으로 판단한다
ENTRYPOINT ["java", "-Xmx320m", "-Duser.timezone=Asia/Seoul", "-Dfile.encoding=UTF-8", "-jar", "app.jar"]
