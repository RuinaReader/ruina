yareader.onSpeech((text) => {
  if (yareader.settings.get("notes")) text = text.replace(/\s*\[\d{1,4}\]/g, "");
  if (yareader.settings.get("links")) text = text.replace(/https?:\/\/(?:www\.)?([^\s\/?#]+)[^\s]*/g, "$1");
  for (const line of yareader.settings.get("words").split("\n")) {
    const at = line.indexOf("=");
    const from = line.slice(0, at).trim();
    if (at > 0 && from) text = text.split(from).join(line.slice(at + 1).trim());
  }
  return text;
});
