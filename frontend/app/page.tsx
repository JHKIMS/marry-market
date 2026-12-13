import Link from "next/link";

export default function Home() {
  return (
    <main className="mx-auto flex min-h-dvh max-w-4xl flex-col justify-center px-6 py-16 sm:px-12">
      <h1 className="font-serif text-5xl tracking-tight sm:text-7xl">Marry Market</h1>
      <p className="mt-5 text-lg">웨딩 상품과 예약</p>
      <dl className="mt-12 grid gap-x-10 gap-y-6 border-t border-[#aab6aa] pt-6 sm:grid-cols-2">
        <div>
          <dt className="font-semibold">배송 상품</dt>
          <dd className="mt-1 text-[#40584b]">청첩장, 답례품, 웨딩 소품</dd>
        </div>
        <div>
          <dt className="font-semibold">예약 상품</dt>
          <dd className="mt-1 text-[#40584b]">본식 스냅, 웨딩 스튜디오, 메이크업</dd>
        </div>
      </dl>
      <div className="mt-8 flex flex-wrap items-center gap-4">
        <Link className="catalog-button" href="/products">상품 둘러보기</Link>
        <Link className="catalog-text-link" href="/orders">내 주문</Link>
        <Link className="catalog-text-link" href="/reservations">내 예약</Link>
      </div>
    </main>
  );
}
