import { useEffect, useMemo, useRef, useState, type ReactNode } from "react";
import {
  ChevronRight,
  CloudUpload,
  FileText,
  FolderOpen,
  Heart,
  Plus,
  Trash2,
  Upload,
  X,
} from "lucide-react";
import type { ExportDocument } from "../lib/canvas";
import { exportJson } from "../lib/backup";
import { ExportSheet } from "../components/ExportSheet";
import { TypeToConfirmDialog } from "../components/Modal";
import { TopBar } from "../components/TopBar";
import { documentForLibrary } from "../lib/export";
import {
  BUNDLED_FONTS,
  MAX_CUSTOM_FONTS,
  customFonts,
  defaultExportFontKey,
  importCustomFont,
  removeCustomFont,
  type ExportFontOption,
} from "../lib/fonts";
import {
  folderPermission,
  forgetFolder,
  getFolder,
  pickFolder,
  supportsFolderPicker,
  writeToFolder,
} from "../lib/folders";
import {
  EASE_SOFT,
  EASE_STANDARD,
  entranceStyle,
  useEntranceGate,
  useReducedMotion,
} from "../lib/motion";
import { navigate } from "../lib/router";
import { useStore } from "../lib/store";
import { downloadFile, formatNumber, relative } from "../lib/text";
import { toast } from "../lib/toast";
import type { Settings as SettingsModel, ThemeId } from "../lib/types";

const SUPPORT_URL = "https://trakteer.id/erlanggadev_studio/tip?open=true";

const THEMES: Array<{ id: ThemeId; label: string; bg: string; ink: string; accent: string }> = [
  { id: "kertas", label: "Kertas", bg: "#F4EFE4", ink: "#241F18", accent: "#1F6B5A" },
  { id: "sepia", label: "Sepia", bg: "#EBDFC9", ink: "#2A2117", accent: "#7A5A2E" },
  { id: "malam", label: "Malam", bg: "#121616", ink: "#EDE7DA", accent: "#7FC1AE" },
  { id: "grafit", label: "Grafit", bg: "#1B1D1F", ink: "#ECECEC", accent: "#9CC7BB" },
];

function SettingsSection({
  label,
  labelIndex,
  cardIndex,
  play,
  reduced,
  children,
}: {
  label: string;
  labelIndex: number;
  cardIndex: number;
  play: boolean;
  reduced: boolean;
  children: ReactNode;
}) {
  return (
    <>
      <h2
        className="section-label enter enter--stay"
        style={
          reduced
            ? undefined
            : entranceStyle(play, {
                index: Math.min(labelIndex, 6),
                from: "START",
                distance: 6,
                duration: 180,
                easing: EASE_STANDARD,
                maxIndex: 6,
                stagger: 10,
              })
        }
      >
        {label}
      </h2>
      <section
        className="card card--pad settings-card enter enter--stay"
        style={
          reduced
            ? undefined
            : entranceStyle(play, {
                index: Math.min(cardIndex, 6),
                from: "TOP",
                distance: 8,
                duration: 230,
                easing: EASE_SOFT,
                maxIndex: 6,
                stagger: 10,
              })
        }
      >
        {children}
      </section>
    </>
  );
}

function SwitchRow({
  title,
  detail,
  checked,
  onChange,
  disabled = false,
}: {
  title: string;
  detail: string;
  checked: boolean;
  onChange: (value: boolean) => void;
  disabled?: boolean;
}) {
  return (
    <label className={`switch-row${disabled ? " switch-row--disabled" : ""}`}>
      <span className="switch-text">
        <span className="switch-title">{title}</span>
        <span className="switch-detail">{detail}</span>
      </span>
      <input
        type="checkbox"
        className="switch"
        checked={checked}
        disabled={disabled}
        onChange={(event) => onChange(event.target.checked)}
      />
    </label>
  );
}

function SliderRow({
  label,
  value,
  display,
  min,
  max,
  step,
  onChange,
}: {
  label: string;
  value: number;
  display: string;
  min: number;
  max: number;
  step: number;
  onChange: (value: number) => void;
}) {
  return (
    <label className="slider-row">
      <span className="slider-head">
        <span className="field-label">{label}</span>
        <span className="slider-value">{display}</span>
      </span>
      <input
        type="range"
        className="slider"
        min={min}
        max={max}
        step={step}
        value={value}
        onChange={(event) => onChange(Number(event.target.value))}
      />
    </label>
  );
}

export function SettingsScreen() {
  const store = useStore();
  const {
    data,
    updateSettings,
    updateProfile,
    addPhrase,
    removePhrase,
    importData,
    resetAll,
  } = store;
  const settings = data.settings;
  const profile = settings.profile;
  const reduced = useReducedMotion();
  const play = useEntranceGate(
    { key: "settings", maxIndex: 6, duration: 240, stagger: 10, tail: 50 },
    reduced,
  );
  const [allCustom, setAllCustom] = useState<ExportFontOption[]>([]);
  const [userFonts, setUserFonts] = useState<ExportFontOption[]>([]);
  const [newPhrase, setNewPhrase] = useState("");
  const [backupDone, setBackupDone] = useState(false);
  const [resetOpen, setResetOpen] = useState(false);
  const [exportDoc, setExportDoc] = useState<ExportDocument | null>(null);
  const [folderBusy, setFolderBusy] = useState(false);
  const [backupPermission, setBackupPermission] = useState<PermissionState>("granted");
  const importBackupRef = useRef<HTMLInputElement>(null);
  const importFontRef = useRef<HTMLInputElement>(null);
  const backupDoneTimer = useRef(0);
  const topFadeRef = useRef<HTMLDivElement>(null);

  const refreshFonts = async () => {
    try {
      const custom = await customFonts();
      setAllCustom(custom);
      setUserFonts(custom);
    } catch {
      setAllCustom([]);
      setUserFonts([]);
    }
  };

  useEffect(() => {
    void refreshFonts();
  }, []);

  // Pudar tepi atas hanya tampil setelah halaman mulai digulir, supaya bilah
  // judul di posisi paling atas tidak ikut memudar saat belum digulir.
  useEffect(() => {
    const el = topFadeRef.current;
    if (!el) return;
    const update = () => {
      el.dataset.visible = window.scrollY > 4 ? "true" : "false";
    };
    update();
    window.addEventListener("scroll", update, { passive: true });
    return () => window.removeEventListener("scroll", update);
  }, []);

  useEffect(() => {
    return () => window.clearTimeout(backupDoneTimer.current);
  }, []);

  // Hanya cek izin folder cadangan (tanpa prompt) untuk menampilkan status jeda.
  useEffect(() => {
    let alive = true;
    if (!settings.autoBackup || !settings.backupFolder) {
      setBackupPermission("granted");
      return;
    }
    void folderPermission("backup").then((permission) => {
      if (alive) setBackupPermission(permission);
    });
    return () => {
      alive = false;
    };
  }, [settings.autoBackup, settings.backupFolder, settings.lastBackupAt]);

  const deletedBookIds = new Set(data.books.filter((book) => book.deletedAt !== null).map((book) => book.id));
  const trashCount =
    deletedBookIds.size + data.chapters.filter((chapter) => chapter.deletedAt !== null && !deletedBookIds.has(chapter.bookId)).length;
  const folderSupported = useMemo(() => supportsFolderPicker(), []);

  const syncStatus = (() => {
    const sync = settings.sync;
    if (!sync.enabled || sync.provider === "off") return "Belum aktif";
    if (sync.lastError) return `Gagal: ${sync.lastError}`;
    if (sync.lastSyncAt > 0) return `Sinkron terakhir: ${relative(sync.lastSyncAt)}`;
    return "Aktif, belum pernah sinkron";
  })();

  const backupNow = async () => {
    const json = exportJson(data);
    const filename = `libratamentum-cadangan-${new Date().toISOString().slice(0, 10)}.json`;
    try {
      const handle = await getFolder("backup");
      let savedToFolder = false;
      if (handle) {
        const written = await writeToFolder("backup", filename, json, handle);
        savedToFolder = written !== null;
      }
      if (!savedToFolder) downloadFile(filename, json, "application/json");
      updateSettings({ lastBackupAt: Date.now() });
      setBackupDone(true);
      window.clearTimeout(backupDoneTimer.current);
      backupDoneTimer.current = window.setTimeout(() => setBackupDone(false), 1200);
      toast(savedToFolder ? `Cadangan tersimpan di folder ${settings.backupFolder}.` : "Cadangan JSON tersimpan.", "success");
    } catch {
      toast("Gagal menyimpan cadangan.", "danger");
    }
  };

  const chooseBackupFolder = async () => {
    if (folderBusy) return;
    if (!folderSupported) {
      toast("Peramban ini tidak mendukung folder cadangan otomatis.", "danger");
      return;
    }
    setFolderBusy(true);
    try {
      const handle = await pickFolder("backup");
      if (!handle) return;
      updateSettings({ autoBackup: true, backupFolder: handle.name, backupDocUri: "libratamentum-cadangan.json" });
      const written = await writeToFolder("backup", "libratamentum-cadangan.json", exportJson(data), handle);
      if (written) {
        updateSettings({ lastBackupAt: Date.now() });
        toast("Cadangan otomatis aktif.", "success");
      } else {
        toast("Folder dipilih, tetapi cadangan belum bisa ditulis.", "danger");
      }
    } finally {
      setFolderBusy(false);
    }
  };

  const backupToFolderNow = async () => {
    if (!settings.backupFolder) {
      toast("Pilih folder cadangan dulu.");
      return;
    }
    const written = await writeToFolder("backup", "libratamentum-cadangan.json", exportJson(data));
    if (written) {
      updateSettings({ lastBackupAt: Date.now(), backupDocUri: written });
      toast(`Cadangan tersimpan di folder ${settings.backupFolder}.`, "success");
    } else {
      toast("Cadangan gagal ditulis. Periksa izin folder.", "danger");
    }
  };

  const toggleAutoBackup = async (value: boolean) => {
    if (!value) {
      updateSettings({ autoBackup: false });
      toast("Cadangan otomatis dimatikan.");
      return;
    }
    if (!folderSupported) {
      toast("Peramban ini tidak mendukung folder cadangan otomatis. Pakai Cadangkan JSON.", "danger");
      return;
    }
    if (!settings.backupFolder) {
      await chooseBackupFolder();
      return;
    }
    const handle = await getFolder("backup");
    if (!handle) {
      await chooseBackupFolder();
      return;
    }
    updateSettings({ autoBackup: true });
    await backupToFolderNow();
  };

  const chooseExportFolder = async () => {
    if (!folderSupported) {
      toast("Peramban ini tidak mendukung folder ekspor. Berkas diunduh ke folder Unduhan.", "danger");
      return;
    }
    const handle = await pickFolder("export");
    if (!handle) return;
    updateSettings({ exportFolder: handle.name });
    toast(`Folder ekspor: ${handle.name}.`, "success");
  };

  const removeExportFolder = async () => {
    await forgetFolder("export");
    updateSettings({ exportFolder: "" });
    toast("Folder ekspor dilepas.");
  };

  const handleImportFonts = async (files: FileList) => {
    let imported = 0;
    let duplicates = 0;
    let failed = 0;
    let lastError = "";
    for (const file of Array.from(files)) {
      try {
        const result = await importCustomFont(file);
        if (result.duplicate) duplicates += 1;
        else imported += 1;
      } catch (error) {
        failed += 1;
        lastError = error instanceof Error ? error.message : "Font tidak bisa diimpor.";
      }
    }
    await refreshFonts();
    const parts: string[] = [];
    if (imported > 0) parts.push(`${imported} font ditambahkan`);
    if (duplicates > 0) parts.push(`${duplicates} sudah ada`);
    if (failed > 0) parts.push(`${failed} gagal`);
    toast(parts.length > 0 ? `${parts.join(", ")}.` : "Tidak ada font yang diimpor.", failed > 0 && imported === 0 ? "danger" : "info");
    if (failed > 0 && lastError) toast(lastError, "danger");
  };

  const handleRemoveFont = async (font: ExportFontOption) => {
    try {
      await removeCustomFont(font.key);
      if (settings.exportFont === font.key) updateSettings({ exportFont: "ask" });
      if (settings.editorFontKey === font.key) updateSettings({ editorFontKey: "" });
      await refreshFonts();
      toast(`Font ${font.label} dihapus.`);
    } catch {
      toast("Font tidak bisa dihapus.", "danger");
    }
  };

  const addNewPhrase = () => {
    const value = newPhrase.trim();
    if (!value) return;
    if (addPhrase(value)) {
      setNewPhrase("");
      toast("Frasa ditambahkan.", "success");
    } else {
      toast("Frasa sudah ada atau sudah mencapai batas 20.", "info");
    }
  };

  const handleBackupFile = async (file: File) => {
    try {
      const text = await file.text();
      importData(text);
      toast("Cadangan dipulihkan.", "success");
    } catch (error) {
      toast(error instanceof Error ? error.message : "Berkas cadangan tidak bisa dibaca.", "danger");
    }
  };

  const sectionProps = { play, reduced };

  return (
    <div className="page page--medium settings-page">
      <div ref={topFadeRef} className="settings-edge-fade settings-edge-fade--top" aria-hidden="true" />
      <div className="settings-edge-fade settings-edge-fade--bottom" aria-hidden="true" />
      <TopBar title="Setelan" subtitle="Semua terbuka" onBack={() => navigate("pustaka")} />

      <div className="page-body settings-layout">
        <section
          className="card card--pad settings-banner enter enter--stay"
          style={
            reduced
              ? undefined
              : entranceStyle(play, {
                  index: 0,
                  from: "START",
                  distance: 12,
                  duration: 280,
                  easing: EASE_SOFT,
                  maxIndex: 6,
                  stagger: 10,
                })
          }
        >
          <h2 className="banner-title">Gratis selamanya. Bukan uji coba.</h2>
          <p className="banner-text">
            Riwayat, pencarian, Markdown, ekspor, dan seluruh tema terbuka tanpa akun, iklan, atau kunci fitur.
          </p>
        </section>

        <SettingsSection label="PROFIL PENULIS" labelIndex={1} cardIndex={2} {...sectionProps}>
          <label className="field">
            <span className="field-label">Nama pena</span>
            <input
              className="input"
              value={profile.penName}
              maxLength={60}
              onChange={(event) => updateProfile({ penName: event.target.value })}
              placeholder="Nama yang tercetak di buku"
            />
            <span className="field-hint">Dipakai di sampul dan berkas ekspor bila buku tidak punya nama penulis sendiri.</span>
          </label>
          <label className="field">
            <span className="field-label">Nama lengkap (opsional)</span>
            <input
              className="input"
              value={profile.fullName}
              maxLength={80}
              onChange={(event) => updateProfile({ fullName: event.target.value })}
              placeholder="Untuk metadata buku"
            />
          </label>
          <label className="field">
            <span className="field-label">Tentang penulis (opsional)</span>
            <textarea
              className="textarea"
              rows={3}
              value={profile.bio}
              maxLength={300}
              onChange={(event) => updateProfile({ bio: event.target.value })}
              placeholder="Satu atau dua kalimat"
            />
          </label>
        </SettingsSection>

        <SettingsSection label="TAMPILAN" labelIndex={3} cardIndex={4} {...sectionProps}>
          <div className="field">
            <span className="field-label">Tema</span>
            <div className="theme-grid">
              {THEMES.map((theme) => (
                <button
                  key={theme.id}
                  type="button"
                  className={`theme-swatch${settings.theme === theme.id ? " theme-swatch--selected" : ""}`}
                  onClick={() => updateSettings({ theme: theme.id })}
                  aria-pressed={settings.theme === theme.id}
                >
                  <span className="theme-preview" style={{ background: theme.bg, color: theme.ink }}>
                    <span className="theme-preview-line" style={{ background: theme.ink }} />
                    <span className="theme-preview-line theme-preview-line--short" style={{ background: theme.accent }} />
                    <span className="theme-preview-line" style={{ background: theme.ink, opacity: 0.5 }} />
                  </span>
                  <span className="theme-name">{theme.label}</span>
                </button>
              ))}
            </div>
          </div>

          <div className="field">
            <span className="field-label">Jenis huruf editor</span>
            <div className="chips-row">
              {[
                { id: "serif", label: "Serif" },
                { id: "sans", label: "Sans" },
                { id: "mono", label: "Mono" },
              ].map((option) => (
                <button
                  key={option.id}
                  type="button"
                  className={`chip${settings.font === option.id ? " chip--selected" : ""}`}
                  onClick={() => updateSettings({ font: option.id as SettingsModel["font"] })}
                  aria-pressed={settings.font === option.id}
                >
                  {option.label}
                </button>
              ))}
            </div>
          </div>

          <SliderRow
            label="Ukuran huruf"
            value={settings.fontSize}
            display={`${settings.fontSize} sp`}
            min={14}
            max={26}
            step={1}
            onChange={(value) => updateSettings({ fontSize: value })}
          />
          <SliderRow
            label="Jarak baris"
            value={settings.lineHeight}
            display={`${settings.lineHeight.toFixed(2).replace(".", ",")}×`}
            min={1.3}
            max={2.4}
            step={0.05}
            onChange={(value) => updateSettings({ lineHeight: value })}
          />
          <SliderRow
            label="Lebar naskah"
            value={settings.widthDp}
            display={`${settings.widthDp} dp`}
            min={480}
            max={960}
            step={40}
            onChange={(value) => updateSettings({ widthDp: value })}
          />
          <SliderRow
            label="Jarak antarparagraf (pratinjau)"
            value={settings.paragraphSpacing}
            display={settings.paragraphSpacing.toFixed(1).replace(".", ",")}
            min={0}
            max={1.5}
            step={0.1}
            onChange={(value) => updateSettings({ paragraphSpacing: value })}
          />
          <SliderRow
            label="Target kata harian"
            value={settings.dailyGoal}
            display={`${formatNumber(settings.dailyGoal)} kata`}
            min={100}
            max={2000}
            step={50}
            onChange={(value) => updateSettings({ dailyGoal: value })}
          />
          <SwitchRow
            title="Garis bantu baris"
            detail="Tampilkan garis tipis mengikuti baris naskah di editor."
            checked={settings.rulings}
            onChange={(value) => updateSettings({ rulings: value })}
          />

          <div className="field">
            <span className="field-label">Frasa cepat</span>
            <div className="phrase-manage-list">
              {settings.phrases.map((phrase) => (
                <span key={phrase} className="phrase-manage-item">
                  <span>{phrase}</span>
                  <button
                    type="button"
                    className="icon-btn icon-btn--sm"
                    onClick={() => removePhrase(phrase)}
                    aria-label={`Hapus frasa ${phrase}`}
                  >
                    <X size={14} />
                  </button>
                </span>
              ))}
            </div>
            <div className="phrase-add-row">
              <input
                className="input"
                value={newPhrase}
                maxLength={80}
                onChange={(event) => setNewPhrase(event.target.value)}
                onKeyDown={(event) => {
                  if (event.key === "Enter") {
                    event.preventDefault();
                    addNewPhrase();
                  }
                }}
                placeholder="Frasa baru"
              />
              <button type="button" className="btn btn-secondary" onClick={addNewPhrase} disabled={!newPhrase.trim()}>
                <Plus size={16} />
                Tambah
              </button>
            </div>
            <span className="field-hint">Maksimal 20 frasa. Ketuk × untuk menghapus.</span>
          </div>
        </SettingsSection>

        <SettingsSection label="HURUF EKSPOR" labelIndex={5} cardIndex={6} {...sectionProps}>
          <h3 className="card-title">Huruf untuk berkas ekspor</h3>
          <p className="card-text">Dipakai di PDF, EPUB, dan gambar. Naskah dan editor tidak berubah.</p>
          <div className="chips-row">
            {BUNDLED_FONTS.map((font) => (
              <button
                key={font.key}
                type="button"
                className={`chip${settings.exportFont === font.key ? " chip--selected" : ""}`}
                onClick={() => updateSettings({ exportFont: font.key })}
                aria-pressed={settings.exportFont === font.key}
              >
                {font.label}
              </button>
            ))}
          </div>

          {allCustom.length > 0 ? (
            <>
              <div className="field">
                <span className="field-label">Font editor</span>
                <div className="chips-row">
                  <button
                    type="button"
                    className={`chip${settings.editorFontKey === "" ? " chip--selected" : ""}`}
                    onClick={() => updateSettings({ editorFontKey: "" })}
                  >
                    Bawaan
                  </button>
                  {allCustom.map((font) => (
                    <button
                      key={font.key}
                      type="button"
                      className={`chip${settings.editorFontKey === font.key ? " chip--selected" : ""}`}
                      onClick={() => updateSettings({ editorFontKey: font.key })}
                    >
                      {font.label}
                    </button>
                  ))}
                </div>
              </div>
              {userFonts.length > 0 ? (
                <div className="field">
                  <span className="field-label">Font milikmu</span>
                  <div className="font-list">
                    {userFonts.map((font) => (
                      <div key={font.key} className="font-list-row">
                        <button
                          type="button"
                          className={`font-list-name${settings.exportFont === font.key ? " font-list-name--active" : ""}`}
                          onClick={() => updateSettings({ exportFont: font.key })}
                        >
                          {font.label}
                        </button>
                        <button
                          type="button"
                          className="icon-btn icon-btn--sm"
                          onClick={() => void handleRemoveFont(font)}
                          aria-label={`Hapus font ${font.label}`}
                          title="Hapus font"
                        >
                          <X size={15} />
                        </button>
                      </div>
                    ))}
                  </div>
                </div>
              ) : null}
            </>
          ) : null}

          <div className="button-col">
            <button type="button" className="btn btn-secondary" onClick={() => navigate("paket-font")}>
              Paket font
            </button>
            <button type="button" className="btn btn-secondary" onClick={() => importFontRef.current?.click()}>
              Impor font (TTF/OTF)
            </button>
          </div>
          <p className="hint">
            Bisa pilih beberapa berkas sekaligus, maksimal {MAX_CUSTOM_FONTS} font.
          </p>
          <SwitchRow
            title="Tanya setiap ekspor"
            detail="Kalau dimatikan, huruf terpilih langsung dipakai."
            checked={settings.exportFont === "ask"}
            onChange={(ask) => updateSettings({ exportFont: ask ? "ask" : defaultExportFontKey() })}
          />
          <p className="hint">
            DOCX dan HTML memakai huruf standar berkasnya, jadi huruf ekspor tidak berlaku di kedua format itu. PDF,
            EPUB, dan gambar tetap mengikuti huruf pilihan.
          </p>
          <p className="hint">
            Huruf bawaan: Literata, EB Garamond, Lora, Merriweather, Crimson Pro. Semuanya berlisensi SIL Open Font
            License.
          </p>
        </SettingsSection>

        <SettingsSection label="DATA" labelIndex={7} cardIndex={8} {...sectionProps}>
          <h3 className="card-title">Cadangan lokal</h3>
          <p className="card-text">
            Satu berkas JSON berisi semua buku, bab, riwayat, dan statistik. Kata sandi dan token sinkronisasi tidak
            ikut ke berkas cadangan.
          </p>
          <p className="hint">
            Cadangan terakhir: {settings.lastBackupAt > 0 ? relative(settings.lastBackupAt) : "belum pernah"}
          </p>
          <div className="button-row">
            <button type="button" className="btn btn-primary btn-sm" onClick={() => void backupNow()}>
              {backupDone ? "Tersimpan" : "Cadangkan JSON"}
            </button>
            <button type="button" className="btn btn-secondary btn-sm" onClick={() => importBackupRef.current?.click()}>
              <Upload size={15} />
              Pulihkan
            </button>
            <button
              type="button"
              className="btn btn-secondary btn-sm"
              onClick={() => setExportDoc(documentForLibrary(data))}
            >
              <FileText size={15} />
              Ekspor pustaka
            </button>
          </div>

          <div className="divider" />

          <h3 className="card-title">Cadangan otomatis</h3>
          <p className="card-text">
            Gydust menulis satu berkas <code>libratamentum-cadangan.json</code> ke folder pilihan setiap ada perubahan,
            dengan jeda 30 detik. Tidak ada unggahan jaringan.
          </p>
          <SwitchRow
            title="Aktifkan cadangan otomatis"
            detail={
              folderSupported
                ? "Pilih folder sekali; Gydust menulis ulang berkas cadangan di folder itu."
                : "Peramban ini tidak mendukung folder cadangan otomatis."
            }
            checked={settings.autoBackup}
            onChange={(value) => void toggleAutoBackup(value)}
          />
          <p className="hint">Folder: {settings.backupFolder || "belum dipilih"}</p>
          {settings.autoBackup && settings.backupFolder && backupPermission !== "granted" ? (
            <p className="hint status-text--danger">
              Izin folder belum diberikan. Cadangan otomatis dijeda dan tidak memunculkan prompt saat halaman dibuka;
              tekan “Cadangkan sekarang” untuk memberi izin.
            </p>
          ) : null}
          <div className="button-row">
            <button
              type="button"
              className="btn btn-secondary btn-sm"
              onClick={() => void chooseBackupFolder()}
              disabled={!folderSupported || folderBusy}
            >
              <FolderOpen size={15} />
              {settings.backupFolder ? "Ganti folder" : "Pilih folder"}
            </button>
            <button
              type="button"
              className="btn btn-secondary btn-sm"
              onClick={() => void backupToFolderNow()}
              disabled={!settings.backupFolder}
            >
              <CloudUpload size={15} />
              Cadangkan sekarang
            </button>
          </div>

          <div className="divider" />

          <button type="button" className="row-link" onClick={() => navigate("sampah")}>
            <span className="row-link-icon">
              <Trash2 size={17} />
            </span>
            <span className="row-link-text">
              <span className="row-link-title">Sampah</span>
              <span className="row-link-sub">{trashCount} naskah</span>
            </span>
            <ChevronRight size={17} className="row-link-chevron" />
          </button>
        </SettingsSection>

        <SettingsSection label="SINKRONISASI" labelIndex={9} cardIndex={10} {...sectionProps}>
          <h3 className="card-title">Cadangan ke cloud sendiri</h3>
          <p className="card-text">
            Salin cadangan JSON ke Google Drive, Dropbox, WebDAV, repo GitHub privat, atau perangkat lain di Wi-Fi
            yang sama. Tidak ada server Gydust.
          </p>
          <p className="hint">Status: {syncStatus}</p>
          <button type="button" className="btn btn-secondary" onClick={() => navigate("sinkronisasi")}>
            Atur sinkronisasi
          </button>
        </SettingsSection>

        <SettingsSection label="FOLDER EKSPOR" labelIndex={11} cardIndex={12} {...sectionProps}>
          <h3 className="card-title">Folder ekspor</h3>
          <p className="card-text">
            {folderSupported
              ? "Bila folder dipilih, berkas ekspor ditulis langsung ke sana. Tanpa folder, berkas diunduh ke folder Unduhan peramban."
              : "Peramban ini tidak mendukung folder ekspor. Berkas selalu diunduh ke folder Unduhan peramban."}
          </p>
          <p className="hint">Folder: {settings.exportFolder || "belum dipilih"}</p>
          <div className="button-row">
            <button
              type="button"
              className="btn btn-secondary btn-sm"
              onClick={() => void chooseExportFolder()}
              disabled={!folderSupported}
            >
              <FolderOpen size={15} />
              {settings.exportFolder ? "Ganti folder" : "Pilih folder"}
            </button>
            {settings.exportFolder ? (
              <button type="button" className="btn btn-ghost btn-sm" onClick={() => void removeExportFolder()}>
                Lepas
              </button>
            ) : null}
          </div>
        </SettingsSection>

        <SettingsSection label="ZONA BAHAYA" labelIndex={13} cardIndex={14} {...sectionProps}>
          <h3 className="card-title">Hapus semua data</h3>
          <p className="card-text">
            Seluruh buku, naskah, riwayat, dan statistik akan dihapus dari perangkat ini. Tindakan ini tidak bisa
            dibatalkan.
          </p>
          <button type="button" className="btn btn-danger" onClick={() => setResetOpen(true)}>
            <Trash2 size={16} />
            Hapus semua data
          </button>
        </SettingsSection>

        <SettingsSection label="TENTANG" labelIndex={15} cardIndex={16} {...sectionProps}>
          <h3 className="card-title">Gydust 1.7.5</h3>
          <p className="card-text">
            Editor menulis untuk naskah panjang. Tulis buku, cerpen, puisi, atau catatan harian tanpa gangguan.
          </p>
          <p className="card-text">
            Semua tulisan tinggal di perangkatmu sebagai berkas JSON. Tidak ada akun dan tidak ada analitik. Internet
            hanya dipakai saat kamu mengunduh paket font atau memakai sinkronisasi.
          </p>
          <p className="card-text">
            Aplikasi ini dibuat oleh Erlangga Dev Studios dengan Kotlin dan Jetpack Compose. Versi web ini memakai
            React dan TypeScript dengan data yang sama. Kodenya terbuka, jadi siapa pun bisa membaca dan
            memeriksanya.
          </p>
          <p className="hint">
            Data tidak dienkripsi dan tidak ada kunci aplikasi. Jangan simpan tulisan rahasia di perangkat yang tidak
            aman.
          </p>
          <div className="divider" />
          <h3 className="card-title">Dukung Gydust</h3>
          <p className="card-text">
            Gydust tetap gratis tanpa iklan. Kalau mau, kamu bisa memberi dukungan lewat Trakteer.
          </p>
          <div className="button-row">
            <a
              className="btn btn-secondary btn-sm"
              href={SUPPORT_URL}
              target="_blank"
              rel="noopener noreferrer"
            >
              <Heart size={15} />
              Buka Trakteer
            </a>
          </div>
          <div className="divider" />
          <div className="link-list">
            <a className="link-row" href="https://github.com/ErlanggaDev-Studios" target="_blank" rel="noreferrer">
              <span>
                <span className="link-label">GitHub</span>
                <span className="link-value">ErlanggaDev-Studios</span>
              </span>
              <ChevronRight size={17} />
            </a>
            <a
              className="link-row"
              href="https://github.com/ErlanggaDev-Studios/Libratamentum"
              target="_blank"
              rel="noreferrer"
            >
              <span>
                <span className="link-label">Kode sumber</span>
                <span className="link-value">ErlanggaDev-Studios/Libratamentum</span>
              </span>
              <ChevronRight size={17} />
            </a>
          </div>
        </SettingsSection>
      </div>

      <input
        ref={importBackupRef}
        type="file"
        accept=".json,application/json"
        hidden
        onChange={async (event) => {
          const file = event.target.files?.[0];
          event.target.value = "";
          if (file) await handleBackupFile(file);
        }}
      />
      <input
        ref={importFontRef}
        type="file"
        accept=".ttf,.otf,font/ttf,font/otf,application/x-font-ttf"
        multiple
        hidden
        onChange={async (event) => {
          const files = event.target.files;
          if (files && files.length > 0) await handleImportFonts(files);
          event.target.value = "";
        }}
      />

      <TypeToConfirmDialog
        open={resetOpen}
        title="Hapus semua data?"
        message="Seluruh buku, naskah, riwayat, dan statistik akan dihapus dari perangkat ini. Buat cadangan JSON terlebih dahulu jika masih diperlukan."
        keyword="HAPUS"
        confirmLabel="Hapus permanen"
        onClose={() => setResetOpen(false)}
        onConfirm={() => {
          resetAll();
          toast("Semua data dihapus.");
          navigate("pustaka");
        }}
      />

      <ExportSheet open={exportDoc !== null} doc={exportDoc} onClose={() => setExportDoc(null)} />
    </div>
  );
}

