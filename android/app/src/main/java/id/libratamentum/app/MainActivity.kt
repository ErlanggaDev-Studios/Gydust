package id.libratamentum.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import id.libratamentum.app.data.LibratamentumStore
import id.libratamentum.app.sync.SyncManager
import id.libratamentum.app.ui.LibratamentumApp
import id.libratamentum.app.ui.theme.LibratamentumTheme

class MainActivity : ComponentActivity() {
    private lateinit var store: LibratamentumStore

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        store = LibratamentumStore(applicationContext)
        store.onLocalChange = { SyncManager.notifyLocalChange(applicationContext, store) }
        setContent {
            val data by store.state.collectAsStateWithLifecycle()
            LibratamentumTheme(data.settings.theme) {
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
