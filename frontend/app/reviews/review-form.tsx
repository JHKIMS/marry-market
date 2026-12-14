"use client";

import { useActionState, useState } from "react";
import type { Review } from "../../lib/reviews";
import { changeReview } from "./actions";

export function ReviewForm({ productId, review, scope }: { productId: string; review: Review | null; scope: string }) {
  const [error, action, pending] = useActionState(changeReview.bind(null, productId, review?.id ?? null, scope), "");
  const [rating, setRating] = useState(review?.rating ?? 5);
  const [content, setContent] = useState(review?.content ?? "");
  const [confirming, setConfirming] = useState(false);

  return (
    <form action={action} className="checkout-panel mt-4">
      <fieldset className="grid gap-3" disabled={pending}>
        <legend className="font-semibold">{review ? "내 리뷰 수정" : "리뷰 작성"}</legend>
        <label className="grid w-fit gap-1">
          별점
          <span className="select-field">
            <select className="checkout-input" name="rating" value={rating} onChange={(event) => setRating(Number(event.target.value))}>
              {[5, 4, 3, 2, 1].map((rating) => <option key={rating} value={rating}>{rating}점</option>)}
            </select>
          </span>
        </label>
        <label className="grid gap-1">
          리뷰 내용
          <textarea className="checkout-input w-full" name="content" rows={4} required maxLength={2000} value={content} onChange={(event) => setContent(event.target.value)} />
        </label>
        <div className="flex flex-wrap gap-3">
          <button className="catalog-button" type="submit">{review ? "수정 저장" : "리뷰 등록"}</button>
          {review && !confirming && (
            <button className="catalog-text-link" type="button" onClick={() => setConfirming(true)}>리뷰 삭제</button>
          )}
          {review && confirming && (
            <>
              <button className="catalog-text-link" type="submit" name="intent" value="delete" formNoValidate>삭제 확정</button>
              <button className="catalog-text-link" type="button" onClick={() => setConfirming(false)}>리뷰 유지</button>
            </>
          )}
        </div>
      </fieldset>
      {pending && <p role="status" className="mt-2">처리 중…</p>}
      {error && <p role="alert" className="mt-2">{error}</p>}
    </form>
  );
}
