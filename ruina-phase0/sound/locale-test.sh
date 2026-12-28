#!/bin/bash
# inside sandbox-x11.sh
export LOCPATH="$HERE/out/locales-all"
mkdir -p "$LOCPATH"
for l in ru_RU de_DE en_US C; do
  [ -d "$LOCPATH/$l.UTF-8" ] || localedef -i "${l/C/POSIX}" -f UTF-8 "$LOCPATH/$l.UTF-8" 2>/dev/null
done
for loc in ru_RU.UTF-8 de_DE.UTF-8 en_US.UTF-8 C.UTF-8 C; do
  echo "LC_ALL=$loc"
  LC_ALL=$loc ./jrun.sh Locale4 2>&1 | grep -v '^$'
  LC_ALL=$loc JDK_JAVA_OPTIONS=-Dnofix=true ./jrun.sh Locale4 2>&1 | grep -v 'NOTE: Picked up\|at start'
done
echo "LANG=ru_RU.UTF-8 only (the usual desktop case)"
env -u LC_ALL LANG=ru_RU.UTF-8 JDK_JAVA_OPTIONS=-Dnofix=true ./jrun.sh Locale4 2>&1 | grep -v 'NOTE: Picked up'
for what in jvm awt "awt gtk" gtk "gtk disable" live; do
  echo "stays cured? $what (LC_ALL=ru_RU.UTF-8)"
  LC_ALL=ru_RU.UTF-8 ./jrun.sh Locale4 $what 2>&1 | grep -v '^$'
done
