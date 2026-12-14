package id.tinta.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import id.tinta.app.data.TintaStore
import id.tinta.app.ui.TintaApp
import id.tinta.app.ui.theme.TintaTheme

class MainActivity : ComponentActivity() {
    private lateinit var store: TintaStore

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        store = TintaStore(applicationContext)
        setContent {
            val data by store.state.collectAsStateWithLifecycle()
            TintaTheme(data.settings.theme) {
                TintaApp(store)
            }
        }
    }

    override fun onStart() {
        super.onStart()
        store.requestAutoBackup()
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
        super.onStop()
    }
}
