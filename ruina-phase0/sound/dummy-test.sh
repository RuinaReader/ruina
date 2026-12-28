# no voice at all: only the dummy module can start
mkdir -p /run/private/onlydummy; ln -s /usr/lib/speech-dispatcher/speech-dispatcher-modules/sd_dummy /run/private/onlydummy/
sed 's|-l 3 >|-l 3 -m /run/private/onlydummy >|' speechd.sh > /run/private/speechd-dummy.sh
CONF=$HERE/speechd/conf-pipewire bash /run/private/speechd-dummy.sh bash -c '
  parec --raw --format=s16le --channels=1 --rate=48000 -d phase0_null.monitor > out/fb.raw & P=$!
  ./jrun.sh Missing; sleep 1; kill $P
  echo "  sound at the sink: $(od -An -v -td2 -w2 out/fb.raw | awk "\$1>100||\$1<-100{if(!f)f=NR; l=NR} END{if(f) printf \"from first to last loud sample %.2f s\", (l-f)/48000; else printf \"none\"}")"; rm out/fb.raw'
grep -ciE "dummy" out/speechd-log/speech-dispatcher.log >/dev/null; which sox paplay play 2>/dev/null
strings /usr/lib/speech-dispatcher/speech-dispatcher-modules/sd_dummy | grep -iE "play|\.wav|sorry|not working" | head
