@echo off
rem Runs a playtest without capital letters on the command line:
rem every "name:value" argument becomes -Ds4x.name=value. Example:
rem   ./playtest.cmd spec:ancient seeds:31,32 turns:300
setlocal
set ROOT=%~dp0
set PROPS=
rem cmd splits arguments on commas and semicolons too (seeds:31,32 arrives as two), and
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
call "%ROOT%mvnw.cmd" -q -pl playtest -am compile exec:java -Dplaytest.skip=false %PROPS%
