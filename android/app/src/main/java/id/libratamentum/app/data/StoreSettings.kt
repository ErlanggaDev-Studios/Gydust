package id.libratamentum.app.data

// Setelan Libratamentum: profil penulis, pengaturan aplikasi, frasa cepat, dan nama penulis.

internal class StoreSettings(private val store: LibratamentumStore) {
    fun updateProfile(transform: (AuthorProfile) -> AuthorProfile) {
        updateSettings { settings ->
            settings.copy(
                profile = transform(settings.profile),
                sync = settings.sync.copy(portableUpdatedAt = store.now()),
            )
        }
    }

    /**
     * Nama penulis untuk sampul dan ekspor: nama di buku, lalu nama pena
     * di profil, dan terakhir "Tanpa penulis".
     */
    fun authorFor(book: Book): String =
        book.author.ifBlank { store.currentData().settings.profile.penName }.ifBlank { "Tanpa penulis" }

    fun updateSettings(transform: (Settings) -> Settings) {
        store.update { data -> data.copy(settings = transform(data.settings)) }
    }

    fun addPhrase(phrase: String) {
        if (phrase.isBlank()) return
        updateSettings { settings ->
            settings.copy(
                phrases = (settings.phrases + phrase.trim()).distinct().take(20),
                sync = settings.sync.copy(portableUpdatedAt = store.now()),
            )
        }
    }

    fun removePhrase(phrase: String) {
        updateSettings { settings ->
            settings.copy(
                phrases = settings.phrases - phrase,
                sync = settings.sync.copy(portableUpdatedAt = store.now()),
            )
        }
    }
}
