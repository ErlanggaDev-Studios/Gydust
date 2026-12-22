// @vitest-environment node
import { describe, expect, it, vi } from "vitest";
import { readImportFile } from "./index";
import { readImageList, buildOcrDraft } from "./ocr";

const png = new Uint8Array([0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a, 1, 2, 3, 4]);
const jpg = new Uint8Array([0xff, 0xd8, 0xff, 0xe0, 1, 2, 3, 4]);

describe("impor gambar + OCR lokal", () => {
  it("memakai mesin OCR, memecah bab, dan memilih bahasa bawaan ind+eng", async () => {
    const recognize = vi.fn(async (_image: Uint8Array, _language: string, _progress: unknown, _signal?: AbortSignal) => "BAB 1\nHalo dunia dari gambar\nBAB 2\nIsi kedua");
    const draft = await readImportFile("foto_naskah.png", png, { recognize });
    expect(recognize).toHaveBeenCalledTimes(1);
    expect(recognize.mock.calls[0][1]).toBe("ind+eng");
    expect(draft.format).toBe("image");
    expect(draft.title).toBe("foto naskah");
    expect(draft.chapters.map((chapter) => chapter.title)).toEqual(["BAB 1", "BAB 2"]);
    expect(draft.chapters[0].body).toContain("Halo dunia dari gambar");
    expect(draft.chapters[1].body).toContain("Isi kedua");
    expect(draft.warnings.length).toBeGreaterThan(0);
  });

  it("meneruskan pilihan bahasa ke mesin OCR", async () => {
    const recognize = vi.fn(async (_image: Uint8Array, _language: string, _progress: unknown, _signal?: AbortSignal) => "Hello");
    const draft = await readImportFile("foto.jpg", jpg, { language: "eng", recognize });
    expect(recognize.mock.calls[0][1]).toBe("eng");
    expect(draft.chapters[0].body).toBe("Hello");
  });

  it("menolak gambar rusak atau bukan gambar", async () => {
    const recognize = vi.fn(async () => "x");
    await expect(readImportFile("palsu.png", new TextEncoder().encode("bukan gambar"), { recognize })).rejects.toThrow(
      "bukan PNG/JPG/WebP",
    );
    expect(recognize).not.toHaveBeenCalled();
  });

  it("menolak gambar tanpa teks", async () => {
    const recognize = vi.fn(async () => "   \n ");
    await expect(readImportFile("kosong.png", png, { recognize })).rejects.toThrow("Teks tidak ditemukan");
  });

  it("membatalkan impor saat sinyal dibatalkan", async () => {
    const controller = new AbortController();
    const recognize = vi.fn(async () => {
      controller.abort();
      return "Halo";
    });
    await expect(
      readImportFile("foto.png", png, { recognize, signal: controller.signal }),
    ).rejects.toThrow("dibatalkan");
  });

  it("banyak gambar menjadi satu buku dengan batas 30 gambar", async () => {
    const recognize = vi.fn(async (image: Uint8Array) => (image === png ? "BAB 1\nHalaman satu" : "Halaman dua"));
    const draft = await readImageList(
      [
        { name: "halaman_1.png", bytes: png },
        { name: "halaman_2.png", bytes: jpg },
      ],
      { recognize },
    );
    expect(recognize).toHaveBeenCalledTimes(2);
    expect(draft.title).toBe("halaman 1");
    expect(draft.chapters[0].body).toContain("Halaman satu");
    expect(draft.chapters[0].body).toContain("Halaman dua");
    const many = Array.from({ length: 31 }, (_, index) => ({ name: `f${index}.png`, bytes: png }));
    await expect(readImageList(many, { recognize })).rejects.toThrow("maksimal 30");
  });

  it("buildOcrDraft menolak teks kosong", () => {
    expect(() =>
      buildOcrDraft({ pages: ["", "  "], title: "", fileName: "a.png", fileBytes: 1, fingerprint: "f" }),
    ).toThrow("Teks tidak ditemukan");
  });
});
