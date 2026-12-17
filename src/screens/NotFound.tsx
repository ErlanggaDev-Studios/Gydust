import { Compass } from "lucide-react";
import { EmptyState } from "../components/EmptyState";
import { TopBar } from "../components/TopBar";
import { navigate } from "../lib/router";

export function NotFoundScreen() {
  return (
    <div className="page">
      <TopBar title="Tidak ditemukan" onBack={() => navigate("pustaka")} />
      <div className="page-body">
        <EmptyState
          icon={<Compass size={26} />}
          title="Halaman tidak ditemukan"
          text="Alamat ini tidak ada di Libratamentum. Kembali ke rak buku untuk melanjutkan menulis."
          action={
            <button type="button" className="btn btn-primary" onClick={() => navigate("pustaka")}>
              Kembali ke pustaka
            </button>
          }
        />
      </div>
    </div>
  );
}
