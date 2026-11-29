@echo off
rem Double-click to build Jaymo's Powers and launch the test copy of Minecraft with it (and Jaymo's Kitchen).
title Jaymo's Powers - test game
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
echo Starting Minecraft with Jaymo's Powers + Jaymo's Kitchen... (closing this window closes the game)
call gradlew.bat runClient
if errorlevel 1 (
	echo.
	echo Something went wrong - copy the text above and show it to Claude.
	pause
)
