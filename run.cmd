@echo off
rem Launches the prototype without capital letters on the command line:
rem every "name:value" argument becomes -Ds4x.name=value. Example:
rem   ./run.cmd advisor:military center:14,34 "biq:c:/games/civ3/conquests/conquests/9 wwii in the pacific.biq"
setlocal
set ROOT=%~dp0
set PROPS=
rem cmd splits arguments on commas and semicolons too (center:14,34 arrives as two), and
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
for /f "tokens=1* delims=:" %%a in ("%ARG%") do set PROPS=%PROPS% "-Ds4x.%%a=%%b"
shift
goto parse
:run
call "%ROOT%mvnw.cmd" -q -pl desktop -am compile exec:java %PROPS%
