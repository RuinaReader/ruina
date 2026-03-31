# AGENTS.md

## Book info path vs id

When navigating to BookInfo screen, prefer database id lookup instead of path lookup.

Routes:
- `BookInfoRoute(filePath: String, fromReader: Boolean = false, bookId: Long? = null)`

Loading strategy (in LibraryActivity composable):
1. If `route.bookId` is non-null, call `binder.findBooks(BookInfo().apply { id = route.bookId })` and take the first result.
2. Fallback to `binder.findBooksByPathName(lookupPath)` if id lookup returns nothing.

Call sites that create `BookInfoRoute` must pass `bookId = bookInfo.id` whenever available.

### Build / lint / typecheck commands
- `./gradlew :app:assembleDefaultDebug` (build)
