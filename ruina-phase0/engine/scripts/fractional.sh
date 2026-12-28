#!/bin/bash
# fractional.sh <scale> <XwaylandClientsScale true|false> [options of sharpness]: the program in a headless KWin of our own at a fractional scale.
# Private D-Bus, private config, no window on the user's desktop.
cd "$(dirname "$0")/.."; TOP=$PWD; SCALE=$1; CLIENTS=$2; shift 2
T=$(mktemp -d /tmp/phase0-kwin.XXXX); mkdir -m 700 $T/run $T/conf $T/data $T/cache $T/home
printf '[Xwayland]\nScale=%s\n' $([ $CLIENTS = true ] && echo $SCALE || echo 1) > $T/conf/kwinrc; printf '[KScreen]\nXwaylandClientsScale=%s\n' $CLIENTS | tee -a $T/conf/kdeglobals >> $T/conf/kwinrc
cat > $T/inner.sh <<IN
#!/bin/bash
cd $TOP; export XDG_CURRENT_DESKTOP=KDE PHASE0_NESTED=1 PHASE0_FAST_EXIT=1
echo "Xft.dpi of this X server: \$(xrdb -query | grep -i xft.dpi)"
busctl --user call org.kde.KWin /KWin org.kde.KWin reconfigure; sleep 1
echo "Xwayland screen: \$(xrandr | head -1 | cut -c1-80); config says XwaylandClientsScale=\$(kreadconfig6 --file kdeglobals --group KScreen --key XwaylandClientsScale)"
scripts/run.sh ${CMD:-sharpness} book=$TOP/books/test.epub stay=9000 $* 2>&1 | grep -v cre-ng | grep . | head -${LINES_MAX:-6} &
[ "${CMD:-sharpness}" != sharpness ] || python3 scripts/shot-kwin.py $TOP/out/compositor-$SCALE-$CLIENTS.png $TOP/out/sharpness-page.png 2>&1 | tail -2
wait
IN
chmod +x $T/inner.sh; rm -f out/sharpness-page.png
env -u DISPLAY -u WAYLAND_DISPLAY -u XAUTHORITY -u DBUS_SESSION_BUS_ADDRESS XDG_RUNTIME_DIR=$T/run XDG_CONFIG_HOME=$T/conf XDG_DATA_HOME=$T/data XDG_CACHE_HOME=$T/cache \
  KWIN_SCREENSHOT_NO_PERMISSION_CHECKS=1 PULSE_SERVER=none timeout -k 5 60 dbus-run-session -- \
  kwin_wayland --virtual --width ${W:-1500} --height ${H:-900} --scale $SCALE --xwayland --no-lockscreen --no-global-shortcuts --no-kactivities --socket phase0 --exit-with-session $T/inner.sh > $T/log 2>&1
grep -E "Xft|Xwayland screen|${SHOW:-nothing}|scale of|uiScale|compositor|rror" $T/log | cut -c1-330 | head -${LINES_MAX:-12}
[ -n "${KEEP:-}" ] && cp $T/log $TOP/out/kwin.log; rm -rf $T
