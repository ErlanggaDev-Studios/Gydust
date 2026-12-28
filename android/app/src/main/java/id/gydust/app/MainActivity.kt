package id.gydust.app

import android.content.Intent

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
import id.gydust.app.data.GydustStore
import id.gydust.app.sync.SyncManager
import id.gydust.app.ui.GydustApp
import id.gydust.app.ui.theme.GydustTheme

class MainActivity : ComponentActivity() {
    private lateinit var store: GydustStore

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // Sumber daya PdfBox untuk impor PDF; tanpa ini ekstraksi teks bisa gagal.
        runCatching { PDFBoxResourceLoader.init(applicationContext) }
        store = GydustStore(applicationContext)
        BackupJob.schedule(applicationContext)
        SyncManager.host = java.lang.ref.WeakReference(this)
        store.onLocalChange = { SyncManager.notifyLocalChange(applicationContext, store) }
        val initialTheme = store.state.value.settings.theme
        setContent {
            // Hanya tema yang memicu recomposition kerangka aktivitas; perubahan
            // naskah saat menulis tidak perlu menggambar ulang seluruh aplikasi.
            val themeFlow = remember {
                store.state.map { it.settings.theme }.distinctUntilChanged()
            }
            val theme by themeFlow.collectAsStateWithLifecycle(initialValue = initialTheme)
            GydustTheme(theme) {
                GydustApp(store)
            }
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == SyncManager.LOGIN_TAB_REQUEST) SyncManager.onLoginTabClosed()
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
