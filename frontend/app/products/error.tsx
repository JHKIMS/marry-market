"use client";

import Link from "next/link";
import { useRouter } from "next/navigation";

export default function CatalogError({ reset }: { reset: () => void }) {
  const router = useRouter();
  return (
    <main className="catalog-shell">
      <h1 className="catalog-title">상품 정보를 불러오지 못했습니다</h1>
      <p className="mt-4">잠시 후 다시 시도해 주세요.</p>
      <div className="mt-6 flex flex-wrap items-center gap-4">
        <button className="catalog-button" onClick={() => { router.refresh(); reset(); }}>
          다시 시도
        </button>
        <Link className="catalog-text-link" href="/">메인으로</Link>
      </div>
    </main>
  );
}
