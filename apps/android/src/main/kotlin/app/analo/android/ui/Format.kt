package app.analo.android.ui

/** 83_000 -> "1:23", 5_025_000 -> "1:23:45". Negative values are treated as zero. */
fun formatClock(ms: Long): String {
    val total = (ms.coerceAtLeast(0)) / 1000
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}
