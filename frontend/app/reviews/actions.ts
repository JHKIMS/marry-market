"use server";

import { revalidatePath } from "next/cache";
import { customerRequest } from "../../lib/customer-api";

const messages: Record<string, string> = {
  UNAUTHENTICATED: "다시 로그인해 주세요.",
  FORBIDDEN: "이 리뷰를 변경할 수 없습니다.",
  REVIEW_NOT_ELIGIBLE: "리뷰를 작성할 수 있는 구매 이력이 없습니다.",
  REVIEW_ALREADY_EXISTS: "이미 작성한 리뷰가 있습니다. 페이지를 새로고침해 확인해 주세요.",
  INVALID_REQUEST: "별점과 리뷰 내용을 확인해 주세요.",
  NOT_FOUND: "리뷰를 찾을 수 없습니다. 페이지를 새로고침해 주세요.",
};

export async function changeReview(productId: string, reviewId: string | null, scope: string, _previous: string, form: FormData) {
  if (!/^[1-9]\d{0,18}$/.test(productId) ||
      (reviewId && !/^[a-f\d]{8}(?:-[a-f\d]{4}){3}-[a-f\d]{12}$/i.test(reviewId))) {
    return messages.INVALID_REQUEST;
  }
  const remove = form.get("intent") === "delete";
  const rating = Number(form.get("rating"));
  const content = String(form.get("content") ?? "").trim();
  if (remove && !reviewId) return messages.INVALID_REQUEST;
  if (!remove && (!Number.isInteger(rating) || rating < 1 || rating > 5 || !content || content.length > 2000)) {
    return messages.INVALID_REQUEST;
  }

  const path = reviewId ? `/api/reviews/${reviewId}` as const : `/api/products/${productId}/reviews` as const;
  const method = remove ? "DELETE" : reviewId ? "PUT" : "POST";
  const result = await customerRequest(path, { method, scope, body: remove ? undefined : { rating, content } });
  if (!result.ok) return messages[result.code] ?? "리뷰 변경 결과를 확인하지 못했습니다. 다시 확인해 주세요.";
  revalidatePath(`/products/${productId}`);
  return "";
}
