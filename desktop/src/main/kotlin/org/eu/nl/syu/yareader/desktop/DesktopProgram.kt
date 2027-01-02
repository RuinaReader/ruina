/*
 * Ruina - An open-source ebook reader
 * Copyright (C) 2026 Ruina Contributors
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */

package org.eu.nl.syu.yareader.desktop

import java.io.File
import java.io.IOException
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.eu.nl.syu.yareader.AppServices
import org.eu.nl.syu.yareader.backup.Backup
import org.eu.nl.syu.yareader.core.SRLog
import org.eu.nl.syu.yareader.core.TaskQueue
import org.eu.nl.syu.yareader.core.TaskQueues
import org.eu.nl.syu.yareader.core.Utils
import org.eu.nl.syu.yareader.core.asDispatcher
import org.eu.nl.syu.yareader.desktop.engine.DesktopEngine
import org.eu.nl.syu.yareader.desktop.extensions.DesktopExtensionPlatform
import org.eu.nl.syu.yareader.desktop.extensions.DesktopExtensionStore
import org.eu.nl.syu.yareader.desktop.extensions.ScriptHosts
import org.eu.nl.syu.yareader.desktop.library.AutoBackup
import org.eu.nl.syu.yareader.desktop.library.DesktopBackupDevice
import org.eu.nl.syu.yareader.desktop.library.DesktopLastPage
import org.eu.nl.syu.yareader.desktop.library.DesktopLibrary
import org.eu.nl.syu.yareader.desktop.library.DesktopScreen
import org.eu.nl.syu.yareader.desktop.library.DesktopSync
import org.eu.nl.syu.yareader.desktop.library.LibraryImports
import org.eu.nl.syu.yareader.desktop.platform.JsonFileStore
import org.eu.nl.syu.yareader.desktop.platform.ProgramEnd
import org.eu.nl.syu.yareader.desktop.platform.ProgramFiles
import org.eu.nl.syu.yareader.desktop.platform.ProgramLog
import org.eu.nl.syu.yareader.desktop.platform.SingleInstance
import org.eu.nl.syu.yareader.desktop.platform.ThreadTaskQueue
import org.eu.nl.syu.yareader.desktop.platform.XdgFolders
import org.eu.nl.syu.yareader.desktop.sound.DesktopAudio
import org.eu.nl.syu.yareader.desktop.sound.DesktopSpeech
import org.eu.nl.syu.yareader.desktop.sound.MprisControls
import org.eu.nl.syu.yareader.desktop.sound.SoundTurns
import org.eu.nl.syu.yareader.desktop.sync.DesktopDirect
import org.eu.nl.syu.yareader.desktop.window.DesktopPreferences
import org.eu.nl.syu.yareader.desktop.window.ScreenScale
import org.eu.nl.syu.yareader.extensions.ExtensionManager
import org.eu.nl.syu.yareader.library.BookDecryption
import org.eu.nl.syu.yareader.library.BookStorage
import org.eu.nl.syu.yareader.library.DecryptedSources
import org.eu.nl.syu.yareader.library.ImportJob
import org.eu.nl.syu.yareader.library.ImportListener
import org.eu.nl.syu.yareader.library.PlainFolder
import org.eu.nl.syu.yareader.library.Trash
import org.eu.nl.syu.yareader.playback.MediaControls
import org.eu.nl.syu.yareader.reader.PageBackgrounds
import org.eu.nl.syu.yareader.reader.ReaderEngineObjectsAccessor
import org.eu.nl.syu.yareader.settings.PropNames
import org.eu.nl.syu.yareader.sync.DeviceSync

/** The running program: what has to be there before anything else, made in the only safe order. */
class DesktopProgram private constructor(
    val files: ProgramFiles,
    val folders: XdgFolders,
    val instance: SingleInstance,
    val settings: JsonFileStore,
    val library: DesktopLibrary,
) {
    /** Steps are added by whatever is started later; giving back the lock is always the last one. */
    val end = ProgramEnd { message, cause -> if (cause == null) log.error(message) else log.error(message, cause) }

    /** The folder that the user has chosen, null if there is none. */
    val libraryFolder: File? get() = settings.getString(PropNames.App.SYNC_DIR)?.ifEmpty { null }?.let(::File)

    /** Before the user chooses another one: otherwise the library couldn't tell the books of both. */
    fun rememberLibraryFolder() {
        val folder = libraryFolder ?: return
        library.withLibrary { it.rememberLibraryFolder(folder.path) }
    }

    val storage = BookStorage(
        folders.books, library = { libraryFolder?.let(::PlainFolder) }, trash = Trash(File(folders.state, "trash.json"), settings)
    )
    private val sources = DecryptedSources(JsonFileStore.open(File(folders.state, "decrypted-sources.json")))
    val screen = DesktopScreen(ScreenScale.read())
    val sync = DeviceSync(DesktopSync(library, storage, sources, File(folders.state, "sync/memory.json"), settings, DesktopDirect(File(folders.state, "devices"), storage, settings)) { libraryFolder })

    val backup = Backup(library, settings, DesktopBackupDevice(screen), sync, File(folders.state, "series-icons.json"))
    val autoBackup = AutoBackup(backup, settings, JsonFileStore.open(File(folders.state, "backups.json"))) { libraryFolder }

    val scriptHosts = ScriptHosts(files.scriptHost)
    val extensions = ExtensionManager(DesktopExtensionStore(folders), DesktopExtensionPlatform(scriptHosts, ::showMessage))
    private val decryption = BookDecryption(extensions, settings, sources, folders.temporary)
    val preferences = DesktopPreferences()
    val logBook = ProgramLog(File(folders.state, "logs"))

    /** Another one for tests: a page on which something moves is never finished. */
    internal var mayMove: () -> Boolean = preferences::areAnimationsOn
    val lastPage = DesktopLastPage(JsonFileStore.open(File(folders.state, "last-book.json")))
    val audio: DesktopAudio = DesktopAudio(
        library, JsonFileStore.open(File(folders.state, "audiobooks.json")), { libraryFolder }, File(folders.cache, "covers"), { sound }, ::showMessage
    )
    val services: DesktopServices = DesktopServices(
        settings, storage, library, decryption, { libraryFolder }, files,
        PageBackgrounds(File(folders.data, "backgrounds"), files), JsonFileStore.open(File(folders.state, "series-suggestions.json")),
        lastPage, screen, mayMove = { mayMove() }, audio = audio, ownExtensions = extensions
    )

    val speech = DesktopSpeech(folders, settings)

    /** Another one for tests, before the first use. */
    internal var mediaControls: () -> MediaControls = { MprisControls() }
    private val startedSound = lazy { SoundTurns(mediaControls()) { showWindow() } }
    val sound: SoundTurns by startedSound

    /** Set by the window: brings it to the front. */
    @Volatile
    var showWindow: () -> Unit = {}

    /** Set by the window: saves the open book. Returns when the library has been asked to do that. */
    @Volatile
    var closeReader: () -> Unit = {}

    /** Without one, the program has a single thing to do and has not read anything. */
    @Volatile
    var hasWindow = false

    val imports = LibraryImports(this, JsonFileStore.open(File(folders.state, "library.json")))

    fun importJob(listener: ImportListener): ImportJob {
        val isPdfSupported = ReaderEngineObjectsAccessor.peekEngineObjects()?.engine?.isPdfSupportEnabled() ?: false
        return ImportJob(storage, library, extensions, decryption, sources, folders.temporary, isPdfSupported, listener)
    }

    init {
        AppServices.current = services
        DeviceSync.current = sync
        Utils.useDpi(screen.dpi)
        end.addStep("reader", 5.seconds, isUrgent = true) { closeReader() }
        end.addStep("audiobook", 3.seconds, isUrgent = true) { runBlocking { audio.close() } }
        end.addStep("sound", 3.seconds) {
            speech.close()
            if (startedSound.isInitialized()) sound.close()
        }
        end.addStep("extensions", 2.seconds) {
            // What they have stored is saved on the thread of the window
            if (hasWindow) runBlocking { withContext(TaskQueues.main.asDispatcher()) { extensions.close() } }
            scriptHosts.close()
        }
        end.addStep("imports", 2.seconds) { imports.close() }
        end.addStep("preferences", 1.seconds) { preferences.close() }
        end.addStep("sync", 10.seconds) { runBlocking { if (hasWindow) sync.finish() else sync.close() } }
        end.addStep("library", 5.seconds, isUrgent = true) { library.close() }
    }

    private fun showMessage(text: String) = services.showMessage(text)

    /** Ends the program. */
    fun end(status: Int = 0): Nothing {
        end.addStep("lock", 1.seconds) { instance.close() }
        end.end(status)
    }

    companion object {
        private val log = SRLog.create("program")

        /**
         * @param main the queue that may touch the screen
         * @param toOpen files that the program was started with
         * @return null if the program runs already. It has got the files then, and this start is over
         * @throws IOException if the folders can't be used, or the program that runs already doesn't answer
         */
        @Throws(IOException::class)
        fun start(files: ProgramFiles, folders: XdgFolders, main: TaskQueue, toOpen: List<File> = emptyList()): DesktopProgram? {
            folders.create()
            // Before the settings are read: two programs would undo each other's changes
            val instance = when (val result = SingleInstance.start(folders, toOpen)) {
                is SingleInstance.Result.Started -> result.instance
                SingleInstance.Result.HandedOver -> return null
                SingleInstance.Result.NotAnswering -> throw IOException("Ruina runs already, but it doesn't answer")
            }
            folders.emptyTemporary()
            val settings = JsonFileStore.open(File(folders.settings, "settings.json"))
            settings.damagedFile?.let { log.error("the settings were damaged, the file is '$it' now") }
            TaskQueues.main = main
            TaskQueues.engine = ThreadTaskQueue("engine")
            TaskQueues.finder = { if (main.isCurrent) main else ThreadTaskQueue.current() }
            DesktopEngine.install(files)
            val library = DesktopLibrary(ThreadTaskQueue("db"), folders.database, File(folders.temporary, "sqlite"))
            return DesktopProgram(files, folders, instance, settings, library)
        }
    }
}
