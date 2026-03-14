package org.eu.nl.syu.yareader.ui.screens.history

import android.annotation.SuppressLint
import android.widget.Toast
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import org.eu.nl.syu.yareader.BackgroundThread
import org.eu.nl.syu.yareader.BookInfo
import org.eu.nl.syu.yareader.R
import org.eu.nl.syu.yareader.ReadingSession
import org.eu.nl.syu.yareader.db.DBService
import org.eu.nl.syu.yareader.db.DBServiceAccessor
import org.eu.nl.syu.yareader.db.DBServiceBinder
import java.text.SimpleDateFormat
import java.util.*
import kotlin.math.max

data class DayStats(val label: String, val segments: List<Pair<Long, Long>>)

class CombinedSession(
    val bookId: Long,
    val dayLabel: String,
    val duration: Long,
    val lastStartTime: Long
)

// Standard colors port
private val standardColors = listOf(
    Color(0xFF4285F4), // Blue
    Color(0xFFEA4335), // Red
    Color(0xFFFBBC05), // Yellow
    Color(0xFF34A853), // Green
    Color(0xFFAA00FF), // Purple
    Color(0xFFFF6D00), // Orange
    Color(0xFF00B8D4), // Cyan
    Color(0xFFD81B60), // Pink
    Color(0xFF1E88E5), // Light Blue
    Color(0xFF43A047), // Dark Green
    Color(0xFFF4511E), // Deep Orange
    Color(0xFFFB8C00), // Amber
    Color(0xFF3949AB), // Indigo
    Color(0xFF8E24AA), // Dark Purple
    Color(0xFFC0CA33)  // Lime
)

private val bookColors = mutableMapOf<Long, Color>()
private fun getBookColor(bookId: Long): Color {
    return bookColors.getOrPut(bookId) {
        standardColors[bookColors.size % standardColors.size]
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReadingHistoryScreen(
    dbServiceAccessor: DBServiceAccessor?,
    bookId: Long? = null,
    onNavigateBack: () -> Unit
) {
    val context = LocalContext.current
    var sessions by remember { mutableStateOf<List<ReadingSession>>(emptyList()) }
    var chartData by remember { mutableStateOf<List<DayStats>>(emptyList()) }
    val bookTitleCache = remember { mutableStateMapOf<Long, String>() }

    LaunchedEffect(dbServiceAccessor, bookId) {
        dbServiceAccessor?.runWithService(object : DBServiceAccessor.Callback {
            override fun run(binder: DBServiceBinder) {
                if (bookId != null) {
                    binder.loadBookReadingHistory(bookId, object : DBService.ReadingSessionsLoadingCallback {
                        override fun onSessionsLoaded(loadedSessions: List<ReadingSession>) {
                            BackgroundThread.postGUI {
                                sessions = loadedSessions
                                chartData = calculateChartData(loadedSessions)
                            }
                        }
                    })
                } else {
                    binder.loadGlobalReadingHistory(object : DBService.ReadingSessionsLoadingCallback {
                        override fun onSessionsLoaded(loadedSessions: List<ReadingSession>) {
                            BackgroundThread.postGUI {
                                sessions = loadedSessions
                                chartData = calculateChartData(loadedSessions)
                            }
                        }
                    })
                }
            }
        })
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (bookId != null) "${stringResource(R.string.reading_history)} (Book)" else stringResource(R.string.reading_history)) },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
        ) {
            ReadingChart(
                data = chartData,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(200.dp)
                    .padding(16.dp),
                onDayClick = { dayStats ->
                    if (dayStats.segments.isEmpty()) return@ReadingChart
                    
                    dbServiceAccessor?.runWithService(object : DBServiceAccessor.Callback {
                        override fun run(binder: DBServiceBinder) {
                            val books = mutableListOf<String>()
                            var pending = dayStats.segments.size
                            dayStats.segments.forEach { (currentBookId, duration) ->
                                if (currentBookId <= 0) {
                                    books.add("Unknown System Session: ${formatDuration(duration)}")
                                    pending--
                                    if (pending == 0) showDayToast(context, dayStats.label, books)
                                } else {
                                    val cached = bookTitleCache[currentBookId]
                                    if (cached != null) {
                                        books.add("$cached: ${formatDuration(duration)}")
                                        pending--
                                        if (pending == 0) showDayToast(context, dayStats.label, books)
                                    } else {
                                        val fakeInfo = BookInfo()
                                        fakeInfo.id = currentBookId
                                        binder.findBooks(fakeInfo, object : DBService.BookSearchCallback {
                                            override fun onBooksFound(found: Collection<BookInfo>?) {
                                                val title = found?.firstOrNull()?.title ?: "Unknown Book ($currentBookId)"
                                                BackgroundThread.postGUI { bookTitleCache[currentBookId] = title }
                                                books.add("$title: ${formatDuration(duration)}")
                                                pending--
                                                if (pending == 0) showDayToast(context, dayStats.label, books)
                                            }
                                        })
                                    }
                                }
                            }
                        }
                    })
                }
            )

            HorizontalDivider()

            val displayItems = remember(sessions) { formatSessions(sessions) }
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 16.dp)
            ) {
                items(displayItems) { item ->
                    HistoryItemView(
                        item = item,
                        bookId = bookId,
                        bookTitleCache = bookTitleCache,
                        dbServiceAccessor = dbServiceAccessor
                    )
                    HorizontalDivider()
                }
            }
        }
    }
}

@Composable
fun HistoryItemView(
    item: CombinedSession,
    bookId: Long?,
    bookTitleCache: MutableMap<Long, String>,
    dbServiceAccessor: DBServiceAccessor?
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(text = item.dayLabel, style = MaterialTheme.typography.titleMedium)
            
            val totalSeconds = item.duration / 1000
            val hours = totalSeconds / 3600
            val minutes = (totalSeconds % 3600) / 60
            val seconds = totalSeconds % 60
            
            val timeString = if (hours > 0) {
                String.format(Locale.getDefault(), "%dh %02dm %02ds", hours, minutes, seconds)
            } else {
                String.format(Locale.getDefault(), "%dm %02ds", minutes, seconds)
            }
            Text(text = timeString, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
        }

        if (bookId == null) {
            Spacer(modifier = Modifier.height(4.dp))
            val cachedTitle = bookTitleCache[item.bookId]
            if (cachedTitle != null) {
                Text(text = cachedTitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                Text(text = "Loading title...", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                LaunchedEffect(item.bookId) {
                    dbServiceAccessor?.runWithService(object : DBServiceAccessor.Callback {
                        override fun run(binder: DBServiceBinder) {
                            val fakeBookInfo = BookInfo().apply { id = item.bookId }
                            binder.findBooks(fakeBookInfo, object : DBService.BookSearchCallback {
                                override fun onBooksFound(books: Collection<BookInfo>?) {
                                    BackgroundThread.postGUI {
                                        val title = books?.firstOrNull()?.title ?: "Unknown Book"
                                        bookTitleCache[item.bookId] = title
                                    }
                                }
                            })
                        }
                    })
                }
            }
        }
    }
}

private fun showDayToast(context: android.content.Context, dayLabel: String, books: List<String>) {
    BackgroundThread.postGUI {
        val message = "Read on $dayLabel:\n" + books.joinToString("\n")
        Toast.makeText(context, message, Toast.LENGTH_LONG).show()
    }
}

private fun calculateChartData(sessions: List<ReadingSession>): List<DayStats> {
    val dayLabels = arrayOf("Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat")
    val stats = mutableListOf<DayStats>()
    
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
        
        stats.add(DayStats(label, bookGroups))
    }
    return stats
}

@SuppressLint("SimpleDateFormat")
private fun formatSessions(sessions: List<ReadingSession>): List<CombinedSession> {
    val dateFormat = SimpleDateFormat("MMM dd, yyyy", Locale.getDefault())
    val dayFormat = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault())
    
    return sessions.groupBy { session ->
        session.bookId.toString() + "_" + dayFormat.format(Date(session.startTime))
    }.map { (_, list) ->
        val first = list.first()
        val dayLabel = dateFormat.format(Date(first.startTime))
        CombinedSession(first.bookId, dayLabel, list.sumOf { it.duration }, list.maxOf { it.startTime })
    }.sortedByDescending { it.lastStartTime }
}

@Composable
fun ReadingChart(
    data: List<DayStats>,
    modifier: Modifier = Modifier,
    onDayClick: (DayStats) -> Unit
) {
    if (data.isEmpty()) return
    val maxDuration = remember(data) {
        max(1L, data.maxOfOrNull { day -> day.segments.sumOf { it.second } } ?: 1L)
    }
    
    val dpToPx = with(LocalDensity.current) { 1.dp.toPx() }
    val twelveSp = with(LocalDensity.current) { 12.dp.toPx() }
    
    val leftPadding = 16f * dpToPx
    val rightPadding = 48f * dpToPx
    val bottomPadding = 24f * dpToPx
    val topPadding = 16f * dpToPx
    
    Canvas(
        modifier = modifier.pointerInput(data) {
            detectTapGestures { tapOffset ->
                val chartWidth = size.width - leftPadding - rightPadding
                val barWidth = chartWidth / data.size
                val index = ((tapOffset.x - leftPadding) / barWidth).toInt()
                if (index in data.indices) {
                    onDayClick(data[index])
                }
            }
        }
    ) {
        val chartWidth = size.width - leftPadding - rightPadding
        val chartHeight = size.height - bottomPadding - topPadding
        val baselineY = size.height - bottomPadding
        
        val barWidth = chartWidth / data.size
        val barSpacing = barWidth * 0.2f
        val actualBarWidth = barWidth - barSpacing

        val textPaint = android.graphics.Paint().apply {
            isAntiAlias = true
            textSize = twelveSp
        }
        
        // Draw scales
        textPaint.color = android.graphics.Color.GRAY
        textPaint.textAlign = android.graphics.Paint.Align.LEFT
        
        val topY = baselineY - chartHeight
        val maxDurationText = formatDuration(maxDuration)
        drawContext.canvas.nativeCanvas.drawText(maxDurationText, size.width - rightPadding + 4f, topY + 4f, textPaint)
        
        val midY = baselineY - (chartHeight / 2)
        val halfDurationText = formatDuration(maxDuration / 2)
        drawContext.canvas.nativeCanvas.drawText(halfDurationText, size.width - rightPadding + 4f, midY + 4f, textPaint)
        
        // Lines
        drawLine(
            color = Color.LightGray.copy(alpha = 0.5f),
            start = Offset(leftPadding, topY),
            end = Offset(size.width - rightPadding, topY),
            strokeWidth = dpToPx
        )
        drawLine(
            color = Color.LightGray.copy(alpha = 0.5f),
            start = Offset(leftPadding, midY),
            end = Offset(size.width - rightPadding, midY),
            strokeWidth = dpToPx
        )

        textPaint.textAlign = android.graphics.Paint.Align.CENTER
        data.forEachIndexed { index, day ->
            val x = leftPadding + (index * barWidth) + (barSpacing / 2)
            var currentY = baselineY
            
            day.segments.forEach { (bookId, duration) ->
                val segmentHeight = (duration.toFloat() / maxDuration) * chartHeight
                val rectColor = getBookColor(bookId)
                
                drawRoundRect(
                    color = rectColor,
                    topLeft = Offset(x, currentY - segmentHeight),
                    size = Size(actualBarWidth, segmentHeight),
                    cornerRadius = CornerRadius(4f * dpToPx, 4f * dpToPx)
                )
                currentY -= segmentHeight
            }
            
            // Label
            drawContext.canvas.nativeCanvas.drawText(day.label, x + actualBarWidth / 2, size.height - 8f, textPaint)
        }
    }
}
