@echo off
setlocal DisableDelayedExpansion
pushd "%~dp0" || exit /b 1

set "PROFILE_SESSION="
for /f "delims=" %%S in ('powershell.exe -NoProfile -Command "(Get-Date -Format 'yyyyMMdd-HHmmss') + '-' + [Guid]::NewGuid().ToString('N')"') do set "PROFILE_SESSION=%%S"
if not defined PROFILE_SESSION (
    echo Could not generate a profiling session ID.
    set "RUN_EXIT=1"
    goto :failed
)

set "PROFILE_DIR=%CD%\build\profiling\%PROFILE_SESSION%"
set "PROFILE_FILE=%PROFILE_DIR%\2dscape.jfr"
call "%~dp0gradlew.bat" build runWithProfiling "-PprofileSession=%PROFILE_SESSION%"
set "RUN_EXIT=%ERRORLEVEL%"

if exist "%PROFILE_DIR%\" start "" explorer.exe "%PROFILE_DIR%"
if not "%RUN_EXIT%"=="0" (
    echo Gradle failed with exit code %RUN_EXIT%.
    goto :failed
)
if exist "%PROFILE_FILE%" for %%F in ("%PROFILE_FILE%") do if not "%%~zF"=="0" goto :success

echo No usable recording was saved to "%PROFILE_FILE%".
set "RUN_EXIT=1"

:failed
pause
popd
exit /b %RUN_EXIT%

:success
echo Recording saved to "%PROFILE_FILE%".
popd
exit /b 0
