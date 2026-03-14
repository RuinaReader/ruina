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
import android.widget.Toast
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.fragment.app.DialogFragment
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.appbar.MaterialToolbar
import io.gitlab.coolreader_ng.project_s.db.DBService
import io.gitlab.coolreader_ng.project_s.db.DBServiceAccessor
import io.gitlab.coolreader_ng.project_s.db.DBServiceBinder
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

class ReadingHistoryDialogFragment(
    var dbServiceAccessor: DBServiceAccessor? = null,
    var bookId: Long? = null
) : DialogFragment() {

    private lateinit var historyRecyclerView: RecyclerView
    private lateinit var adapter: HistoryAdapter
    private lateinit var readingChart: ReadingChartView
    private val bookTitleCache = mutableMapOf<Long, String>()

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

        readingChart = view.findViewById(R.id.readingChart)

        ViewCompat.setOnApplyWindowInsetsListener(view) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(0, systemBars.top, 0, systemBars.bottom)
            insets
        }

        readingChart.onDayClickListener = object : ReadingChartView.OnDayClickListener {
            override fun onDayClick(dayStats: ReadingChartView.DayStats) {
                if (dayStats.segments.isEmpty()) return
                
                dbServiceAccessor?.runWithService(object : DBServiceAccessor.Callback {
                    override fun run(binder: DBServiceBinder) {
                        val books = mutableListOf<String>()
                        var pending = dayStats.segments.size
                        dayStats.segments.forEach { (bookId, duration) ->
                            if (bookId <= 0) {
                                books.add("Unknown System Session: ${formatDuration(duration)}")
                                pending--
                                if (pending == 0) showDayToast(dayStats.label, books)
                            } else {
                                val cached = bookTitleCache[bookId]
                                if (cached != null) {
                                    books.add("$cached: ${formatDuration(duration)}")
                                    pending--
                                    if (pending == 0) showDayToast(dayStats.label, books)
                                } else {
                                    val fakeInfo = BookInfo()
                                    fakeInfo.id = bookId
                                    binder.findBooks(fakeInfo, object : DBService.BookSearchCallback {
                                        override fun onBooksFound(found: Collection<BookInfo>?) {
                                            val title = found?.firstOrNull()?.title ?: "Unknown Book ($bookId)"
                                            bookTitleCache[bookId] = title
                                            books.add("$title: ${formatDuration(duration)}")
                                            pending--
                                            if (pending == 0) showDayToast(dayStats.label, books)
                                        }
                                    })
                                }
                            }
                        }
                    }
                })
            }
        }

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

    private fun showDayToast(dayLabel: String, books: List<String>) {
        BackgroundThread.postGUI {
            val message = "Read on $dayLabel:\n" + books.joinToString("\n")
            Toast.makeText(context, message, Toast.LENGTH_LONG).show()
        }
    }

    private fun formatDuration(millis: Long): String {
        val seconds = millis / 1000
        val h = seconds / 3600
        val m = (seconds % 3600) / 60
        val s = seconds % 60
        return when {
            h > 0 -> "${h}h ${m}m"
            m > 0 -> "${m}m ${s}s"
            else -> "${s}s"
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
                                updateChart(sessions)
                            }
                        }
                    })
                } else {
                    binder.loadGlobalReadingHistory(object : DBService.ReadingSessionsLoadingCallback {
                        override fun onSessionsLoaded(sessions: List<ReadingSession>) {
                            BackgroundThread.postGUI {
                                adapter.setSessions(sessions)
                                updateChart(sessions)
                            }
                        }
                    })
                }
            }
        })
    }

    private fun updateChart(sessions: List<ReadingSession>) {
        val dayLabels = arrayOf("Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat")
        
        val stats = mutableListOf<ReadingChartView.DayStats>()
        for (i in 6 downTo 0) {
            val d = Calendar.getInstance()
            d.add(Calendar.DAY_OF_YEAR, -i)
            val label = dayLabels[d.get(Calendar.DAY_OF_WEEK) - 1]
            val dayStart = d.run { 
                set(Calendar.HOUR_OF_DAY, 0)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
                timeInMillis
            }
            val dayEnd = dayStart + 24 * 60 * 60 * 1000L
            
            val daySessions = sessions.filter { it.startTime in dayStart until dayEnd }
            val bookGroups = daySessions.groupBy { it.bookId }
                .map { (id, list) -> id to list.sumOf { it.duration } }
            
            stats.add(ReadingChartView.DayStats(label, bookGroups))
        }
        readingChart.setData(stats)
    }

    class CombinedSession(val bookId: Long, val dayLabel: String, var duration: Long, val lastStartTime: Long)

    inner class HistoryAdapter : RecyclerView.Adapter<HistoryAdapter.ViewHolder>() {
        private var displayItems = emptyList<CombinedSession>()
        private val dateFormat = SimpleDateFormat("MMM dd, yyyy", Locale.getDefault())

        @SuppressLint("NotifyDataSetChanged")
        fun setSessions(newSessions: List<ReadingSession>) {
            val dayFormat = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault())
            val grouped = newSessions.groupBy { session ->
                session.bookId.toString() + "_" + dayFormat.format(Date(session.startTime))
            }.map { (_, list) ->
                val first = list.first()
                val dayLabel = dateFormat.format(Date(first.startTime))
                CombinedSession(first.bookId, dayLabel, list.sumOf { it.duration }, list.maxOf { it.startTime })
            }.sortedByDescending { it.lastStartTime }
            
            displayItems = grouped
            notifyDataSetChanged()
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
            val view = LayoutInflater.from(parent.context).inflate(R.layout.reading_history_item, parent, false)
            return ViewHolder(view)
        }

        @SuppressLint("SetTextI18n")
        override fun onBindViewHolder(holder: ViewHolder, position: Int) {
            val item = displayItems[position]
            holder.dateText.text = item.dayLabel
            
            val totalSeconds = item.duration / 1000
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
                val cachedTitle = bookTitleCache[item.bookId]
                if (cachedTitle != null) {
                    holder.bookTitleText.text = cachedTitle
                } else {
                    holder.bookTitleText.text = "Loading title..."
                    dbServiceAccessor?.runWithService(object : DBServiceAccessor.Callback {
                        override fun run(binder: DBServiceBinder) {
                            val fakeBookInfo = BookInfo()
                            fakeBookInfo.id = item.bookId
                            binder.findBooks(fakeBookInfo, object : DBService.BookSearchCallback {
                                override fun onBooksFound(books: Collection<BookInfo>?) {
                                    BackgroundThread.postGUI {
                                        val title = books?.firstOrNull()?.title ?: "Unknown Book"
                                        bookTitleCache[item.bookId] = title
                                        holder.bookTitleText.text = title
                                    }
                                }
                            })
                        }
                    })
                }
            } else {
                holder.bookTitleText.visibility = View.GONE
            }
        }

        override fun getItemCount() = displayItems.size

        inner class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
            val dateText: TextView = view.findViewById(R.id.dateText)
            val durationText: TextView = view.findViewById(R.id.durationText)
            val bookTitleText: TextView = view.findViewById(R.id.bookTitleText)
        }
    }
}
