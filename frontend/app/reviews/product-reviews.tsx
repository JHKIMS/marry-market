import Link from "next/link";
import { customerRequest } from "../../lib/customer-api";
import { getReviews, type MyReview } from "../../lib/reviews";
import { ReviewForm } from "./review-form";

const dates = new Intl.DateTimeFormat("ko-KR", { dateStyle: "medium", timeZone: "Asia/Seoul" });

export async function ProductReviews({ id, page, scope }: { id: string; page: number; scope?: string }) {
  const [reviews, mine] = await Promise.all([
    getReviews(id, page),
    scope ? customerRequest<MyReview>(`/api/products/${id}/reviews/mine`, { scope }) : null,
  ]);
  const own = mine?.ok ? mine.data : null;

  return (
    <section className="mt-10 max-w-2xl border-t border-[#aab6aa] pt-6" aria-labelledby="product-reviews">
      <h2 className="text-xl font-semibold" id="product-reviews">상품 리뷰</h2>
      {reviews ? (
        <>
          <p className="mt-2">
            {reviews.summary.reviewCount
              ? `평점 ${reviews.summary.averageRating} / 5 · 리뷰 ${reviews.summary.reviewCount}건`
              : "아직 리뷰가 없습니다."}
          </p>
          {reviews.items.length > 0 && (
            <ul className="catalog-options">
              {reviews.items.map((review) => (
                <li key={review.id} className="!block">
                  <p className="font-semibold">{review.rating}점 <time className="catalog-muted font-normal" dateTime={review.createdAt}>{dates.format(new Date(review.createdAt))}</time></p>
                  <p className="mt-1 whitespace-pre-wrap break-words">{review.content}</p>
                </li>
              ))}
            </ul>
          )}
          {(page > 0 || reviews.hasNext) && (
            <nav className="catalog-pagination" aria-label="리뷰 페이지">
              {page > 0 && <Link className="catalog-text-link" href={`?reviewPage=${page - 1}#product-reviews`}>이전</Link>}
              <span aria-current="page">{page + 1}페이지</span>
              {reviews.hasNext && <Link className="catalog-text-link" href={`?reviewPage=${page + 1}#product-reviews`}>다음</Link>}
            </nav>
          )}
        </>
      ) : <p className="mt-2" role="status">리뷰를 불러오지 못했습니다.</p>}
      {scope && own && (own.eligible || own.review) && (
        <ReviewForm key={own.review?.updatedAt ?? "new"} productId={id} review={own.review} scope={scope} />
      )}
      {own && !own.eligible && !own.review && <p className="catalog-muted mt-4">구매 이력이 확인되면 리뷰를 작성할 수 있습니다.</p>}
      {mine && !mine.ok && <p className="catalog-muted mt-4">리뷰 작성 가능 여부를 확인하지 못했습니다.</p>}
      {!scope && <Link className="catalog-text-link mt-4 inline-block" href={`/customer?next=/products/${id}`}>리뷰 작성 로그인</Link>}
    </section>
  );
}
