@echo off
rem Downloads the libraries listed in libs.txt from Maven Central into the lib folder.
rem Every file is checked against its SHA-256 value. Files already present are only checked.
setlocal
cd /d "%~dp0"
if not exist lib mkdir lib
for /f "usebackq tokens=1,2" %%a in ("libs.txt") do (
    call :fetch %%a %%b || exit /b 1
)
echo All libraries are ready.
exit /b 0

:fetch
set "file=lib\%~nx2"
if not exist "%file%" (
    echo Downloading %~nx2
    "%SystemRoot%\System32\curl.exe" -fsSL --retry 3 -o "%file%" "https://repo1.maven.org/maven2/%2" || (
        echo Download failed: %~nx2
        if exist "%file%" del "%file%"
        exit /b 1
    )
)
"%SystemRoot%\System32\certutil.exe" -hashfile "%file%" SHA256 | "%SystemRoot%\System32\findstr.exe" /i /c:"%1" >nul || (
    echo Checksum does not match: %file%. Delete this file and run get-libs.bat again.
    exit /b 1
)
exit /b 0
