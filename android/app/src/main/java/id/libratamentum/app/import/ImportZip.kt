package id.libratamentum.app.import

// Pembacaan paket ZIP (DOCX/EPUB) untuk Android dengan batas keamanan:
// jumlah entri dan total isi terbuka dibatasi supaya paket raksasa ditolak.

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipInputStream

fun readImportZip(bytes: ByteArray): Map<String, ByteArray> {
    val files = LinkedHashMap<String, ByteArray>()
    var total = 0L
    try {
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                if (entry.isDirectory) continue
                if (files.size >= ImportLimits.ZIP_ENTRIES) {
                    throw ImportException("Isi paket terlalu besar untuk diimpor.")
                }
                val out = ByteArrayOutputStream()
                val buffer = ByteArray(16 * 1024)
                while (true) {
                    val read = zip.read(buffer)
                    if (read < 0) break
                    total += read
                    if (total > ImportLimits.ZIP_UNCOMPRESSED_BYTES) {
                        throw ImportException("Isi paket terlalu besar untuk diimpor.")
                    }
                    out.write(buffer, 0, read)
                }
                files[entry.name] = out.toByteArray()
            }
        }
    } catch (error: ImportException) {
        throw error
    } catch (_: Exception) {
        throw ImportException("Berkas paket rusak atau bukan ZIP yang sah.")
    }
    if (files.isEmpty()) throw ImportException("Berkas paket kosong.")
    return files
}

fun zipEntryOf(files: Map<String, ByteArray>, name: String): ByteArray? =
    files[name] ?: files.entries.firstOrNull { it.key.equals(name, ignoreCase = true) }?.value
