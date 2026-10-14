@echo off
rem Builds and tests with a short summary instead of the Maven log (full log: target/check.log).
rem   ./check.cmd                              all modules, verify
rem   ./check.cmd module:core test:PathfinderTest+CombatCalculatorTest#someMethod
rem   ./check.cmd module:core test:AutoplayDeterminismTest#soak soak:50
python "%~dp0scripts\check.py" %*
