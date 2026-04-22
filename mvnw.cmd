@REM ----------------------------------------------------------------------------
@REM Licensed to the Apache Software Foundation (ASF) under one
@REM or more contributor license agreements.  See the NOTICE file
@REM distributed with this work for additional information
@REM regarding copyright ownership.  The ASF licenses this file
@REM to you under the Apache License, Version 2.0 (the
@REM "License"); you may not use this file except in compliance
@REM with the License.  You may obtain a copy of the License at
@REM
@REM    https://www.apache.org/licenses/LICENSE-2.0
@REM
@REM Unless required by applicable law or agreed to in writing,
@REM software distributed under the License is distributed on an
@REM "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY
@REM KIND, either express or implied.  See the License for the
@REM specific language governing permissions and limitations
@REM under the License.
@REM ----------------------------------------------------------------------------

@REM Begin all REM://- entries
@REM Maven Wrapper script for Windows
@REM ----------------------------------------------------------------------------

@echo off
setlocal

set MAVEN_PROJECTBASEDIR=%~dp0
set MAVEN_WRAPPER_PROPERTIES=%MAVEN_PROJECTBASEDIR%.mvn\wrapper\maven-wrapper.properties
set MAVEN_WRAPPER_JAR=%MAVEN_PROJECTBASEDIR%.mvn\wrapper\maven-wrapper.jar

@REM Read distributionUrl from maven-wrapper.properties
for /f "usebackq tokens=1,2 delims==" %%a in ("%MAVEN_WRAPPER_PROPERTIES%") do (
    if "%%a"=="distributionUrl" set DOWNLOAD_URL=%%b
    if "%%a"=="wrapperUrl" set WRAPPER_URL=%%b
)

@REM Set Maven home directory
set MAVEN_HOME=%USERPROFILE%\.m2\wrapper\dists\apache-maven-3.9.9
set MAVEN_CMD=%MAVEN_HOME%\bin\mvn.cmd

@REM Check if Maven is already downloaded
if exist "%MAVEN_CMD%" goto runMaven

@REM Download and extract Maven
echo Maven not found at %MAVEN_HOME%, downloading...
mkdir "%MAVEN_HOME%" 2>nul
set MAVEN_ZIP=%USERPROFILE%\.m2\wrapper\dists\apache-maven-3.9.9-bin.zip

@REM Download using PowerShell
echo Downloading Maven from %DOWNLOAD_URL%...
powershell -Command "& { [Net.ServicePointManager]::SecurityProtocol = [Net.SecurityProtocolType]::Tls12; Invoke-WebRequest -Uri '%DOWNLOAD_URL%' -OutFile '%MAVEN_ZIP%' }"

if not exist "%MAVEN_ZIP%" (
    echo ERROR: Failed to download Maven.
    exit /b 1
)

@REM Extract using PowerShell
echo Extracting Maven...
powershell -Command "& { Expand-Archive -Path '%MAVEN_ZIP%' -DestinationPath '%USERPROFILE%\.m2\wrapper\dists' -Force }"

@REM Maven extracts to apache-maven-3.9.9 inside the zip, so it should be at the right place
if not exist "%MAVEN_CMD%" (
    echo ERROR: Maven extraction failed. Expected %MAVEN_CMD%
    exit /b 1
)

echo Maven installed successfully.

:runMaven
@REM Run Maven with all passed arguments
"%MAVEN_CMD%" %*
