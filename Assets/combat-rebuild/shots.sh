cd /home/user/Jaymo-s-Powerpack; rm -rf build/clientgametest/screenshots; mkdir -p build/clientgametest/logs; : > build/clientgametest/logs/latest.log
SWING_SHOTS=$1 SWING_SHOTS_GUARD=$2 NANOTECH_ONLY=nothing LIBGL_ALWAYS_SOFTWARE=1 SDL_VIDEO_FORCE_EGL=1 XDG_RUNTIME_DIR=/tmp/xdg JAVA_HOME=/opt/jdk25 timeout 1500 xvfb-run -a -s "-screen 0 1280x1024x24 +extension GLX" sh ./gradlew runClientGametest > /tmp/shots.txt 2>&1 &
P=$!
while kill -0 $P 2>/dev/null; do
  if grep -q "\[swing-shots\] done" /tmp/shots.txt; then sleep 1; pkill -f "fabric.client.gametest" ; break; fi; sleep 2; done
grep -n "error:\|crash" /tmp/shots.txt | grep -v ALSA | head -5; ls build/clientgametest/screenshots | grep -c swing
