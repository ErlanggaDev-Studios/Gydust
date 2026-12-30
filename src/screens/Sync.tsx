import { useEffect, useRef, useState, useSyncExternalStore } from "react";
import { CloudOff } from "lucide-react";
import { TopBar } from "../components/TopBar";
import {
  EASE_OUT,
  EASE_SOFT,
  EASE_STANDARD,
  entranceStyle,
  useEntranceGate,
  useReducedMotion,
} from "../lib/motion";
import { back } from "../lib/router";
import { useStore } from "../lib/store";
import {
  PROVIDERS,
  SYNCHRONIZED_PROVIDERS,
  oauthRedirectUri,
  online,
  providerInfo,
  pullSync,
  pushSync,
  startOAuth,
  syncNow,
  testSync,
} from "../lib/sync";
import {
  beginGoogleLogin,
  disconnectGoogle,
  engineState,
  googleClientId,
  isGoogleConnected,
  subscribeEngine,
  syncNow as syncEngineNow,
} from "../lib/syncEngine";
import { relative } from "../lib/text";
import { toast } from "../lib/toast";
import type { SyncProviderKey } from "../lib/types";

function Field({
  label,
  value,
  onChange,
  placeholder,
  type = "text",
}: {
  label: string;
  value: string;
  onChange: (value: string) => void;
  placeholder?: string;
  type?: string;
}) {
  return (
    <label className="field">
      <span className="field-label">{label}</span>
      <input
        className="input"
        type={type}
        value={value}
        onChange={(event) => onChange(event.target.value)}
        placeholder={placeholder}
        autoComplete="off"
        spellCheck={false}
      />
    </label>
  );
}

function SwitchRow({
  title,
  detail,
  checked,
  onChange,
}: {
  title: string;
  detail: string;
  checked: boolean;
  onChange: (value: boolean) => void;
}) {
  return (
    <label className="switch-row">
      <span className="switch-text">
        <span className="switch-title">{title}</span>
        <span className="switch-detail">{detail}</span>
      </span>
      <input
        type="checkbox"
        className="switch"
        checked={checked}
        onChange={(event) => onChange(event.target.checked)}
      />
    </label>
  );
}

export function SyncScreen() {
  const { data, getData, updateSync, applySync, conflicts, dismissConflicts } = useStore();
  const settings = data.settings.sync;
  const provider = providerInfo(settings.provider);
  const reduced = useReducedMotion();
  const play = useEntranceGate(
    {
      key: `sync-${settings.provider}`,
      maxIndex: 4,
      duration: 260,
      stagger: 12,
      delay: 20,
      tail: 60,
    },
    reduced,
  );
  const [running, setRunning] = useState(false);
  const [message, setMessage] = useState("");
  const runningRef = useRef(false);
  const engine = useSyncExternalStore(subscribeEngine, engineState, engineState);
  const [googleConnected, setGoogleConnected] = useState(false);
  const [googleBusy, setGoogleBusy] = useState(false);
  const googleReady = Boolean(googleClientId());

  useEffect(() => {
    let alive = true;
    void isGoogleConnected().then((value) => {
      if (alive) setGoogleConnected(value);
    });
    return () => {
      alive = false;
    };
  }, [engine.lastSyncAt, engine.connected]);

  const loginGoogle = async () => {
    if (googleBusy) return;
    setGoogleBusy(true);
    try {
      // Halaman dialihkan ke Google; setelah kembali, App menyelesaikan login
      // dan menampilkan pesan berhasil atau gagal.
      await beginGoogleLogin();
    } catch (error) {
      toast(error instanceof Error ? error.message : "Masuk gagal.", "danger");
      setGoogleBusy(false);
    }
  };

  const logoutGoogle = async () => {
    if (googleBusy) return;
    setGoogleBusy(true);
    try {
      await disconnectGoogle();
      setGoogleConnected(false);
      update({ enabled: false, provider: "off", lastError: "" });
      toast("Akun Google diputuskan di perangkat ini.");
    } catch (error) {
      toast(error instanceof Error ? error.message : "Gagal memutuskan akun.", "danger");
    } finally {
      setGoogleBusy(false);
    }
  };

  const update = (patch: Partial<typeof settings>) => updateSync(patch);
  const slee = (index: number, spec: Parameters<typeof entranceStyle>[1]) =>
    reduced
      ? undefined
      : entranceStyle(play, {
          index: Math.min(index, 4),
          from: "END",
          maxIndex: 4,
          stagger: 12,
          delay: 20,
          ...spec,
        });

  const selectProvider = (key: SyncProviderKey) => {
    if (key === settings.provider) return;
    setMessage("");
    update({
      enabled: key !== "off",
      provider: key,
      accessToken: "",
      refreshToken: "",
      tokenExpiresAt: 0,
      lastError: "",
    });
  };

  const run = async (action: () => Promise<string>) => {
    if (runningRef.current) return;
    runningRef.current = true;
    setRunning(true);
    setMessage("");
    try {
      if (!(await online())) throw new Error("Kamu sedang offline. Periksa koneksi internet.");
      const result = await action();
      setMessage(result);
    } catch (error) {
      const text = error instanceof Error ? error.message : "Sinkronisasi gagal.";
      setMessage("");
      toast(text, "danger");
    } finally {
      runningRef.current = false;
      setRunning(false);
    }
  };

  const connect = async (which: "dropbox") => {
    try {
      await startOAuth(which, settings);
    } catch (error) {
      toast(error instanceof Error ? error.message : "Sambungan gagal.", "danger");
    }
  };

  const errorText = message || settings.lastError;
  const showScheduling = SYNCHRONIZED_PROVIDERS.includes(settings.provider) && settings.provider !== "drive";
  const redirectUri = oauthRedirectUri();

  return (
    <div className="page page--medium">
      <TopBar
        title="Sinkronisasi"
        subtitle={settings.enabled ? provider.label : "Nonaktif"}
        onBack={() => back()}
      />

      <div className="page-body stack">
        <section
          className="card card--pad settings-banner enter"
          style={slee(0, { from: "END", distance: 12, duration: 280, easing: EASE_OUT })}
        >
          <h2 className="banner-title">Cadanganmu, tempatmu sendiri.</h2>
          <p className="banner-text">
            Gydust mengunggah satu berkas JSON ke Google Drive, Dropbox, WebDAV, repo GitHub privat, atau perangkat
            lain di Wi-Fi yang sama. Tidak ada server Gydust dan tidak ada akun Gydust.
          </p>
        </section>

        <section
          className="card card--pad stack-sm enter"
          style={slee(1, { from: "END", distance: 12, duration: 280, easing: EASE_OUT })}
        >
          <h2 className="section-label">GOOGLE DRIVE</h2>
          {googleConnected ? (
            <>
              <div className="status-row">
                <span className="status-ok">Tersambung</span>
                <span className="hint">
                  {engine.busy
                    ? "Menyinkronkan..."
                    : engine.lastSyncAt > 0
                      ? `Terakhir sinkron ${relative(engine.lastSyncAt)}`
                      : settings.lastSyncAt > 0
                        ? `Terakhir sinkron ${relative(settings.lastSyncAt)}`
                        : "Belum pernah sinkron"}
                </span>
              </div>
              {engine.lastError ? <p className="hint status-text--danger">{engine.lastError}</p> : null}
              <button
                type="button"
                className="btn btn-primary btn-block sync-now-btn"
                disabled={engine.busy}
                onClick={() => {
                  update({ enabled: true, provider: "drive" });
                  void syncEngineNow();
                }}
              >
                {engine.busy ? "Menyinkronkan..." : "Sinkronkan sekarang"}
              </button>
              <button
                type="button"
                className="btn btn-secondary btn-block"
                disabled={googleBusy || engine.busy}
                onClick={() => void loginGoogle()}
              >
                Masuk ulang
              </button>
              <button
                type="button"
                className="btn btn-danger-text btn-block"
                disabled={googleBusy}
                onClick={() => void logoutGoogle()}
              >
                Putuskan akun
              </button>
              <p className="hint">
                Data disimpan di folder aplikasi Google Drive milikmu. Tarik otomatis tiap 8 detik selama tab ini
                terbuka. Sesi disimpan di cookie aman di peramban ini dan diperbarui otomatis lewat server Gydust
                selama izin Google masih berlaku. Bila sesi habis, tekan Masuk ulang.
              </p>
            </>
          ) : (
            <>
              {engine.message ? <p className="hint status-text--danger">{engine.message}</p> : null}
              {!engine.message && settings.lastError ? (
                <p className="hint status-text--danger">{settings.lastError}</p>
              ) : null}
              <button
                type="button"
                className="btn btn-primary btn-block"
                disabled={googleBusy || !googleReady}
                onClick={() => void loginGoogle()}
              >
                {googleBusy
                  ? "Membuka Google..."
                  : engine.message
                    ? "Masuk ulang"
                    : "Masuk dengan Google"}
              </button>
              <p className="hint">
                {googleReady
                  ? "Setelah masuk, sesi disimpan di cookie aman dan dipulihkan saat tab dimuat ulang lewat server Gydust, jadi kamu tidak perlu masuk ulang tiap sesi. Bila sesi habis, tekan tombol di atas."
                  : "Client ID Google web belum diisi di konfigurasi build (VITE_GOOGLE_CLIENT_ID)."}
              </p>
            </>
          )}
        </section>

        {conflicts.length > 0 ? (
          <section className="card card--pad stack-sm enter">
            <h2 className="section-label">KONFLIK ({conflicts.length})</h2>
            <p className="hint">
              Bab yang sama diubah di dua perangkat. Versi yang kalah disimpan sebagai riwayat berjenis konflik;
              tutup catatan ini setelah kamu memeriksanya.
            </p>
            {conflicts.map((item) => (
              <div className="conflict-row" key={item.id}>
                <span className="conflict-title">{item.title || item.chapterId}</span>
                <button
                  type="button"
                  className="btn btn-ghost btn-sm"
                  onClick={() => dismissConflicts(item.id)}
                >
                  Tutup
                </button>
              </div>
            ))}
            {conflicts.length > 1 ? (
              <button type="button" className="btn btn-secondary btn-sm" onClick={() => dismissConflicts()}>
                Tutup semua
              </button>
            ) : null}
          </section>
        ) : null}

        <details className="legacy-sync">
          <summary className="legacy-summary">Pilihan lain (lanjutan)</summary>
          <div className="stack">
        <section
          className="card card--pad enter"
          style={slee(2, { from: "END", distance: 10, duration: 240, easing: EASE_SOFT })}
        >
          <div className="chips-row">
            {PROVIDERS.filter((option) => option.key !== "drive").map((option) => (
              <button
                key={option.key}
                type="button"
                className={`chip${settings.provider === option.key ? " chip--selected" : ""}`}
                onClick={() => selectProvider(option.key)}
                aria-pressed={settings.provider === option.key}
              >
                {option.label}
              </button>
            ))}
          </div>
          <p className="hint provider-hint">
            {settings.provider === "drive" ? "Google Drive memakai kartu utama di atas." : provider.description}
          </p>
        </section>

        {settings.provider === "webdav" ? (
          <>
            <h2
              className="section-label enter"
              style={slee(3, { from: "END", distance: 6, duration: 180, easing: EASE_STANDARD })}
            >
              WEBDAV
            </h2>
            <section
              className="card card--pad stack-sm enter"
              style={slee(4, { from: "END", distance: 10, duration: 240, easing: EASE_SOFT })}
            >
              <Field
                label="Alamat berkas"
                value={settings.webdavUrl}
                onChange={(value) => update({ webdavUrl: value.trim() })}
                placeholder="https://cloud.example.com/remote.php/dav/files/nama/Gydust/libratamentum.json"
              />
              <Field
                label="Nama pengguna"
                value={settings.webdavUser}
                onChange={(value) => update({ webdavUser: value.trim() })}
              />
              <Field
                label="Kata sandi aplikasi"
                type="password"
                value={settings.webdavPassword}
                onChange={(value) => update({ webdavPassword: value })}
              />
              <p className="hint">
                Pakai kata sandi aplikasi dari pengaturan server, bukan kata sandi akun. Berkas dibuat sendiri bila
                foldernya sudah ada. Di web, server WebDAV harus mengizinkan CORS dari situs ini.
              </p>
            </section>
          </>
        ) : null}

        {settings.provider === "github" ? (
          <>
            <h2
              className="section-label enter"
              style={slee(3, { from: "END", distance: 6, duration: 180, easing: EASE_STANDARD })}
            >
              GITHUB
            </h2>
            <section
              className="card card--pad stack-sm enter"
              style={slee(4, { from: "END", distance: 10, duration: 240, easing: EASE_SOFT })}
            >
              <Field
                label="Repo (pemilik/nama)"
                value={settings.githubRepo}
                onChange={(value) => update({ githubRepo: value.trim() })}
                placeholder="namamu/libratamentum-cadangan"
              />
              <div className="field-row">
                <Field
                  label="Berkas"
                  value={settings.githubPath}
                  onChange={(value) => update({ githubPath: value.trim() })}
                />
                <Field
                  label="Cabang"
                  value={settings.githubBranch}
                  onChange={(value) => update({ githubBranch: value.trim() })}
                />
              </div>
              <Field
                label="Token akses"
                type="password"
                value={settings.githubToken}
                onChange={(value) => update({ githubToken: value.trim() })}
              />
              <p className="hint">
                Buat token halus dengan izin Contents: Read and write untuk satu repo privat. Token hanya tersimpan
                di peramban ini.
              </p>
            </section>
          </>
        ) : null}

        {settings.provider === "dropbox" ? (
          <>
            <h2
              className="section-label enter"
              style={slee(3, { from: "END", distance: 6, duration: 180, easing: EASE_STANDARD })}
            >
              DROPBOX
            </h2>
            <section
              className="card card--pad stack-sm enter"
              style={slee(4, { from: "END", distance: 10, duration: 240, easing: EASE_SOFT })}
            >
              <Field
                label="App key"
                value={settings.clientId}
                onChange={(value) => update({ clientId: value.trim() })}
              />
              <Field
                label="App secret (opsional)"
                type="password"
                value={settings.clientSecret}
                onChange={(value) => update({ clientSecret: value.trim() })}
              />
              <p className="hint">
                {`Buat app di Dropbox App Console dengan izin files.content.read dan files.content.write, lalu tambahkan ${redirectUri} di Redirect URIs.`}
              </p>
              {!settings.refreshToken ? (
                <button
                  type="button"
                  className="btn btn-primary btn-block"
                  disabled={!settings.clientId.trim() || running}
                  onClick={() => void connect("dropbox")}
                >
                  Sambungkan akun
                </button>
              ) : (
                <div className="status-row">
                  <span className="status-ok">Akun tersambung</span>
                  <button
                    type="button"
                    className="btn btn-danger-text btn-sm"
                    onClick={() => {
                      update({
                        accessToken: "",
                        refreshToken: "",
                        tokenExpiresAt: 0,
                        lastError: "",
                      });
                      toast("Akun dilepas.");
                    }}
                  >
                    Lepas
                  </button>
                </div>
              )}
              <p className="hint">
                Sambungan memakai PKCE dan dialihkan kembali ke halaman ini. Di web, token Dropbox disimpan di perangkat ini
                peramban ini.
              </p>
            </section>
          </>
        ) : null}

        {settings.provider === "lan" ? (
          <>
            <h2
              className="section-label enter"
              style={slee(3, { from: "END", distance: 6, duration: 180, easing: EASE_STANDARD })}
            >
              JARINGAN LOKAL
            </h2>
            <section
              className="card card--pad enter"
              style={slee(4, { from: "END", distance: 10, duration: 240, easing: EASE_SOFT })}
            >
              <div className="offline-title">
                <CloudOff size={19} />
                <h3 className="card-title">Hanya di aplikasi Android</h3>
              </div>
              <p className="card-text">
                Sinkronisasi Wi-Fi langsung membutuhkan soket TCP dan pencarian perangkat (NSD). Peramban tidak bisa
                membuka soket atau mencari perangkat di jaringan lokal.
              </p>
              <p className="hint">
                Di web, gunakan WebDAV, GitHub, Google Drive, atau Dropbox. Atau simpan dan pulihkan berkas cadangan
                JSON lewat Setelan → Data.
              </p>
            </section>
          </>
        ) : null}

        {showScheduling ? (
          <>
            <h2
              className="section-label enter"
              style={slee(5, { from: "END", distance: 6, duration: 180, easing: EASE_STANDARD })}
            >
              JADWAL
            </h2>
            <section
              className="card card--pad stack-sm enter"
              style={slee(6, { from: "END", distance: 10, duration: 240, easing: EASE_SOFT })}
            >
              <SwitchRow
                title="Unggah saat aplikasi ditutup"
                detail={`Cadangan JSON dikirim diam-diam ke ${provider.label}.`}
                checked={settings.uploadOnClose}
                onChange={(value) => update({ uploadOnClose: value })}
              />
              <SwitchRow
                title="Tarik dan gabung saat dibuka"
                detail="Perubahan dari perangkat lain diambil tanpa menimpa tulisan lokal."
                checked={settings.mergeOnOpen}
                onChange={(value) => update({ mergeOnOpen: value })}
              />
              <div className="sync-meta-row">
                <span className="hint">
                  {settings.lastSyncAt > 0
                    ? `Sinkron terakhir: ${relative(settings.lastSyncAt)}`
                    : "Belum pernah sinkron"}
                </span>
                <span className="sync-free">Gratis, tanpa server Gydust</span>
              </div>
              <div className="button-row button-row--2">
                <button
                  type="button"
                  className="btn btn-primary"
                  disabled={running}
                  onClick={() =>
                    void run(() => syncNow(settings, getData, applySync, updateSync))
                  }
                >
                  Sinkronkan
                </button>
                <button
                  type="button"
                  className="btn btn-secondary"
                  disabled={running}
                  onClick={() => void run(() => testSync(settings, updateSync))}
                >
                  Uji
                </button>
              </div>
              <div className="button-row button-row--2">
                <button
                  type="button"
                  className="btn btn-secondary"
                  disabled={running}
                  onClick={() => void run(() => pushSync(settings, getData(), updateSync))}
                >
                  Unggah
                </button>
                <button
                  type="button"
                  className="btn btn-secondary"
                  disabled={running}
                  onClick={() => void run(() => pullSync(settings, applySync, updateSync))}
                >
                  Unduh &amp; gabung
                </button>
              </div>
            </section>

            {running || errorText ? (
              <section
                className="card card--pad status-card enter"
                style={slee(7, { from: "END", distance: 8, duration: 220, easing: EASE_STANDARD })}
              >
                <p className={`status-text${running ? "" : " status-text--danger"}`}>
                  {running ? "Menyinkronkan…" : errorText}
                </p>
              </section>
            ) : null}

            <div
              className="enter"
              style={slee(8, { from: "END", distance: 8, duration: 220, easing: EASE_STANDARD })}
            >
              <button
                type="button"
                className="btn btn-danger btn-block"
                onClick={() => {
                  update({ enabled: false, provider: "off", lastError: "" });
                  setMessage("");
                  toast("Sinkronisasi dimatikan. Data lokal tetap ada.");
                }}
              >
                Matikan sinkronisasi
              </button>
              <p className="hint sync-warning">
                Kata sandi dan token disimpan tanpa enkripsi di penyimpanan peramban, sama seperti naskahmu. Jangan
                pakai perangkat bersama.
              </p>
            </div>
          </>
        ) : null}

          </div>
        </details>

        {settings.provider === "off" ? (
          <p className="hint">Pilih penyedia untuk mulai menyinkronkan. Tidak ada data yang dikirim saat Nonaktif.</p>
        ) : null}
      </div>
    </div>
  );
}

export { back };
