import type { Slot } from "./checkout";

export type Category = { id: number; slug: string; name: string };

export type Product = {
  id: number;
  name: string;
  type: "SHIPPING" | "RESERVATION";
  basePrice: number;
  category: Category;
};

type ProductPage = {
  items: Product[];
  page: number;
  size: number;
  hasNext: boolean;
};

type ProductDetail = Product & {
  description: string;
  options: { id: number; name: string; priceDelta: number }[];
  shipping: { remainingQuantity: number } | null;
  reservation: { durationMinutes: number } | null;
};

export async function catalogRequest<T>(path: string): Promise<T | null> {
  const origin = process.env.BACKEND_URL || "http://localhost:8080";
  const response = await fetch(new URL(path, origin), {
    cache: "no-store",
    signal: AbortSignal.timeout(5000),
  });

  if (response.status === 404) return null;
  if (!response.ok) throw new Error(`Catalog request failed (${response.status})`);
  return response.json() as Promise<T>;
}

export function listProducts(query: URLSearchParams) {
  return catalogRequest<ProductPage>(`/api/products?${query}`);
}

export function listCategories() {
  return catalogRequest<Category[]>("/api/categories");
}

export function getProduct(id: string) {
  return catalogRequest<ProductDetail>(`/api/products/${id}`);
}

export function listSlots(productId: number, from: string, to: string) {
  const query = new URLSearchParams({ from, to });
  return catalogRequest<Slot[]>(`/api/products/${productId}/slots?${query}`);
}

export const productTypeLabel = {
  SHIPPING: "배송 상품",
  RESERVATION: "예약 상품",
};

const won = new Intl.NumberFormat("ko-KR");
export function formatWon(amount: number) {
  return `${won.format(amount)}원`;
}
