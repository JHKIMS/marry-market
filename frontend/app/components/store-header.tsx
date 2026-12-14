import Link from "next/link";

export function StoreHeader() {
  return (
    <header className="store-header">
      <a className="skip-link" href="#store-content">본문 바로가기</a>
      <div className="store-mainbar store-width">
        <Link className="store-brand" href="/" aria-label="Marry Market 홈">
          <span className="store-brand-mark" aria-hidden="true">M</span>
          <span>Marry<span className="store-brand-last">Market</span></span>
        </Link>
        <form className="store-search" action="/products" role="search" aria-label="상품 검색">
          <label className="sr-only" htmlFor="store-search">검색어</label>
          <input id="store-search" type="search" name="q" maxLength={80} placeholder="청첩장, 본식 스냅을 검색해 보세요" />
          <button type="submit" aria-label="검색"><span className="store-search-icon" aria-hidden="true" /></button>
        </form>
        <nav className="store-account" aria-label="고객 메뉴">
          <Link href="/orders">내 주문</Link>
          <Link href="/reservations">내 예약</Link>
          <Link href="/customer/account">내 계정</Link>
        </nav>
      </div>
      <nav className="store-categories" aria-label="상품 탐색">
        <div className="store-width store-categories-inner">
          <Link className="store-all-link" href="/products"><span aria-hidden="true" className="store-menu-icon" />전체 상품</Link>
          <Link href="/products?q=청첩장">청첩장</Link>
          <Link href="/products?q=본식+스냅">본식 스냅</Link>
        </div>
      </nav>
    </header>
  );
}
