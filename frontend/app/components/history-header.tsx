import Link from "next/link";
import { signOut } from "../customer/actions";

export function HistoryHeader({ current }: { current: "orders" | "reservations" }) {
  return (
    <>
      <div className="history-toolbar">
        <Link className="history-back" href="/products">상품 목록</Link>
        <form action={signOut}>
          <button className="history-sign-out" type="submit">로그아웃</button>
        </form>
      </div>
      <h1 className="catalog-title history-title">{current === "orders" ? "내 주문" : "내 예약"}</h1>
      <nav className="history-tabs" aria-label="주문·예약 내역">
        <Link href="/orders" aria-current={current === "orders" ? "page" : undefined}>주문 내역</Link>
        <Link href="/reservations" aria-current={current === "reservations" ? "page" : undefined}>예약 내역</Link>
      </nav>
    </>
  );
}
