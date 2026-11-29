@echo off
rem Builds Jaymo's Powers and packages the whole modpack:
rem   modpack\Jaymos-Powers-Modpack-<version>.zip  - send this to friends: CurseForge > Create Custom Profile > Import
rem   modpack\mods\                                - every jar, for the server's mods folder
title Jaymo's Powers - build modpack
cd /d "%~dp0"
rem Use the newest installed Temurin 25 JDK, unless JAVA_HOME is already set.
if not defined JAVA_HOME (
	for /f "delims=" %%D in ('dir /b /ad /o-n "%ProgramFiles%\Eclipse Adoptium\jdk-25*" 2^>nul') do (
		set "JAVA_HOME=%ProgramFiles%\Eclipse Adoptium\%%D"
		goto java_ready
	)
)
:java_ready
if not defined JAVA_HOME (
	echo Java 25 JDK was not found. Install Eclipse Temurin JDK 25.
	pause
	exit /b 1
)
if not exist "%JAVA_HOME%\bin\java.exe" (
	echo JAVA_HOME does not contain a working Java installation: "%JAVA_HOME%"
	pause
	exit /b 1
)
if not defined GRADLE_USER_HOME set "GRADLE_USER_HOME=%USERPROFILE%\.gradle"
call gradlew.bat build packageModpack
if errorlevel 1 (
	echo Build failed - show the text above to Claude.
	pause
	exit /b 1
)
echo.
echo Modpack ready in %~dp0modpack :
dir /b modpack
echo.
dir /b modpack\mods
pause
