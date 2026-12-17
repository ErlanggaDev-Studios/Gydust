package id.libratamentum.app.data

// Statistik harian Libratamentum: menambah jumlah kata ke catatan tanggal hari ini.

import java.time.LocalDate
import java.time.format.DateTimeFormatter

internal class StoreStats(private val store: LibratamentumStore) {
    fun addWords(daily: List<DayStat>, delta: Int): List<DayStat> {
        if (delta <= 0) return daily
        val today = LocalDate.now().format(DateTimeFormatter.ISO_LOCAL_DATE)
        val existing = daily.firstOrNull { it.date == today }
        return if (existing == null) daily + DayStat(today, delta)
        else daily.map { if (it.date == today) it.copy(words = it.words + delta) else it }
    }
}
