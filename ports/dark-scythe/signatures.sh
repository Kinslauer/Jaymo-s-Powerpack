#!/usr/bin/env bash
# TEMPORARY, while the port is being written (no Minecraft jar where it's written): prints the method and field
# signatures (names only, no code) of the classes in signatures.txt. Goes before the PR is ready.
sh ./gradlew compileJava --no-daemon -q || true
jar=$(find ~/.gradle/caches/fabric-loom .gradle/loom-cache -name 'minecraft*.jar' ! -name '*sources*' -size +5M 2>/dev/null | xargs ls -S | head -1)
echo "JAR $jar"; find ~/.gradle/caches/fabric-loom .gradle/loom-cache -name '*.jar' -size +1M | head -20
unzip -Z1 "$jar" | grep '\.class$' | sed 's/\.class$//' > /tmp/classes.txt
python3 - <<'P' > /tmp/wanted.txt
want=set(open('signatures.txt').read().split())
for c in open('/tmp/classes.txt').read().split():
    n=c.rsplit('/',1)[-1].split('$')
    if any(x in want for x in n) and not n[-1].isdigit(): print(c)
P
wc -l /tmp/wanted.txt
libs=$(find ~/.gradle/caches/modules-2 -name '*.jar' | grep -E 'joml|datafixer|brigadier|authlib|fastutil|renderpearl|blaze3d|jspecify' | tr '\n' ':')
echo "SIGS-START"; xargs -n 60 javap -p -cp "$jar:$libs" < /tmp/wanted.txt 2>&1 | grep -vE 'lambda\$|^}|Compiled from'
echo "SIGS-FABRIC"
for j in $(find ~/.gradle/caches/modules-2 -path '*fabric-api*' -name '*.jar' | grep -vE 'sources|javadoc'); do
  unzip -Z1 "$j" | grep -E '^net/fabricmc/fabric/api/.*\.class$' | grep -E 'rendering|entity/event|networking|particle|item/v1|attachment|object/builder|event/player|event/lifecycle|client/keymapping|creativetab|resource|client/event|itemgroup' | sed 's/\.class$//' | xargs -r -n 60 javap -cp "$j:$jar" 2>/dev/null | grep -vE 'lambda\$|^}|Compiled from'
done
echo "SIGS-END"
