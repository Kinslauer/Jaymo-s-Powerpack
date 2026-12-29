sudo apt-get update -qq; sudo apt-get install -y -qq xvfb mesa-utils libgl1-mesa-dri libglx-mesa0 libegl-mesa0 weston xwayland mesa-vulkan-drivers > /dev/null 2>&1
export XDG_RUNTIME_DIR=/tmp/xdg; mkdir -p -m 700 $XDG_RUNTIME_DIR
echo "== plain"; xvfb-run -a -s "-screen 0 1280x720x24" glxinfo -B 2>&1 | head -30
echo "== soft"; LIBGL_ALWAYS_SOFTWARE=1 xvfb-run -a -s "-screen 0 1280x720x24 +extension GLX +render -noreset" glxinfo 2>&1 | tail -40
echo "== weston"; (weston --backend=headless --renderer=gl --xwayland --width=1280 --height=720 --idle-time=0 > /tmp/weston.log 2>&1 &); sleep 4; tail -5 /tmp/weston.log; ls /tmp/.X11-unix $XDG_RUNTIME_DIR
for d in 0 1 2; do DISPLAY=:$d timeout 10 glxinfo -B 2>&1 | head -20; done
