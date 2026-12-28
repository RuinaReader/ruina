#!/bin/bash
# run-linux.sh [filter]: all cases of cases.txt, two at a time. nosys = only the app's fonts; sys = with the phone's /system/fonts from phone/sysfonts.
TOP=$(realpath "$(dirname "$0")/.."); cd "$TOP"; OUT=$TOP/out/linux; mkdir -p "$OUT" data/{css,hyph,backgrounds,logs,tts,fonts}; ulimit -c 0
export TOP OUT CP=$(cat desktop/build/classpath.txt)
one() { set -- $1; n=$1; SYS=; [[ $n == sys-* ]] && SYS=-Druina.sysfonts=$TOP/phone/sysfonts
  java -Xmx700m --enable-native-access=ALL-UNNAMED $SYS -Druina.engine.library=$TOP/../engine/native/lib-app/libcrengine_ng_jni.so \
   -Druina.data=$TOP/data -Druina.out=$OUT -Druina.raw=$TOP/android/app/src/main/assets/raw -Druina.books=$TOP/books -cp "$CP" phase0.MainKt "$@" > "$OUT/$n.log" 2>&1 || echo "FAILED $n"; }
export -f one
grep -E "${1:-.}" cases.txt | xargs -d '\n' -P 2 -I{} bash -c 'one "{}"'
echo "$(ls $OUT/*.json | wc -l) files"
