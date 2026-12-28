#!/bin/bash
# Test media, all made here. Nothing of the user's.
set -e
cd "$(dirname "$0")/media"
F="ffmpeg -nostdin -y -v error"
# 30 s sine of 440 Hz for pitch and speed
$F -f lavfi -i "sine=frequency=440:sample_rate=48000:duration=30" -ac 1 -c:a pcm_s16le sine.wav
$F -i sine.wav -c:a libmp3lame -b:a 96k sine.mp3
# 120 s of seeded white noise, in every format the app's scanner accepts: exact seeking is checked by correlation
$F -f lavfi -i "anoisesrc=r=48000:a=0.3:c=white:seed=4711:d=120" -ac 1 -c:a pcm_s16le noise.wav
$F -i noise.wav -c:a libmp3lame -b:a 128k noise_cbr.mp3
$F -i noise.wav -c:a libmp3lame -q:a 4 noise_vbr.mp3
$F -i noise.wav -c:a aac -b:a 128k noise.m4a
$F -i noise.wav -c:a aac -b:a 128k -f adts noise.aac
$F -i noise.wav -c:a flac noise.flac
$F -i noise.wav -c:a libvorbis -q:a 4 noise.ogg
$F -i noise.wav -c:a libopus -b:a 96k noise.opus
# a long VBR mp3 whose bit rate really varies: 40 min, loud noise alternating with near silence.
# Without a seek table this is the hard case for seeking.
$F -f lavfi -i "anoisesrc=r=44100:a=0.4:c=white:seed=99:d=2400" \
   -af "volume='if(lt(mod(t,600),300),1,0.002)':eval=frame" -ac 1 -c:a libmp3lame -q:a 4 long_vbr.mp3
$F -i long_vbr.mp3 -c:a copy -write_xing 0 long_vbr_noxing.mp3
# an .m4b with title tags, chapters (one in Russian) and a cover
$F -f lavfi -i "color=c=0x7a1f1f:s=300x300:d=1" -frames:v 1 cover.jpg
cat > chapters.txt <<'META'
;FFMETADATA1
title=Книга испытаний
artist=Phase Zero Narrator
album=Proof of Concept
album_artist=Nobody
track=3
genre=Audiobook
[CHAPTER]
TIMEBASE=1/1000
START=0
END=20000
title=Chapter 1: Beginning
[CHAPTER]
TIMEBASE=1/1000
START=20000
END=45500
title=Глава 2: Середина
[CHAPTER]
TIMEBASE=1/1000
START=45500
END=60000
title=Chapter 3 = End; #1
META
sed -i 's/title=Chapter 3 = End; #1/title=Chapter 3 \\= End\\; \\#1/' chapters.txt
$F -f lavfi -i "sine=frequency=330:sample_rate=44100:duration=60" -i chapters.txt -i cover.jpg \
   -map 0:a -map 2:v -map_metadata 1 -map_chapters 1 -c:a aac -b:a 64k -c:v copy -disposition:v attached_pic -f mp4 book.m4b
$F -i sine.wav -i cover.jpg -map 0:a -map 1:v -c:a libmp3lame -b:a 96k -c:v copy -id3v2_version 3 \
   -metadata title="Tagged MP3" -metadata artist="Some Author" -disposition:v attached_pic cover.mp3
# damaged files
head -c 20000 /dev/urandom > garbage.mp3
head -c 20000 /dev/urandom > garbage.m4b
: > empty.mp3
printf 'this is not audio at all\n' > text.m4b
# truncated: the index of this m4a is at the end, so cutting loses it
head -c $(( $(stat -c %s noise.m4a) / 2 )) noise.m4a > truncated_noindex.m4a
$F -i noise.wav -c:a aac -b:a 128k -movflags +faststart faststart.m4a
head -c $(( $(stat -c %s faststart.m4a) / 2 )) faststart.m4a > truncated_faststart.m4a
head -c $(( $(stat -c %s noise_cbr.mp3) / 2 )) noise_cbr.mp3 > truncated.mp3
# zeros punched into the middle
cp noise_cbr.mp3 holed.mp3
dd if=/dev/zero of=holed.mp3 bs=1000 seek=500 count=300 conv=notrunc status=none
