package app.analo.android.ui

/** 83_000 -> "1:23", 5_025_000 -> "1:23:45". Negative values are treated as zero. */
fun formatClock(ms: Long): String {
    val total = (ms.coerceAtLeast(0)) / 1000
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}

/** Local wall-clock time in the device's short format (12h or 24h per system settings), e.g. "20:30". */
fun formatLocalTime(epochMs: Long): String =
    java.text.DateFormat.getTimeInstance(java.text.DateFormat.SHORT).format(java.util.Date(epochMs))
