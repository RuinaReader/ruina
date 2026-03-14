package io.gitlab.coolreader_ng.project_s

import android.annotation.SuppressLint
import android.app.Dialog
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.WindowManager
import android.widget.TextView
import androidx.fragment.app.DialogFragment
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.appbar.MaterialToolbar
import io.gitlab.coolreader_ng.project_s.db.DBService
import io.gitlab.coolreader_ng.project_s.db.DBServiceAccessor
import io.gitlab.coolreader_ng.project_s.db.DBServiceBinder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class ReadingHistoryDialogFragment(
    var dbServiceAccessor: DBServiceAccessor? = null,
    var bookId: Long? = null
) : DialogFragment() {

    private lateinit var historyRecyclerView: RecyclerView
    private lateinit var adapter: HistoryAdapter

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View? {
        val view = inflater.inflate(R.layout.reading_history_panel, container, false)
        val topAppBar = view.findViewById<MaterialToolbar>(R.id.topAppBar)
        
        if (bookId != null) {
            topAppBar.title = getString(R.string.reading_history) + " (Book)"
        }
        
        topAppBar.setNavigationOnClickListener {
            dismiss()
        }

        historyRecyclerView = view.findViewById(R.id.historyRecyclerView)
        historyRecyclerView.layoutManager = LinearLayoutManager(context)
        adapter = HistoryAdapter()
        historyRecyclerView.adapter = adapter

        loadHistory()

        return view
    }

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val dialog = super.onCreateDialog(savedInstanceState)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        return dialog
    }

    override fun onStart() {
        super.onStart()
        dialog?.let { dialog ->
            val metrics = resources.displayMetrics
            val displayWidth = metrics.widthPixels
            val displayHeight = metrics.heightPixels
            val layoutParams = WindowManager.LayoutParams()
            val oldParams = dialog.window?.attributes
            if (oldParams != null) {
                layoutParams.copyFrom(oldParams)
            } else {
                layoutParams.height = WindowManager.LayoutParams.WRAP_CONTENT
            }
            val asDialog = arguments?.getBoolean("asDialog", false) ?: false
            if (asDialog) {
                val sw = (displayWidth * 0.90f).toInt()
                val sh = (displayHeight * 0.90f).toInt()
                val mw = Utils.convertUnits(600f, from = Utils.Units.DP, to = Utils.Units.PX).toInt()
                val mh = Utils.convertUnits(800f, from = Utils.Units.DP, to = Utils.Units.PX).toInt()
                layoutParams.width = if (sw > mw) mw else sw
                layoutParams.height = if (sh > mh) mh else sh
            } else {
                layoutParams.width = WindowManager.LayoutParams.MATCH_PARENT
                layoutParams.height = WindowManager.LayoutParams.MATCH_PARENT
            }
            dialog.window?.attributes = layoutParams
        }
    }

    private fun loadHistory() {
        dbServiceAccessor?.runWithService(object : DBServiceAccessor.Callback {
            override fun run(binder: DBServiceBinder) {
                if (bookId != null) {
                    binder.loadBookReadingHistory(bookId!!, object : DBService.ReadingSessionsLoadingCallback {
                        override fun onSessionsLoaded(sessions: List<ReadingSession>) {
                            BackgroundThread.postGUI {
                                adapter.setSessions(sessions)
                            }
                        }
                    })
                } else {
                    binder.loadGlobalReadingHistory(object : DBService.ReadingSessionsLoadingCallback {
                        override fun onSessionsLoaded(sessions: List<ReadingSession>) {
                            BackgroundThread.postGUI {
                                adapter.setSessions(sessions)
                            }
                        }
                    })
                }
            }
        })
    }

    inner class HistoryAdapter : RecyclerView.Adapter<HistoryAdapter.ViewHolder>() {
        private var sessions = emptyList<ReadingSession>()
        private val dateFormat = SimpleDateFormat("MMM dd, yyyy HH:mm", Locale.getDefault())

        @SuppressLint("NotifyDataSetChanged")
        fun setSessions(newSessions: List<ReadingSession>) {
            sessions = newSessions
            notifyDataSetChanged()
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
            val view = LayoutInflater.from(parent.context).inflate(R.layout.reading_history_item, parent, false)
            return ViewHolder(view)
        }

        @SuppressLint("SetTextI18n")
        override fun onBindViewHolder(holder: ViewHolder, position: Int) {
            val session = sessions[position]
            holder.dateText.text = dateFormat.format(Date(session.startTime))
            
            val totalSeconds = session.duration / 1000
            val hours = totalSeconds / 3600
            val minutes = (totalSeconds % 3600) / 60
            val seconds = totalSeconds % 60
            
            val timeString = if (hours > 0) {
                String.format(Locale.getDefault(), "%dh %02dm %02ds", hours, minutes, seconds)
            } else {
                String.format(Locale.getDefault(), "%dm %02ds", minutes, seconds)
            }
            holder.durationText.text = timeString
            
            if (bookId == null) {
                holder.bookTitleText.visibility = View.VISIBLE
                
                // Fetch book title asynchronously if global history
                holder.bookTitleText.text = "Loading title..."
                dbServiceAccessor?.runWithService(object : DBServiceAccessor.Callback {
                    override fun run(binder: DBServiceBinder) {
                        val fakeBookInfo = BookInfo()
                        fakeBookInfo.id = session.bookId
                        binder.findBooks(fakeBookInfo, object : DBService.BookSearchCallback {
                            override fun onBooksFound(books: Collection<BookInfo>?) {
                                BackgroundThread.postGUI {
                                    val title = books?.firstOrNull()?.title ?: "Unknown Book"
                                    holder.bookTitleText.text = title
                                }
                            }
                        })
                    }
                })
            } else {
                holder.bookTitleText.visibility = View.GONE
            }
        }

        override fun getItemCount() = sessions.size

        inner class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
            val dateText: TextView = view.findViewById(R.id.dateText)
            val durationText: TextView = view.findViewById(R.id.durationText)
            val bookTitleText: TextView = view.findViewById(R.id.bookTitleText)
        }
    }
}
