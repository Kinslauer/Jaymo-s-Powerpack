#!/bin/bash
set -e
P=$PWD/tools/flightprobe; mkdir -p /tmp/server && cd /tmp/server
R="curl -fsSL --retry 6 --retry-all-errors"
$R -o server.jar https://meta.fabricmc.net/v2/versions/loader/26.3/0.20.1/1.1.0/server/jar
$R -o boot.jar https://github.com/packwiz/packwiz-installer-bootstrap/releases/download/v0.0.3/packwiz-installer-bootstrap.jar
$R -o packwiz-installer.jar https://github.com/packwiz/packwiz-installer/releases/download/v0.5.14/packwiz-installer.jar
get() { for i in 1 2 3 4 5 6 7 8 9 10; do java -jar /tmp/server/boot.jar --bootstrap-no-update --bootstrap-main-jar /tmp/server/packwiz-installer.jar -g -s $1 https://raw.githubusercontent.com/Kinslauer/Jaymo-s-Powerpack/tester-pack-next/pack.toml > /tmp/pw-$1.log 2>&1 && return 0; grep -v '^\sat ' /tmp/pw-$1.log | tail -15 | cut -c1-300; sleep $((i*15)); done; return 1; }
if [ -f /tmp/mods/done ]; then mkdir -p mods && cp /tmp/mods/*.jar mods/; else
get server
mkdir -p /tmp/client && (cd /tmp/client && get client)
# the Deck gets every jar but the ones build.gradle's notOnServer names
find /tmp/client/mods -iname "*sway*" -o -iname "*foliage*" -o -iname "distanthorizons*" -o -iname "weather*glass*" | tee /dev/stderr | xargs -d "\n" rm -f
cp -n /tmp/client/mods/*.jar mods/; rm -rf /tmp/client
mkdir -p /tmp/mods && cp mods/*.jar /tmp/mods/ && touch /tmp/mods/done; fi
ls mods/*.jar | wc -l
echo eula=false > eula.txt
mkdir -p hold && mv mods hold/ && (timeout 200 java -jar server.jar nogui > /tmp/first.log 2>&1 || true); rm -rf mods; mv hold/mods mods; tail -3 /tmp/first.log
echo eula=true > eula.txt
MC=$(find . -name 'server-26.3.jar' | head -1); echo "mc $MC"; find . -maxdepth 3 -name '*.jar' -not -path './mods/*' | head
mkdir -p /tmp/api && ls mods/ | grep -i '^fabric-api' && for f in mods/fabric-api*.jar; do unzip -qo $f 'META-INF/*' -d /tmp/api || true; done; find /tmp/api -name '*.jar' | wc -l
CP="$MC:$(find libraries .fabric -name '*.jar' 2>/dev/null | tr '\n' ':')$(find /tmp/api -name '*.jar' | tr '\n' ':')"
echo "$CP" > /tmp/cp
KJ=$(ls mods/jaymos-kingdoms-*.jar | head -1); mkdir -p /tmp/pout
javac -proc:none -nowarn -cp "$CP:$KJ:$(ls mods/[cC]hunky*.jar | head -1):$(find libraries -name '*jspecify*.jar' | head -1)" -d /tmp/pout $(find $P/patch/java -name '*.java')
cp $P/patch/*.json /tmp/pout/ && (cd /tmp/pout && jar uf /tmp/server/$KJ .)
echo "patched $KJ"
PJ=$(ls mods/jaymos-powers-*.jar | head -1); mkdir -p /tmp/ppout
javac -proc:none -nowarn -cp "$CP:$PJ:$(find libraries -name '*jspecify*.jar' | head -1)" -d /tmp/ppout $(find $P/patchp -name '*.java')
(cd /tmp/ppout && jar uf /tmp/server/$PJ .); echo "patched $PJ"; CP="$CP:$PJ"
mkdir -p /tmp/out && if ! javac -proc:none -nowarn -cp "$CP" -d /tmp/out $P/src/fp/*.java $P/src/fp/mixin/*.java; then
  javap -cp "$CP" net.minecraft.server.level.ServerPlayer net.minecraft.server.network.PlayerChunkSender net.minecraft.server.level.ServerChunkCache net.minecraft.server.network.ServerCommonPacketListenerImpl | grep -E "teleportTo|class|onChunk|Loaded|keepAlive|KeepAlive|snapTo"; exit 1; fi
cp -r $P/src/*.json $P/src/data /tmp/out/ && (cd /tmp/out && jar cf /tmp/server/mods/flightprobe.jar .)
