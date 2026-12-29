

package org.eu.nl.syu.yareader.db

import android.app.Service
import android.content.Intent
import android.os.Binder
import android.os.IBinder
import org.eu.nl.syu.yareader.core.SRLog
import org.eu.nl.syu.yareader.core.ThreadTaskQueue

/**
 * Keeps the library's database open while a part of the app needs it, see [DBServiceAccessor]. It is in the same process
 * as its users, so they get the [LibraryDatabase] itself.
 */
class DBService : Service() {

    class Connection(val library: LibraryDatabase) : Binder()

    private val queue = ThreadTaskQueue("db")
    private lateinit var connection: Connection

    override fun onCreate() {
        super.onCreate()
        log.debug("database service created")
        connection = Connection(LibraryDatabase(queue) { DBWrapper(openLibraryDatabase(this), AndroidLibraryPlatform) })
    }

    // If the system kills the service after onStartCommand() returns, recreate the service and call onStartCommand(),
    //  but do not redeliver the last intent.
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_STICKY

    override fun onBind(intent: Intent?): IBinder = connection

    override fun onDestroy() {
        log.info("DBService.onDestroy()")
        connection.library.close()
        queue.close(5000)
        super.onDestroy()
    }

    companion object {
        private val log = SRLog.create("dbsvc")
    }
}
