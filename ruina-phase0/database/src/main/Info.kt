// Question 1: version, compile options, and the state of the generated files.
package phase0

fun info(files: List<String>) {
    for (engine in listOf("bundled", "jdbc", "android6", "android9", "android15")) {
        val file = java.io.File(scratch("info"), "x.db")
        println("$engine: SQLite ${one(engine, file, "SELECT sqlite_version()")}")
        println("  compile options: " + rows(engine, file, "PRAGMA compile_options").joinToString(" ") { it[0]!! }.ifEmpty { "(none reported)" })
    }
    for (path in files) {
        val file = java.io.File(path)
        println("$path (${file.length()} bytes), opened with bundled:")
        for (p in listOf("integrity_check", "quick_check", "user_version", "auto_vacuum", "page_size", "page_count", "freelist_count", "journal_mode", "encoding", "schema_version"))
            println("  $p = ${one("bundled", file, "PRAGMA $p")}")
        println("  foreign_key_check rows = ${rows("bundled", file, "PRAGMA foreign_key_check").size}; android_metadata = ${one("bundled", file, "SELECT locale FROM android_metadata")}")
        println("  rows: " + rows("bundled", file, "SELECT name FROM sqlite_master WHERE type='table' ORDER BY name").joinToString { "${it[0]} ${one("bundled", file, "SELECT COUNT(*) FROM ${it[0]}")}" })
        println("  triggers = ${one("bundled", file, "SELECT COUNT(*) FROM sqlite_master WHERE type='trigger'")}, views = ${one("bundled", file, "SELECT COUNT(*) FROM sqlite_master WHERE type='view'")}; recursive_triggers = ${one("bundled", file, "PRAGMA recursive_triggers")}")
    }
}
