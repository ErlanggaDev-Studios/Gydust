package id.libratamentum.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import id.libratamentum.app.data.LibratamentumStore
import id.libratamentum.app.sync.SyncManager
import id.libratamentum.app.ui.LibratamentumApp
import id.libratamentum.app.ui.theme.LibratamentumTheme

class MainActivity : ComponentActivity() {
    private lateinit var store: LibratamentumStore

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // Sumber daya PdfBox untuk impor PDF; tanpa ini ekstraksi teks bisa gagal.
        runCatching { PDFBoxResourceLoader.init(applicationContext) }
        store = LibratamentumStore(applicationContext)
        store.onLocalChange = { SyncManager.notifyLocalChange(applicationContext, store) }
        val initialTheme = store.state.value.settings.theme
        setContent {
            // Hanya tema yang memicu recomposition kerangka aktivitas; perubahan
            // naskah saat menulis tidak perlu menggambar ulang seluruh aplikasi.
            val themeFlow = remember {
                store.state.map { it.settings.theme }.distinctUntilChanged()
            }
            val theme by themeFlow.collectAsStateWithLifecycle(initialValue = initialTheme)
            LibratamentumTheme(theme) {
                LibratamentumApp(store)
            }
        }
    }

    override fun onStart() {
        super.onStart()
        store.requestAutoBackup()
        // Mulai polling Google Drive 8 detik atau tarik cadangan cloud penyedia lama.
        SyncManager.onForeground(applicationContext, store)
    }

    override fun onPause() {
        // Simpan segera saat Home/Recent ditekan atau aplikasi pindah ke latar,
        // jadi beberapa kata terakhir tidak hilang bila proses dimatikan mendadak.
        store.flush()
        // Cadangan ke folder pilihan ikut diperbarui tanpa menekan tombol apa pun.
        store.backupOnBackground()
        super.onPause()
    }

    override fun onStop() {
        store.flush()
        store.backupOnBackground()
        // Hentikan polling dan unggah antrean saat aplikasi ditinggalkan.
        SyncManager.onBackground(applicationContext, store)
        super.onStop()
    }
}
