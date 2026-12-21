import { describe, expect, it, vi } from "vitest";
import { ensureFolderPermission } from "./folders";

describe("izin folder cadangan", () => {
  it("izin sudah granted tidak meminta prompt", async () => {
    const requestPermission = vi.fn(async () => "granted" as PermissionState);
    const allowed = await ensureFolderPermission(
      { queryPermission: async () => "granted", requestPermission },
      false,
    );
    expect(allowed).toBe(true);
    expect(requestPermission).not.toHaveBeenCalled();
  });

  it("tanpa prompt, izin yang belum diberikan dilewati", async () => {
    const requestPermission = vi.fn(async () => "granted" as PermissionState);
    const allowed = await ensureFolderPermission(
      { queryPermission: async () => "prompt", requestPermission },
      false,
    );
    expect(allowed).toBe(false);
    expect(requestPermission).not.toHaveBeenCalled();
  });

  it("dengan prompt dari aksi pengguna, izin diminta sekali", async () => {
    const requestPermission = vi.fn(async () => "granted" as PermissionState);
    const allowed = await ensureFolderPermission(
      { queryPermission: async () => "prompt", requestPermission },
      true,
    );
    expect(allowed).toBe(true);
    expect(requestPermission).toHaveBeenCalledTimes(1);
    expect(requestPermission).toHaveBeenCalledWith({ mode: "readwrite" });
  });

  it("prompt ditolak berarti tidak boleh menulis", async () => {
    const allowed = await ensureFolderPermission(
      {
        queryPermission: async () => "prompt",
        requestPermission: async () => "denied",
      },
      true,
    );
    expect(allowed).toBe(false);
  });
});
