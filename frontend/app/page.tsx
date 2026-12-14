import Image from "next/image";
import Link from "next/link";
import { Suspense } from "react";
import { listProducts } from "../lib/catalog";
import { ProductCard } from "./components/product-card";

async function HomeProducts() {
  const products = await listProducts(new URLSearchParams({ size: "8" })).catch(() => null);
  if (!products) return <p className="catalog-state" role="status">상품을 불러오지 못했어요. 잠시 후 다시 확인해 주세요.</p>;
  if (!products.items.length) return <p className="catalog-state">등록된 상품이 없습니다.</p>;

  return (
    <ul className="catalog-grid">
      {products.items.map((product) => <li key={product.id}><ProductCard product={product} /></li>)}
    </ul>
  );
}

export default function Home() {
  return (
    <main className="store-width store-home">
      <section className="store-hero" aria-labelledby="store-headline">
        <div className="store-hero-copy">
          <h1 id="store-headline">초대하는 마음,<br />기억할 순간</h1>
          <p>마음을 전할 청첩장을 고르고, 결혼식 날을 담을 본식 스냅을 예약해 보세요.</p>
          <div className="store-hero-actions">
            <Link href="/products?q=청첩장">청첩장 보기</Link>
            <Link href="/products?q=본식+스냅">본식 스냅 보기</Link>
          </div>
        </div>
        <div className="store-hero-scene" aria-hidden="true">
          <div className="store-hero-image">
            <Image src="/market/garden-wedding.webp" alt="" fill preload sizes="(max-width: 760px) 80vw, (max-width: 1240px) 43vw, 500px" />
          </div>
          <div className="store-hero-invitation">
            <span>Marry Market</span>
            <span>결혼식에<br />초대합니다</span>
          </div>
        </div>
      </section>
      <section className="store-shelf" aria-labelledby="home-products">
        <div className="store-section-heading">
          <h2 id="home-products">웨딩 상품 둘러보기</h2>
          <Link href="/products" className="store-more">전체 보기 <span aria-hidden="true">›</span></Link>
        </div>
        <Suspense fallback={<p className="catalog-state" role="status">상품을 불러오는 중…</p>}>
          <HomeProducts />
        </Suspense>
      </section>
    </main>
  );
}
