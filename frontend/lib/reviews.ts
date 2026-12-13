import { catalogRequest } from "./catalog";

export type Review = {
  id: string;
  rating: number;
  content: string;
  createdAt: string;
  updatedAt: string;
};

export type ReviewPage = {
  summary: { reviewCount: number; averageRating: number | null };
  items: Review[];
  hasNext: boolean;
};

export type MyReview = { eligible: boolean; review: Review | null };

export async function getReviews(id: string, page: number) {
  try {
    return await catalogRequest<ReviewPage>(`/api/products/${id}/reviews?page=${page}&size=10`);
  } catch {
    return null;
  }
}
