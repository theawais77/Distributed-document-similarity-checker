@echo off
rem One-laptop demo: opens the coordinator window and three workers, each in its own process.
rem Usage: demo.bat [delay per task in ms]
rem Default: 1500, slow enough to close a worker while it is busy.
setlocal
cd /d "%~dp0"
set "DELAY=%~1"
if not defined DELAY set "DELAY=1500"

start "Coordinator" cmd /c ".\run-coordinator.bat || pause"
for %%n in (1 2 3) do start "Worker %%n" cmd /c ".\run-worker.bat localhost %DELAY% || pause"
