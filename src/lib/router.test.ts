import { afterEach, beforeEach, describe, expect, it } from "vitest";
import { back, libraryAliasTarget, navigate, parseRoute } from "./router";

interface Entry {
  state: unknown;
  hash: string;
}

let entries: Entry[];
let index: number;
let location: { hash: string };
let dispatched: string[];

function installWindow(): void {
  entries = [{ state: null, hash: "" }];
  index = 0;
  location = { hash: "" };
  dispatched = [];
  const windowStub = {
    location,
    history: {
      get length() {
        return entries.length;
      },
      get state() {
        return entries[index]?.state ?? null;
      },
      pushState: (state: unknown, _title: string, url: string) => {
        entries = entries.slice(0, index + 1);
        entries.push({ state, hash: url });
        index = entries.length - 1;
        location.hash = url;
      },
      replaceState: (state: unknown, _title: string, url: string) => {
        entries[index] = { state, hash: url };
        location.hash = url;
      },
      back: () => {
        if (index > 0) {
          index -= 1;
          location.hash = entries[index].hash;
          dispatched.push("popstate");
        }
      },
    },
    dispatchEvent: (event: Event) => {
      dispatched.push(event.type);
      return true;
    },
  };
  (globalThis as Record<string, unknown>).window = windowStub;
}

beforeEach(installWindow);

afterEach(() => {
  delete (globalThis as Record<string, unknown>).window;
});

describe("riwayat router", () => {
  it("kembali dari editor ke buku lalu ke pustaka tanpa mendorong riwayat baru", () => {
    entries[0] = { state: { libratamentumDepth: 0 }, hash: "#/" };
    location.hash = "#/";
    navigate("buku/b1");
    navigate("tulis/c1");
    expect(entries.length).toBe(3);
    expect(location.hash).toBe("#/tulis/c1");

    back("pustaka");
    expect(location.hash).toBe("#/buku/b1");
    back("pustaka");
    expect(location.hash).toBe("#/");
    expect(entries.length).toBe(3);
  });

  it("halaman yang dibuka langsung diganti ke fallback, bukan ditumpuk", () => {
    location.hash = "#/tulis/c1";
    entries[0] = { state: null, hash: "#/tulis/c1" };
    back("buku/b1");
    expect(entries.length).toBe(1);
    expect(location.hash).toBe("#/buku/b1");
  });

  it("navigasi ke hash yang sama tidak menambah entri", () => {
    navigate("tulis/c1");
    const count = entries.length;
    navigate("tulis/c1");
    expect(entries.length).toBe(count);
    expect(dispatched).toContain("libratamentum:route");
  });
});

describe("rute rak buku", () => {
  it("beranda dan pustaka adalah rak buku yang sama di alamat kanonik #/", () => {
    expect(parseRoute("#/")).toEqual({ name: "library" });
    expect(parseRoute("#/pustaka")).toEqual({ name: "library" });
    expect(parseRoute("#/beranda")).toEqual({ name: "library" });
  });

  it("tombol Pustaka dan alias lama diarahkan ke #/", () => {
    navigate("pustaka");
    expect(location.hash).toBe("#/");
    expect(entries.length).toBe(2);
    navigate("beranda");
    expect(location.hash).toBe("#/");
    expect(entries.length).toBe(2);
  });

  it("hash alias lama diganti ke #/ dan hash kanonik tidak diubah", () => {
    expect(libraryAliasTarget("#/pustaka")).toBe("#/");
    expect(libraryAliasTarget("#/beranda/")).toBe("#/");
    expect(libraryAliasTarget("#/")).toBeNull();
    expect(libraryAliasTarget("#/buku/b1")).toBeNull();
  });
});
