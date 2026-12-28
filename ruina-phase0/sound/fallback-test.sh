# who really speaks when the configured module is missing?
cp -r "$HERE/speechd/conf-pipewire" /run/private/nomodule; sed -i 's/^AddModule.*/AddModule "espeak-ng" "sd_not_installed" "espeak-ng.conf"/' /run/private/nomodule/speechd.conf
# and when no module at all can start: an empty module folder
mkdir -p /run/private/nomods; sed 's|-l 3 >|-l 3 -m /run/private/nomods >|' speechd.sh > /run/private/speechd-nomods.sh
for how in "speechd.sh" "/run/private/speechd-nomods.sh"; do
  echo "== $how"
  CONF=/run/private/nomodule bash $how bash -c '
    parec --raw --format=s16le --channels=1 --rate=48000 -d phase0_null.monitor > out/fb.raw & P=$!
    ./jrun.sh Missing & J=$!; sleep 1.5; pactl list sink-inputs | grep -E "application.process.binary"; wait $J; kill $P
    echo "  seconds with sound at the sink: $(od -An -v -td2 -w2 out/fb.raw | awk "\$1>100||\$1<-100{n++} END{printf \"%.2f\", n/48000}")"; rm out/fb.raw'
  grep -E "Module .*(loaded|started)|fallback|Exec of module|No output module" out/speechd-log/speech-dispatcher.log | grep -v "LINE here" | cut -c 40-200 | sort | uniq -c | head -8
done
