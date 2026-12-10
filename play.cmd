@echo off
rem Double-click launcher: finds a JDK 21+, then opens the game launcher window (playtest.cmd ui:game).
rem The window stays open on errors so the message can be read.
setlocal
cd /d "%~dp0"

if defined JAVA_HOME if exist "%JAVA_HOME%\bin\java.exe" goto have_java
set "JAVA_HOME="
for /d %%d in ("%USERPROFILE%\.jdks\*") do if exist "%%d\bin\java.exe" set "JAVA_HOME=%%d"
if not defined JAVA_HOME for /d %%d in ("%ProgramFiles%\Java\jdk-*" "%ProgramFiles%\Eclipse Adoptium\jdk-*" "%ProgramFiles%\Microsoft\jdk-*" "%ProgramFiles%\Amazon Corretto\jdk*" "%ProgramFiles%\Zulu\zulu-*") do if exist "%%d\bin\java.exe" set "JAVA_HOME=%%d"
if not defined JAVA_HOME (
  echo JDK 21 not found. Install one ^(for example Temurin 21: https://adoptium.net^)
  echo or set JAVA_HOME to its folder, then run this file again.
  pause
  exit /b 2
)

:have_java
echo Using JDK: %JAVA_HOME%
echo The first start builds the project and takes a while; the window opens when it is done.
call "%~dp0playtest.cmd" ui:game
if errorlevel 1 (
  echo.
  echo The game exited with an error ^(see above^).
  pause
)
