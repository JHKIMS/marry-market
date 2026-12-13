import Link from "next/link";

export default function ProductNotFound() {
  return (
    <main className="catalog-shell">
      <h1 className="catalog-title">상품을 찾을 수 없습니다</h1>
      <Link className="catalog-text-link mt-4 inline-block" href="/products">상품 목록 보기</Link>
    </main>
  );
}
