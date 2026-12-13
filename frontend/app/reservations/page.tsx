import Link from "next/link";
import { redirect } from "next/navigation";
import { bookingDate, bookingTime, type ReservationPage } from "../../lib/checkout";
import { customerRequest } from "../../lib/customer-api";
import { getCustomerSession } from "../../lib/customer-session";
import { PriceSummary } from "../components/price-summary";
import { signOut } from "../customer/actions";
import { CancelButton } from "./cancel-button";

export default async function ReservationsPage({ searchParams }: {
  searchParams: Promise<{ page?: string | string[] }>;
}) {
  const { page: rawPage } = await searchParams;
  const parsed = typeof rawPage === "string" && /^\d+$/.test(rawPage) ? Number(rawPage) : 0;
  const page = parsed <= 2147483647 ? parsed : 0;
  const session = await getCustomerSession();
  if (!session) redirect("/customer?next=/reservations");

  const result = await customerRequest<ReservationPage>(`/api/reservations?page=${page}`, { scope: session.scope });
  if (!result.ok && ["UNAUTHENTICATED", "FORBIDDEN"].includes(result.code)) {
    redirect("/customer?next=/reservations");
  }

  const now = new Date().getTime();
  return (
    <main className="catalog-shell">
      <div className="flex flex-wrap items-center justify-between gap-4">
        <nav className="flex flex-wrap gap-4" aria-label="고객 메뉴">
          <Link className="catalog-text-link" href="/products">상품 목록</Link>
          <Link className="catalog-text-link" href="/orders">내 주문</Link>
        </nav>
        <form action={signOut}>
          <button className="catalog-text-link" type="submit">로그아웃</button>
        </form>
      </div>
      <h1 className="catalog-title">내 예약</h1>
      {result.ok ? (
        <>
          {result.data.items.length ? (
            <ul className="mt-6 grid max-w-2xl gap-4">
              {result.data.items.map((reservation) => {
                const cancelled = reservation.status === "CANCELLED";
                const canCancel = Date.parse(reservation.startsAt) - now > 24 * 60 * 60 * 1000;
                return (
                  <li key={reservation.id} className="checkout-panel">
                    <h2 className="text-xl font-semibold">{reservation.priceSnapshot.productName}</h2>
                    <p className="mt-2">{bookingTime(reservation)} (한국 시간)</p>
                    <p className="mt-1 break-all text-sm">예약 번호 {reservation.id}</p>
                    <p className="mt-2" role="status">{cancelled ? "취소 완료" : "예약 확정"}</p>
                    {reservation.cancelledAt && (
                      <p className="catalog-muted">취소 시각 {bookingDate.format(new Date(reservation.cancelledAt))}</p>
                    )}
                    <PriceSummary quote={reservation.priceSnapshot} />
                    {!cancelled && (
                      <>
                        <p className="mt-4 text-sm catalog-muted">
                          {canCancel ? "예약 시작까지 24시간보다 많이 남았을 때 취소할 수 있습니다." : "예약 시작까지 24시간 이하로 남아 취소할 수 없습니다."}
                        </p>
                        {canCancel && <CancelButton id={reservation.id} scope={session.scope} />}
                      </>
                    )}
                  </li>
                );
              })}
            </ul>
          ) : <p className="mt-6">{page ? "이 페이지에 예약이 없습니다." : "아직 예약 내역이 없습니다."}</p>}
          {(page > 0 || result.data.hasNext) && (
            <nav className="catalog-pagination" aria-label="예약 내역 페이지">
              {page > 0 && <Link className="catalog-text-link" href={`/reservations?page=${page - 1}`}>이전</Link>}
              <span aria-current="page">{page + 1}페이지</span>
              {result.data.hasNext && <Link className="catalog-text-link" href={`/reservations?page=${page + 1}`}>다음</Link>}
            </nav>
          )}
        </>
      ) : <p className="mt-6" role="alert">예약 내역을 불러오지 못했습니다. 잠시 후 다시 시도해 주세요.</p>}
    </main>
  );
}
