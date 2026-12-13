import Link from "next/link";
import { redirect } from "next/navigation";
import { PriceSummary } from "../components/price-summary";
import { signOut } from "../customer/actions";
import type { OrderPage } from "../../lib/checkout";
import { customerRequest } from "../../lib/customer-api";

const orderDate = new Intl.DateTimeFormat("ko-KR", {
  dateStyle: "medium",
  timeStyle: "short",
  timeZone: "Asia/Seoul",
});

export default async function OrdersPage({ searchParams }: {
  searchParams: Promise<{ page?: string | string[] }>;
}) {
  const { page: rawPage } = await searchParams;
  const parsed = typeof rawPage === "string" && /^\d+$/.test(rawPage) ? Number(rawPage) : 0;
  const page = parsed <= 2147483647 ? parsed : 0;
  const result = await customerRequest<OrderPage>(`/api/orders?page=${page}`);

  if (!result.ok && ["UNAUTHENTICATED", "FORBIDDEN"].includes(result.code)) {
    redirect("/customer?next=/orders");
  }

  return (
    <main className="catalog-shell">
      <div className="flex flex-wrap items-center justify-between gap-4">
        <nav className="flex flex-wrap gap-4" aria-label="고객 메뉴">
          <Link className="catalog-text-link" href="/products">상품 목록</Link>
          <Link className="catalog-text-link" href="/reservations">내 예약</Link>
        </nav>
        <form action={signOut}>
          <button className="catalog-text-link" type="submit">로그아웃</button>
        </form>
      </div>
      <h1 className="catalog-title">내 주문</h1>
      {result.ok ? (
        <>
          {result.data.items.length ? (
            <ul className="mt-6 grid max-w-2xl gap-4">
              {result.data.items.map((order) => (
                <li key={order.id} className="checkout-panel">
                  <h2 className="text-xl font-semibold">{order.priceSnapshot.productName}</h2>
                  <time className="catalog-muted" dateTime={order.createdAt}>{orderDate.format(new Date(order.createdAt))}</time>
                  <p className="mt-1 break-all text-sm">주문 번호 {order.id}</p>
                  <PriceSummary quote={order.priceSnapshot} />
                </li>
              ))}
            </ul>
          ) : <p className="mt-6">{page ? "이 페이지에 주문이 없습니다." : "아직 주문 내역이 없습니다."}</p>}
          {(page > 0 || result.data.hasNext) && (
            <nav className="catalog-pagination" aria-label="주문 내역 페이지">
              {page > 0 && <Link className="catalog-text-link" href={`/orders?page=${page - 1}`}>이전</Link>}
              <span aria-current="page">{page + 1}페이지</span>
              {result.data.hasNext && <Link className="catalog-text-link" href={`/orders?page=${page + 1}`}>다음</Link>}
            </nav>
          )}
        </>
      ) : <p className="mt-6" role="alert">주문 내역을 불러오지 못했습니다. 잠시 후 다시 시도해 주세요.</p>}
    </main>
  );
}
