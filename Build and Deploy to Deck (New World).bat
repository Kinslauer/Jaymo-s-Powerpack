@echo off
rem "Build and Deploy to Deck.bat" with a new world: pulls master, builds the pack here, copies the server's mods to the
rem Steam Deck, then stops its server, sets the old world aside (renamed to world-old-date-time, never deleted) and
rem starts it on a fresh one. Asks first. The Deck's half is deck\new-world.sh, then deck\deploy.sh.
rem Keep the rest of this file in step with "Build and Deploy to Deck.bat".
title Jaymo's Powers - build and deploy to the Deck (NEW WORLD)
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

echo This updates the Deck's server AND starts a NEW WORLD.
echo The old world is kept on the Deck, renamed to world-old-^<date^>-^<time^>.
set "SURE="
echo NEW makes our usual land. CASCADES makes a world of the Cascades type (its land, with our kingdoms and lands in it).
set /p "SURE=Type NEW or CASCADES and press Enter to go on: "
setlocal EnableDelayedExpansion
if /i not "!SURE!"=="NEW" if /i not "!SURE!"=="CASCADES" (
	echo Cancelled. Nothing was changed.
	pause
	exit /b 1
)
endlocal
set "LAND=normal"
if /i "%SURE%"=="CASCADES" set "LAND=cascades"
echo.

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
rem OneDrive marks the build folders read-only, and Java can't delete a read-only folder: "Failed to clean up stale outputs"
for %%D in (build kitchen\build kingdoms\build) do if exist "%%D" attrib -r "%%D\*" /s /d >nul 2>&1
for /d %%P in (ports\*) do if exist "%%P\build" attrib -r "%%P\build\*" /s /d >nul 2>&1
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
scp %SSHOPTS% "modpack\Deck-mods-%PACK%.tar.gz" deck\deploy.sh deck\new-world.sh deck\rcon.py deck\whitelist.py %DECK%:jaymos-server/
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
echo === New world, and restart the Deck's server ===
ssh %SSHOPTS% %DECK% "bash ~/jaymos-server/new-world.sh %PACK% %LAND% && bash ~/jaymos-server/deploy.sh %PACK%"
if errorlevel 1 (
	echo The Deck's server didn't come back cleanly - show the text above to Claude.
	echo If the old world was set aside, the text above names its folder; nothing was deleted.
	echo If it was, don't run this one again to retry: that would set the new world aside too.
	pause
	exit /b 1
)

echo.
echo Done: pack %PACK% is on the Deck, NEW world. Friends join at pgsql-jvc.tun.ply.gg.
echo Friends' zip: %~dp0modpack\Jaymos-Powers-Modpack-%PACK%.zip
pause
