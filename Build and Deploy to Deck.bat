@echo off
rem Pull, build, deploy, restart (the pbdr skill, from the PC): pulls master, builds the pack here (Prism and the
rem friends' zip in modpack\ get the new build), then copies the server's mods to the Steam Deck and restarts its
rem server on the same world, warning anyone on 30 seconds ahead. The Deck's half is deck\deploy.sh.
rem Connects as jaymos-deck: the Deck's address and the PC's key are in %USERPROFILE%\.ssh\config. The key has to be on
rem the Deck (deck\enable-ssh.sh, once).
title Jaymo's Powers - build and deploy to the Deck
setlocal
cd /d "%~dp0"
set "DECK=jaymos-deck"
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
set SSHOPTS=-o BatchMode=yes -o ConnectTimeout=10

if "%~1"=="pulled" goto pulled

echo === Can the Deck be reached? ===
ssh %SSHOPTS% %DECK% "test -d ~/jaymos-server"
if errorlevel 1 (
	echo Couldn't reach the Deck ^(%DECK%^), or it has no ~/jaymos-server.
	echo Is it on and on the home network? Its address may have changed: set HostName in %USERPROFILE%\.ssh\config.
	pause
	exit /b 1
)

echo.
echo === Pull ===
rem undo the last run's local Kitchen swap first
git restore libs/ 2>nul
git clean -fq -- "libs/jaymos-kitchen-*.jar"
for /f %%c in ('git status --porcelain --untracked-files^=no') do (
	echo This checkout has local changes; not pulling over them:
	git status --short --untracked-files=no
	pause
	exit /b 1
)
rem One block, so cmd has read all of it before the pull can replace this file; then the pulled copy does the rest.
(
	git checkout master && git pull --ff-only origin master && (
		call "%~f0" pulled && exit /b 0
		exit /b 1
	)
	echo Pull failed - show the text above to Claude.
	pause
	exit /b 1
)

:pulled
for /f "tokens=2 delims==" %%v in ('findstr /b "version=" gradle.properties') do set "PACK=%%v"
for /f "tokens=2 delims==" %%v in ('findstr /b "version=" kitchen\gradle.properties') do set "KITCHEN=%%v"
echo Pack %PACK%, Kitchen %KITCHEN%

echo.
echo === Build ===
if not exist "libs\jaymos-kitchen-%KITCHEN%.jar" (
	echo The pack's Kitchen jar is older than Kitchen %KITCHEN%: building Kitchen and swapping it in ^(a local change, undone next run^)
	pushd kitchen
	call gradlew.bat build
	if errorlevel 1 (
		popd
		echo Kitchen build failed - show the text above to Claude. The Deck wasn't touched.
		pause
		exit /b 1
	)
	popd
	del /q "libs\jaymos-kitchen-*.jar"
	copy /y "kitchen\build\libs\jaymos-kitchen-%KITCHEN%.jar" libs\ >nul
)
call gradlew.bat build packageModpack
if errorlevel 1 (
	echo Build failed - show the text above to Claude. The Deck wasn't touched.
	pause
	exit /b 1
)
if not exist "modpack\Deck-mods-%PACK%.tar.gz" (
	echo The build made no modpack\Deck-mods-%PACK%.tar.gz. The Deck wasn't touched.
	pause
	exit /b 1
)

echo.
echo === Upload to the Deck ^(the server keeps running meanwhile^) ===
scp %SSHOPTS% "modpack\Deck-mods-%PACK%.tar.gz" deck\deploy.sh deck\rcon.py deck\whitelist.py %DECK%:jaymos-server/
if errorlevel 1 (
	echo Upload failed. The server wasn't touched.
	pause
	exit /b 1
)

echo.
echo === Tell Prism what the Deck runs now ===
rem The games only take updates the Deck has (docs\Tester-Pack.md). Before the restart, so they're ready once it's up.
set "MARK="
for /f %%c in ('git -c user.name=pbdr -c user.email=pbdr@localhost commit-tree HEAD: -p HEAD -m "The Deck runs pack %PACK%"') do set "MARK=%%c"
if defined MARK git push -f origin %MARK%:refs/heads/deck
if errorlevel 1 echo That push failed: Prism keeps the old version until it goes through. Show the text above to Claude.
if not defined MARK echo Couldn't mark this build: Prism keeps the old version. Show the text above to Claude.

echo.
echo === Restart the Deck's server ===
ssh %SSHOPTS% %DECK% "bash ~/jaymos-server/deploy.sh %PACK%"
if errorlevel 1 (
	echo The Deck's server didn't come back cleanly - show the text above to Claude.
	pause
	exit /b 1
)

echo.
echo Done: pack %PACK% is on the Deck, same world. Friends join at pgsql-jvc.tun.ply.gg.
echo Friends' zip: %~dp0modpack\Jaymos-Powers-Modpack-%PACK%.zip
pause
