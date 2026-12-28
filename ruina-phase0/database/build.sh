#!/bin/sh
# Builds the test program: the app's own database classes (copied, not changed) over the desktop layer.
set -eu
D=$(cd "$(dirname "$0")" && pwd)
APP=${APP:-$(realpath "$D/../..")}
C=${GRADLE_CACHE:-$HOME/.gradle/caches/modules-2/files-2.1}
jar_of() { find "$C/$1/$2/$3" -name "$2-$3.jar" | head -1; }
STDLIB=$(jar_of org.jetbrains.kotlin kotlin-stdlib 2.3.10)
ANNOTATION=$(jar_of androidx.annotation annotation-jvm 1.9.1)
KOTLINC="$(jar_of org.jetbrains.kotlin kotlin-compiler-embeddable 2.3.10):$STDLIB:$(jar_of org.jetbrains.kotlin kotlin-script-runtime 2.3.10):$(jar_of org.jetbrains.kotlin kotlin-daemon-embeddable 2.3.10):$(jar_of org.jetbrains.kotlinx kotlinx-coroutines-core-jvm 1.8.0):$(jar_of org.jetbrains annotations 13.0):$(jar_of org.jetbrains.kotlin kotlin-reflect 2.2.21)"
CP="$STDLIB:$ANNOTATION:$D/lib/sqlite-jvm-2.7.1.jar:$D/lib/sqlite-bundled-jvm-2.7.1.jar:$D/lib/sqlite-jdbc-3.55.0.0.jar"

rm -rf "$D/work/app-src" "$D/work/classes"
mkdir -p "$D/work/app-src" "$D/work/classes"
P=$APP/app/src/main/kotlin/org/eu/nl/syu/yareader
for f in db/DBContract.kt db/DBOpenHelper.kt db/DBWrapper.kt db/DuplicateIdException.kt db/Handbook.kt \
         db/OverviewCacheRecord.kt models/BookInfo.kt models/FileInfo.kt models/DocumentFormat.kt \
         models/BookEncryption.kt models/SeriesIcon.kt reader/Bookmark.kt reader/ReadingSession.kt \
         audio/AudiobookModels.kt; do
    cp "$P/$f" "$D/work/app-src/$(echo "$f" | tr / _)"
done
cp "$APP/genrescollection/src/main/kotlin/eu/nl/syu/genrescollection/GenreRecord.kt" "$D/work/app-src/"

# The schema of older versions, from the history of the repository (read only).
for spec in 7:d1c986b 9:707f7ff 13:d679949 16:5314e3e 18:3f68619; do
    v=${spec%:*}; commit=${spec#*:}
    for name in DBContract DBOpenHelper; do
        path=$(git -C "$APP" ls-tree -r --name-only "$commit" | grep -E "/db/$name\.kt$" | head -1)
        git -C "$APP" show "$commit:$path" |
            sed -E "s/^package .*/package old.v$v/; /^import .*\.(db\.|db$)/d; s/^import .*\.(utils|core)\.SRLog$/import org.eu.nl.syu.yareader.core.SRLog/; s/^import .*\.SRLog$/import org.eu.nl.syu.yareader.core.SRLog/" \
            > "$D/work/app-src/old_v${v}_$name.kt"
    done
done

javac -nowarn -cp "$CP" -d "$D/work/classes" $(find "$D/src" -name '*.java')
java -Xmx1g -cp "$KOTLINC" org.jetbrains.kotlin.cli.jvm.K2JVMCompiler -no-stdlib -no-reflect -nowarn -jvm-target 25 \
    -classpath "$CP:$D/work/classes" -d "$D/work/classes" "$D/src" "$D/work/app-src"
printf '%s\n' "$CP:$D/work/classes" > "$D/work/classpath"
