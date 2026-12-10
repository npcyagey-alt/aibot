@echo off
rem Нужны JDK 25 и Gradle 9.5.1 в PATH
java -version
gradle wrapper --gradle-version 9.5.1
call gradlew.bat build
echo.
echo Готово: build\libs\aibot-0.2.0.jar
pause
