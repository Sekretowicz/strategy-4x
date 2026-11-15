@echo off
rem Builds the launchers: dist\Game\Game.exe (start, continue and review your games) and
rem dist\Playtest\Playtest.exe (AI playtests). Each is a folder with its own Java runtime.
rem The EXEs carry no game code: they find the repository above themselves, build the current code and open
rem the window (playtest.cmd ui:game or ui:on). Keep the folders inside the repository. Needs a JDK 21+ with
rem jpackage: JAVA_HOME, or the newest "%ProgramFiles%\Java\jdk-*".
setlocal
set ROOT=%~dp0..\
set JDK=
if defined JAVA_HOME if exist "%JAVA_HOME%\bin\jpackage.exe" set "JDK=%JAVA_HOME%"
if not defined JDK for /d %%d in ("%ProgramFiles%\Java\jdk-*") do if exist "%%d\bin\jpackage.exe" set "JDK=%%d"
if not defined JDK (
  echo No JDK with jpackage: set JAVA_HOME to a JDK 21 or newer.
  exit /b 2
)
echo JDK: %JDK%
rem A running EXE locks its folder: deleting it then fails halfway and leaves a launcher without its .cfg.
for %%n in (Game Playtest) do (
  tasklist /fi "imagename eq %%n.exe" 2>nul | find /i "%%n.exe" >nul && (
    echo %%n.exe is running: close it and run this again.
    exit /b 1
  )
)
set WORK=%ROOT%playtest\target\launcher-build
if exist "%WORK%" rmdir /s /q "%WORK%"
mkdir "%WORK%\classes" "%WORK%\input" || exit /b 1
"%JDK%\bin\javac" -encoding UTF-8 --release 21 -d "%WORK%\classes" "%ROOT%playtest\src\main\java\dev\game4x\playtest\Bootstrap.java" || exit /b 1
"%JDK%\bin\jar" --create --file "%WORK%\input\launcher.jar" --main-class dev.game4x.playtest.Bootstrap -C "%WORK%\classes" . || exit /b 1
if exist "%ROOT%dist\Playtest" rmdir /s /q "%ROOT%dist\Playtest"
"%JDK%\bin\jpackage" --type app-image --name Playtest --input "%WORK%\input" --main-jar launcher.jar ^
  --main-class dev.game4x.playtest.Bootstrap --add-modules java.base,java.desktop --dest "%ROOT%dist" || exit /b 1
echo Built %ROOT%dist\Playtest\Playtest.exe
if exist "%ROOT%dist\Game" rmdir /s /q "%ROOT%dist\Game"
"%JDK%\bin\jpackage" --type app-image --name Game --input "%WORK%\input" --main-jar launcher.jar ^
  --main-class dev.game4x.playtest.Bootstrap --arguments game --add-modules java.base,java.desktop --dest "%ROOT%dist" || exit /b 1
echo Built %ROOT%dist\Game\Game.exe
