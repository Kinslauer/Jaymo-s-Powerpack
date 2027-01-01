#!/bin/bash
# usage: build.sh ; compiles the branch's client classes via gradle and the probe
cd /home/deck/.t3/worktrees/jaymos-src/codex-arsenal-sovereigns; export JAVA_HOME=/home/deck/jaymos-server/jdk
timeout 540 bash gradlew compileClientJava --max-workers=1 --console=plain > /tmp/opencode/sym/build.log 2>&1; r=$?
grep -E "error:|BUILD" -A3 /tmp/opencode/sym/build.log | head -40; exit $r
