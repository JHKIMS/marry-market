import Link from "next/link";
import { listCategories, listProducts } from "../../lib/catalog";

import { ProductCard } from "../components/product-card";

type SearchParams = Record<string, string | string[] | undefined>;

export default async function ProductsPage({ searchParams }: { searchParams: Promise<SearchParams> }) {
  const params = await searchParams;
  const categoryId = typeof params.categoryId === "string" && /^[1-9]\d*$/.test(params.categoryId)
    && Number.isSafeInteger(Number(params.categoryId)) ? params.categoryId : "";
  const requestedPage = typeof params.page === "string" && /^\d+$/.test(params.page) ? Number(params.page) : 0;
  const page = requestedPage <= 2147483647 ? requestedPage : 0;
  const sort = params.sort === "PRICE_DESC" ? "PRICE_DESC" : "PRICE_ASC";
  const query = new URLSearchParams({ page: String(page), size: "20", sort });
  const keyword = typeof params.q === "string" ? params.q.trim().slice(0, 80) : "";
  if (keyword) query.set("q", keyword);
  if (categoryId) query.set("categoryId", categoryId);
  const [products, categories] = await Promise.all([listProducts(query), listCategories()]);
  if (!products || !categories) throw new Error("Catalog endpoint is unavailable");

  const activeCategory = categories.find(({ id }) => String(id) === categoryId);

  function pageHref(target: number) {
    const next = new URLSearchParams(query);
    next.set("page", String(target));
    return `/products?${next}`;
  }

  return (
    <main className="store-width store-listing">
      <nav className="store-breadcrumb" aria-label="현재 위치">
        <Link href="/">홈</Link><span aria-hidden="true">›</span><span>웨딩 상품</span>
      </nav>
      <h1 className="catalog-title">{keyword ? `“${keyword}” 검색 결과` : activeCategory?.name ?? "웨딩 상품"}</h1>
      <form action="/products" className="catalog-filters">
        {keyword && <input type="hidden" name="q" value={keyword} />}
        <label>
          카테고리
          <span className="select-field">
            <select className="checkout-input" name="categoryId" defaultValue={categoryId}>
              <option value="">전체</option>
              {categoryId && !categories.some(({ id }) => String(id) === categoryId) && (
                <option value={categoryId}>없는 카테고리</option>
              )}
              {categories.map(({ id, name }) => <option key={id} value={id}>{name}</option>)}
            </select>
          </span>
        </label>
        <label>
          가격 정렬
          <span className="select-field">
            <select className="checkout-input" name="sort" defaultValue={sort}>
              <option value="PRICE_ASC">낮은 가격순</option>
              <option value="PRICE_DESC">높은 가격순</option>
            </select>
          </span>
        </label>
        <button className="catalog-button" type="submit">적용</button>
      </form>
      {products.items.length ? (
        <ul className="catalog-grid">
          {products.items.map((product) => (
            <li key={product.id}>
              <ProductCard product={product} />
            </li>
          ))}
        </ul>
      ) : (
        <div className="catalog-state">
          <p>{keyword ? "검색어와 일치하는 상품이 없습니다." : "이 페이지에 표시할 상품이 없습니다."}</p>
          <Link className="catalog-text-link" href="/products">전체 상품 보기</Link>
        </div>
      )}
      {(page > 0 || products.hasNext) && (
        <nav className="catalog-pagination" aria-label="상품 목록 페이지">
          {page > 0 && <Link className="catalog-text-link" href={pageHref(page - 1)}>이전</Link>}
          <span aria-current="page">{page + 1}페이지</span>
          {products.hasNext && <Link className="catalog-text-link" href={pageHref(page + 1)}>다음</Link>}
        </nav>
      )}
    </main>
  );
}
