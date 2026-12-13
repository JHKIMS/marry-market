import Link from "next/link";
import { notFound } from "next/navigation";
import { formatWon, getProduct, productTypeLabel } from "../../../lib/catalog";
import { getCustomerSession } from "../../../lib/customer-session";
import { ProductCheckout } from "./product-checkout";

export default async function ProductPage({ params }: { params: Promise<{ id: string }> }) {
  const { id } = await params;
  if (!/^[1-9]\d{0,18}$/.test(id) || BigInt(id) > 9223372036854775807n) notFound();
  const product = await getProduct(id);
  if (!product) notFound();
  const session = await getCustomerSession();
  const initialDay = product.reservation
    ? new Intl.DateTimeFormat("sv-SE", { timeZone: "Asia/Seoul", dateStyle: "short" }).format(new Date())
    : undefined;

  return (
    <main className="catalog-shell">
      <Link className="catalog-text-link" href="/products">상품 목록</Link>
      <p className="catalog-muted mt-8">{product.category.name} · {productTypeLabel[product.type]}</p>
      <h1 className="catalog-title mt-2">{product.name}</h1>
      <p className="mt-4 max-w-prose text-lg">{product.description}</p>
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
    </main>
  );
}
