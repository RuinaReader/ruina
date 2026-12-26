const settings = yareader.settings;

function format(input) {
  let text = input.text.trim();
  const limit = settings.get("limit");
  if (text.length > limit) text = text.slice(0, limit).trimEnd() + "…";

  const isMarkdown = settings.get("format") === "markdown";
  const quote = isMarkdown ? text.split("\n").map((line) => "> " + line).join("\n") : "“" + text + "”";
  const source = settings.get("source") && input.book ? describe(input.book, isMarkdown) : "";
  if (!source) return quote;
  return quote + (isMarkdown ? "\n>\n> — " : "\n— ") + source;
}

function describe(book, isMarkdown) {
  const parts = [];
  if (settings.get("author") && book.authors.length) parts.push(book.authors.join(", "));
  if (book.title) parts.push(isMarkdown ? "*" + book.title + "*" : book.title);
  return parts.join(", ");
}

function remember(quote) {
  yareader.storage.set("last", [quote].concat(yareader.storage.get("last", [])).slice(0, 20));
}

yareader.onAction("copy", (input) => {
  const quote = format(input);
  yareader.copy(quote);
  remember(quote);
});

yareader.onAction("share", (input) => {
  const quote = format(input);
  yareader.share(quote);
  remember(quote);
});

yareader.onAction("last", () => {
  const isRussian = yareader.language.startsWith("ru");
  const last = yareader.storage.get("last", []);
  yareader.showText({
    title: isRussian ? "Последние цитаты" : "Last quotes",
    text: last.join("\n\n") || (isRussian ? "Пока ничего нет." : "There are none yet.")
  });
});
