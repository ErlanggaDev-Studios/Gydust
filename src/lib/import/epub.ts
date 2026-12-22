/**
 * Pembaca EPUB web: buka paket ZIP, tolak EPUB ber-DRM, baca container.xml,
 * OPF (judul, penulis, manifest, spine, sampul), lalu ubah tiap XHTML spine
 * menjadi bab lewat aturan HTML yang sama dengan pembaca HTML.
 */

import { makeDraft, titleFromFilename } from "./plain";
import { chaptersFromLines, plainText, type ImportLine, type RawChapter } from "./lines";
import { coverDataUrl, mimeFromName, readImportZip, zipEntry } from "./package";
import { htmlBlockToLine, htmlBlocksToRawChapters, parseHtmlDocument } from "./html";
import { ImportError, type ImportDraft } from "./types";

const decoder = new TextDecoder();

function parseXml(text: string): Document {
  return new DOMParser().parseFromString(text, "application/xml");
}

function byLocal(root: Document | Element, local: string): Element[] {
  return Array.from(root.getElementsByTagName("*")).filter((element) => element.localName === local);
}

function attrLocal(element: Element, local: string): string | null {
  for (const item of Array.from(element.attributes)) {
    if (item.localName === local) return item.value;
  }
  return null;
}

function resolvePath(baseDir: string, href: string): string {
  let decoded = href;
  try {
    decoded = decodeURIComponent(href);
  } catch {
    // Biarkan href apa adanya.
  }
  const parts = `${baseDir ? `${baseDir}/` : ""}${decoded}`.split("/");
  const out: string[] = [];
  for (const part of parts) {
    if (!part || part === ".") continue;
    if (part === "..") out.pop();
    else out.push(part);
  }
  return out.join("/");
}

function dirOf(path: string): string {
  const slash = path.lastIndexOf("/");
  return slash < 0 ? "" : path.slice(0, slash);
}

interface ManifestItem {
  id: string;
  href: string;
  mediaType: string;
  properties: string;
}

export async function readEpubBytes(
  bytes: Uint8Array,
  fileName: string,
  fingerprint: string,
): Promise<ImportDraft> {
  const files = await readImportZip(bytes);
  const encryption = zipEntry(files, "META-INF/encryption.xml");
  if (encryption) {
    const xml = decoder.decode(encryption);
    if (/EncryptedData/i.test(xml) && /CipherReference/i.test(xml)) {
      throw new ImportError("EPUB ber-DRM atau terenkripsi tidak didukung.");
    }
  }
  const containerBytes = zipEntry(files, "META-INF/container.xml");
  if (!containerBytes) throw new ImportError("Berkas EPUB tidak memuat META-INF/container.xml.");
  const container = parseXml(decoder.decode(containerBytes));
  const rootfile = byLocal(container, "rootfile")[0];
  const opfPath = rootfile ? attrLocal(rootfile, "full-path") : null;
  if (!opfPath) throw new ImportError("EPUB tidak menunjuk berkas OPF.");
  const opfBytes = zipEntry(files, opfPath);
  if (!opfBytes) throw new ImportError("Berkas OPF di dalam EPUB tidak ditemukan.");
  const opf = parseXml(decoder.decode(opfBytes));
  if (opf.getElementsByTagName("parsererror").length > 0) {
    throw new ImportError("Berkas OPF rusak dan tidak bisa dibaca.");
  }
  const baseDir = dirOf(opfPath);

  const titleMeta = byLocal(opf, "title").map((el) => el.textContent?.trim() ?? "").find(Boolean) ?? "";
  const authorMeta = byLocal(opf, "creator").map((el) => el.textContent?.trim() ?? "").find(Boolean) ?? "";

  const manifest = new Map<string, ManifestItem>();
  for (const item of byLocal(opf, "item")) {
    const id = attrLocal(item, "id");
    const href = attrLocal(item, "href");
    if (!id || !href) continue;
    manifest.set(id, {
      id,
      href: resolvePath(baseDir, href),
      mediaType: attrLocal(item, "media-type") ?? "",
      properties: attrLocal(item, "properties") ?? "",
    });
  }

  let coverItem: ManifestItem | null = null;
  for (const item of manifest.values()) {
    if (item.properties.split(/\s+/).includes("cover-image")) {
      coverItem = item;
      break;
    }
  }
  if (!coverItem) {
    const metaCover = byLocal(opf, "meta").find((meta) => (attrLocal(meta, "name") ?? "").toLowerCase() === "cover");
    const coverId = metaCover ? attrLocal(metaCover, "content") : null;
    if (coverId && manifest.has(coverId)) coverItem = manifest.get(coverId) ?? null;
  }
  if (!coverItem) {
    coverItem =
      [...manifest.values()].find(
        (item) => item.mediaType.startsWith("image/") && /cover/i.test(item.href),
      ) ?? null;
  }
  let coverImage: string | undefined;
  let coverSource: string | undefined;
  if (coverItem) {
    const data = zipEntry(files, coverItem.href);
    if (data) {
      const mime = coverItem.mediaType.startsWith("image/") ? coverItem.mediaType : mimeFromName(coverItem.href);
      const url = coverDataUrl(data, mime);
      if (url) {
        coverImage = url;
        coverSource = url;
      }
    }
  }

  const spineIds: string[] = [];
  for (const itemref of byLocal(opf, "itemref")) {
    const idref = attrLocal(itemref, "idref");
    if (!idref) continue;
    if ((attrLocal(itemref, "linear") ?? "yes").toLowerCase() === "no") continue;
    spineIds.push(idref);
  }
  if (spineIds.length === 0) throw new ImportError("EPUB tidak memuat daftar isi (spine).");

  const title = titleMeta || titleFromFilename(fileName);
  const items = spineIds
    .map((id) => manifest.get(id))
    .filter((item): item is ManifestItem => !!item && /xhtml|html/i.test(item.mediaType + item.href));

  const rawChapters: RawChapter[] = [];
  if (items.length === 1) {
    const item = items[0];
    const data = zipEntry(files, item.href);
    if (!data) throw new ImportError("Isi EPUB tidak lengkap; berkas XHTML hilang.");
    const parsed = parseHtmlDocument(decoder.decode(data));
    rawChapters.push(...htmlBlocksToRawChapters(parsed.blocks, title));
  } else {
    for (const item of items) {
      const data = zipEntry(files, item.href);
      if (!data) continue;
      const parsed = parseHtmlDocument(decoder.decode(data));
      let chapterTitle = "";
      const lines: ImportLine[] = [];
      for (const block of parsed.blocks) {
        const text = plainText(block.runs).trim();
        if (!chapterTitle && block.kind === "heading" && text) {
          chapterTitle = text;
          continue;
        }
        lines.push(htmlBlockToLine(block));
      }
      rawChapters.push({ title: chapterTitle, lines });
    }
  }
  const chapters = chaptersFromLines(rawChapters);
  if (chapters.length === 0) throw new ImportError("EPUB tidak memuat teks yang bisa diimpor.");

  return makeDraft({
    format: "epub",
    title,
    author: authorMeta,
    chapters,
    fileName,
    fileBytes: bytes.byteLength,
    fingerprint,
    coverImage,
    coverSource,
    warnings: ["Gambar, CSS, dan catatan kaki di dalam EPUB tidak diimpor; hanya teks dan gayanya yang diambil."],
  });
}
