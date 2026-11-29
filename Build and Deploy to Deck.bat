@echo off
rem Pull, build, deploy, restart (the pbdr skill, from the PC): pulls master, builds the pack here (Prism and the
rem friends' zip in modpack\ get the new build), then copies the server's mods to the Steam Deck and restarts its
rem server on the same world, warning anyone on 30 seconds ahead. The Deck's half is deck\deploy.sh.
rem Needs the PC's SSH key on the Deck (deck\enable-ssh.sh, once). If the Deck's address changes, change DECK below.
title Jaymo's Powers - build and deploy to the Deck
setlocal
cd /d "%~dp0"
set "DECK=deck@10.0.0.164"
set "KEY=%USERPROFILE%\.ssh\jaymos_deck"
set "JAVA_HOME=C:\Program Files\Eclipse Adoptium\jdk-25.0.4.101-hotspot"
set "GRADLE_USER_HOME=E:\gradle-home"
set SSHOPTS=-i "%KEY%" -o BatchMode=yes -o ConnectTimeout=10

echo === Can the Deck be reached? ===
ssh %SSHOPTS% %DECK% "test -d ~/jaymos-server"
if errorlevel 1 (
	echo Couldn't reach the Deck at %DECK% with %KEY%, or it has no ~/jaymos-server.
	echo Is it on and on the home network? Its address may have changed: set DECK at the top of this file.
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
git checkout master
if errorlevel 1 (
	echo Couldn't switch to master.
	pause
	exit /b 1
)
git pull --ff-only origin master
if errorlevel 1 (
	echo Pull failed - show the text above to Claude.
	pause
	exit /b 1
)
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
