@echo off
rem Runs a Civ3 scenario headless with the AI playing every side (ScenarioTrace):
rem every "name:value" argument becomes -Dt.name=value. Examples:
rem   ./scenario.cmd biq:ww2 seeds:1-5
rem   ./scenario.cmd biq:ww2 seeds:1-5 out:C:/tmp/before
rem   ./scenario.cmd biq:ww2 seeds:1-5 compare:C:/tmp/before
rem   ./scenario.cmd biq:ww2 combatseed:3 military:on
setlocal
set ROOT=%~dp0
set PROPS=
rem cmd splits arguments on commas and semicolons too (seeds:1,2 arrives as two), and
rem PowerShell drops the quotes that would prevent it. Hide both before splitting, restore after.
set ALL=%*
if not defined ALL goto run
set ALL=%ALL:,=@c@%
set ALL=%ALL:;=@s@%
call :parse %ALL%
goto run
:parse
if "%~1"=="" exit /b
set ARG=%~1
set ARG=%ARG:@c@=,%
set ARG=%ARG:@s@=;%
for /f "tokens=1* delims=:" %%a in ("%ARG%") do set PROPS=%PROPS% "-Dt.%%a=%%b"
shift
goto parse
:run
call "%ROOT%mvnw.cmd" -q -pl desktop -am compile exec:java "-Dexec.mainClass=dev.game4x.desktop.ScenarioTrace" %PROPS%
