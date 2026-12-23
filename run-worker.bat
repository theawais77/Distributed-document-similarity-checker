@echo off
rem Usage: run-worker.bat [coordinator address] [delay per task in milliseconds]
rem Default: localhost and no delay.
setlocal
cd /d "%~dp0"
if not exist "out\similarity\WorkerMain.class" (
    echo Run build.bat first.
    exit /b 1
)
java -cp "out;lib\*" similarity.WorkerMain %*
