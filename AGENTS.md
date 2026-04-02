# AGENTS.md

## Project Overview

LXReader is an Android e-book reader app built with Kotlin, Jetpack Compose, and Material3. It uses crengine-ng as the native rendering engine.

## Build Commands

```bash
# Build debug APK (default flavor)
./gradlew :app:assembleDefaultDebug

# Build release APK (should not be used unless explicitly specified)
./gradlew :app:assembleDefaultRelease

# Build other flavors (should not be used unless explicitly specified)
./gradlew :app:assembleGplayDebug
./gradlew :app:assembleFdroidDebug

# Clean build
./gradlew clean

# Build all modules
./gradlew build
```

## Testing

```bash
# Run all unit tests
./gradlew test

# Run tests for specific flavor
./gradlew :app:defaultDebugUnitTest

# Run Android instrumentation tests
./gradlew connectedAndroidTest
```

## Book Info Navigation

When navigating to BookInfo screen, prefer database id lookup over path lookup.

Routes:

- `BookInfoRoute(filePath: String, fromReader: Boolean = false, bookId: Long? = null)`

Loading strategy (in LibraryActivity composable):

1. If `route.bookId` is non-null, call `binder.findBooks(BookInfo().apply { id = route.bookId })` and take the first result.
2. Fallback to `binder.findBooksByPathName(lookupPath)` if id lookup returns nothing.

Call sites that create `BookInfoRoute` must pass `bookId = bookInfo.id` whenever available.

## Code Style

### Kotlin Conventions

- Use **Kotlin official code style** (`kotlin.code.style=official` in gradle.properties)
- Target JVM 21 (`compileSdk = 36`, `minSdk = 23`)

### Imports

- Group imports: Android framework → AndroidX → Compose → Kotlin stdlib → Project packages
- Use wildcard imports sparingly; prefer specific imports
- Alphabetize imports within groups

### Naming Conventions

- Classes: PascalCase (`LibraryViewModel`, `BookInfo`)
- Functions/properties: camelCase (`loadRecentBooks`, `catalogBooks`)
- Constants: SCREAMING_SNAKE_CASE (`EXTRA_ORIGINAL_FILENAME`)
- Composables: PascalCase ending with "Screen" or "Sheet" (`LibraryScreen`, `ReaderTocSheet`)
- Private backing fields: `_underscore` prefix for StateFlow (`_recentBooks`)

### Compose Patterns

- Use `@Composable` functions for UI components
- Expose public `StateFlow`/`State` properties, keep `MutableStateFlow` private
- Use `collectAsState()` in composables to observe state
- Prefer Material3 components from `androidx.compose.material3`
- Use `@file:OptIn()` for experimental APIs at file level

### Architecture

- ViewModels extend `AndroidViewModel` for Application context access
- Use `viewModelScope` for coroutine launching
- Database access via `DBServiceAccessor`/`DBServiceBinder` callback pattern
- Navigation uses Jetpack Navigation Compose with type-safe routes (`@Serializable`)

### Error Handling

- Use `try-catch` for IO operations and JNI interactions
- Log errors via `SRLog` (custom logging wrapper): `SRLog.create("tag")`
- Return sensible defaults on error (empty lists, null)

### File Headers

- License header required: GPL v3 for original code
- Include attribution comment for derived code (e.g., CoolReader)

## Package Structure

```txt
org.eu.nl.syu.yareader/
├── db/                    # Database services and contracts
├── viewmodel/             # ViewModel classes
├── ui/screens/            # Composable screen functions
│   ├── library/           # Library/book management screens
│   ├── reader/            # Reader view screens
│   ├── settings/          # Settings screen
│   ├── debug/             # Debug screens
│   └── onboarding/        # First-run screens
├── reader/helpers/        # Reader helper classes
└── backup/                # Backup/restore functionality

eu.nl.syu.genrescollection/  # Genre data module
```

## Key Patterns

### StateFlow Pattern in ViewModels

```kotlin
private val _items = MutableStateFlow<List<T>>(emptyList())
val items: StateFlow<List<T>> = _items.asStateFlow()
```

### Navigation Route Pattern

```kotlin
@Serializable
data class MyRoute(val id: Long, val param: String = "")
```

### DB Service Access Pattern

```kotlin
dbServiceAccessor.runWithService(object : DBServiceAccessor.Callback {
    override fun run(binder: DBServiceBinder) {
        binder.doOperation(..., callback)
    }
})
```
