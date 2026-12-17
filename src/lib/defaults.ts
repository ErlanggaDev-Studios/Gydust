import type { AppData, Settings, SyncSettings } from "./types";

export const STORAGE_KEY = "libratamentum.v1";
export const SCHEMA_VERSION = 3;
/** Tombstone disimpan 90 hari di cloud. */
export const TOMBSTONE_TTL_MILLIS = 90 * 24 * 3600 * 1000;
export const MAX_SNAPSHOTS = 40;
export const DEFAULT_PHRASES = ["“", "”", "—", "…", "Tiba-tiba,", "Sementara itu,"];

export const DEFAULT_SYNC: SyncSettings = {
  enabled: false,
  provider: "off",
  uploadOnClose: true,
  mergeOnOpen: true,
  webdavUrl: "",
  webdavUser: "",
  webdavPassword: "",
  githubRepo: "",
  githubPath: "libratamentum.json",
  githubBranch: "main",
  githubToken: "",
  clientId: "",
  clientSecret: "",
  accessToken: "",
  refreshToken: "",
  tokenExpiresAt: 0,
  lastSyncAt: 0,
  lastError: "",
  portableUpdatedAt: 0,
};

export const DEFAULT_SETTINGS: Settings = {
  theme: "kertas",
  fontSize: 19,
  lineHeight: 1.75,
  font: "serif",
  dailyGoal: 500,
  widthDp: 720,
  paragraphSpacing: 0.6,
  rulings: false,
  phrases: [...DEFAULT_PHRASES],
  lastDocId: null,
  exportFont: "ask",
  seenExportFontTip: false,
  autoBackup: false,
  backupFolder: "",
  backupDocUri: "",
  lastBackupAt: 0,
  exportFolder: "",
  editorFontKey: "",
  profile: { penName: "", fullName: "", bio: "" },
  sync: { ...DEFAULT_SYNC },
};

export function emptyData(settings: Settings = DEFAULT_SETTINGS): AppData {
  return {
    schema: SCHEMA_VERSION,
    books: [],
    chapters: [],
    snapshots: [],
    daily: [],
    tombstones: [],
    settings: {
      ...settings,
      phrases: [...settings.phrases],
      profile: { ...settings.profile },
      sync: { ...settings.sync },
    },
  };
}
