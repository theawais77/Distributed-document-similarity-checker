@echo off
rem With a window:   run-coordinator.bat [folder] [address]
rem In the terminal: run-coordinator.bat --console [folder] [number of workers] [address]
rem Defaults: the samples folder, 3 workers and localhost.
setlocal
cd /d "%~dp0"
if not exist "out\similarity\CoordinatorMain.class" (
    echo Run build.bat first.
    exit /b 1
)
java -cp "out;lib\*" similarity.CoordinatorMain %*
