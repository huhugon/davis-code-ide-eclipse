@echo off
setlocal enabledelayedexpansion

@REM ============================================================
@REM  Davis Code IDE Eclipse Plugin - Local Build Script
@REM  Builds the plugin and creates a p2 update site repository
@REM ============================================================

set PROJECT_DIR=%~dp0
cd /d "%PROJECT_DIR%"

echo ============================================================
echo  Davis Code IDE Eclipse Plugin - Local Build
echo ============================================================
echo.

@REM Generate timestamp qualifier (YYYYMMDDHHmm)
for /f "tokens=2 delims==" %%a in ('wmic os get localdatetime /value') do set datetime=%%a
set QUALIFIER=dev%datetime:~0,12%

echo [1/3] Build qualifier: %QUALIFIER%
echo.

@REM Check if mvnw.cmd exists
if not exist "%PROJECT_DIR%mvnw.cmd" (
    echo ERROR: mvnw.cmd not found. Run this script from the project root.
    exit /b 1
)

@REM Run Maven build
echo [2/3] Building with Tycho...
echo.
call "%PROJECT_DIR%mvnw.cmd" clean verify -B -DforceContextQualifier=%QUALIFIER%

if %ERRORLEVEL% neq 0 (
    echo.
    echo ============================================================
    echo  BUILD FAILED
    echo ============================================================
    exit /b 1
)

@REM Show results
echo.
echo [3/3] Build complete!
echo.
echo ============================================================
echo  BUILD SUCCESS
echo ============================================================
echo.
echo  P2 Repository: %PROJECT_DIR%davis-code-ide-update\target\repository\
echo.
echo  To install in Eclipse:
echo    1. Help ^> Install New Software...
echo    2. Add... ^> Local... ^> Select the repository folder above
echo    3. Select "DAVIS Code" and complete installation
echo.
echo  Or create ZIP for distribution:
echo    cd davis-code-ide-update\target\repository
echo    powershell Compress-Archive -Path * -DestinationPath ..\davis-plugin-update-site.zip
echo ============================================================
