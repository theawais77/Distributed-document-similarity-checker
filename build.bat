@echo off
rem Compiles the project into the out folder. Needs JDK 21 or later.
setlocal
cd /d "%~dp0"
where javac >nul 2>nul || (
    echo javac was not found. Install JDK 21 or later and add it to PATH.
    exit /b 1
)
for /f "usebackq tokens=2" %%b in ("libs.txt") do (
    if not exist "lib\%%~nxb" (
        echo Missing library: %%~nxb. Run get-libs.bat first.
        exit /b 1
    )
)
if exist out rmdir /s /q out
javac --release 21 -encoding UTF-8 -Xlint:all,-path,-serial -cp "lib\*" -d out src\similarity\*.java || exit /b 1
echo Build successful.
