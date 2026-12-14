import Link from "next/link";
import { notFound } from "next/navigation";
import { catalogRequest, formatWon, getProduct, productTypeLabel } from "../../../lib/catalog";
import { getCustomerSession } from "../../../lib/customer-session";
import { Suspense } from "react";
import { ProductReviews } from "../../reviews/product-reviews";
import { ProductPhoto } from "../../components/product-card";
import { ProductCheckout } from "./product-checkout";

async function ProductSupplement({ id }: { id: string }) {
  let result;
  try {
    result = await catalogRequest<{ status: "DISABLED" | "UNAVAILABLE" | "AVAILABLE"; note: string | null }>(
      `/api/products/${id}/supplement`,
    );
  } catch {
    result = null;
  }

  if (result?.status === "DISABLED") return null;
  return (
    <p className="catalog-muted mt-4" role={result?.status === "AVAILABLE" ? undefined : "status"}>
      {result?.status === "AVAILABLE" ? result.note : "부가 안내를 불러오지 못했습니다."}
    </p>
  );
}

export default async function ProductPage({ params, searchParams }: {
  params: Promise<{ id: string }>;
  searchParams: Promise<{ reviewPage?: string | string[] }>;
}) {
  const { id } = await params;
  if (!/^[1-9]\d{0,18}$/.test(id) || BigInt(id) > 9223372036854775807n) notFound();
  const product = await getProduct(id);
  if (!product) notFound();
  const [session, { reviewPage: rawReviewPage }] = await Promise.all([getCustomerSession(), searchParams]);
  const parsedReviewPage = typeof rawReviewPage === "string" && /^\d+$/.test(rawReviewPage) ? Number(rawReviewPage) : 0;
  const reviewPage = parsedReviewPage <= 2147483647 ? parsedReviewPage : 0;
  const initialDay = product.reservation
    ? new Intl.DateTimeFormat("sv-SE", { timeZone: "Asia/Seoul", dateStyle: "short" }).format(new Date())
    : undefined;

  return (
    <main className="store-width store-detail">
      <nav className="store-breadcrumb" aria-label="현재 위치">
        <Link href="/">홈</Link><span aria-hidden="true">›</span>
        <Link href="/products">웨딩 상품</Link><span aria-hidden="true">›</span>
        <Link href={`/products?categoryId=${product.category.id}`}>{product.category.name}</Link>
      </nav>
      <div className="store-detail-grid">
        <ProductPhoto product={product} detail />
        <div className="store-detail-information">
          <p className="catalog-muted">{product.category.name} · {productTypeLabel[product.type]}</p>
          <h1 className="catalog-title mt-2">{product.name}</h1>
          <p className="mt-4 max-w-prose text-lg">{product.description}</p>
          <Suspense fallback={null}><ProductSupplement id={id} /></Suspense>
          <dl className="catalog-facts">
            <div><dt>기본가</dt><dd>{formatWon(product.basePrice)}</dd></div>
            {product.shipping && (
              <div>
                <dt>배송 재고</dt>
                <dd>{product.shipping.remainingQuantity > 0 ? `${product.shipping.remainingQuantity}개` : "품절"}</dd>
              </div>
            )}
            {product.reservation && (
              <div><dt>예상 소요 시간</dt><dd>{product.reservation.durationMinutes}분</dd></div>
            )}
          </dl>
          {product.reservation || (product.shipping && session) ? (
            <ProductCheckout key={`${id}:${session?.scope ?? "guest"}`} productId={product.id} options={product.options} scope={session?.scope} initialDay={initialDay} />
          ) : (
            <section className="mt-8" aria-labelledby="options-title">
              <h2 className="text-lg font-semibold" id="options-title">추가 옵션</h2>
              {product.options.length ? (
                <ul className="catalog-options">
                  {product.options.map(({ id, name, priceDelta }) => (
                    <li key={id}><span>{name}</span><span>{priceDelta > 0 ? "+" : ""}{formatWon(priceDelta)}</span></li>
                  ))}
                </ul>
              ) : <p className="catalog-muted mt-2">추가 옵션이 없습니다.</p>}
              {product.shipping && (
                <Link className="catalog-button mt-4" href={`/customer?next=/products/${id}`}>
                  배송 주문 로그인
                </Link>
              )}
            </section>
          )}
        </div>
      </div>
      <Suspense fallback={<p className="mt-10" role="status">리뷰를 불러오는 중…</p>}>
        <ProductReviews id={id} page={reviewPage} scope={session?.scope} />
      </Suspense>
    </main>
  );
}
