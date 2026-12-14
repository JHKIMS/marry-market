import type { Quote } from "./checkout";
import { getCustomerSession } from "./customer-session";

type BusinessError = { code?: string; details?: { latestQuote?: Quote } };

export type CustomerResult<T> =
  | { ok: true; data: T }
  | { ok: false; code: string; latestQuote?: Quote };

type CustomerPath = "/api/quotes" | "/api/orders" | `/api/orders?${string}`
  | `/api/products/${string}/reviews` | `/api/products/${string}/reviews/mine` | `/api/reviews/${string}`
  | "/api/reservations" | `/api/reservations?${string}` | `/api/reservations/${string}/cancel`
  | "/api/customers/me" | "/api/customers/me/password" | "/api/customers/sessions/current";

export async function customerRequest<T>(
  path: CustomerPath,
  options: { method?: "POST" | "PUT" | "DELETE"; body?: object; key?: string; scope?: string } = {},
): Promise<CustomerResult<T>> {
  const session = await getCustomerSession();
  const token = session?.token;
  if (!token || (options.scope !== undefined && options.scope !== session?.scope)) return { ok: false, code: "UNAUTHENTICATED" };

  try {
    const response = await fetch(new URL(path, process.env.BACKEND_URL || "http://localhost:8080"), {
      method: options.method ?? (options.body ? "POST" : "GET"),
      headers: {
        Authorization: `Bearer ${token}`,
        ...(options.body && { "Content-Type": "application/json" }),
        ...(options.key && { "Idempotency-Key": options.key }),
      },
      body: options.body && JSON.stringify(options.body),
      cache: "no-store",
      redirect: "error",
      signal: AbortSignal.timeout(5000),
    });

    if (response.status === 204) return { ok: true, data: undefined as T };
    if (response.ok) return { ok: true, data: (await response.json()) as T };
    if (response.status >= 500) return { ok: false, code: "UNAVAILABLE" };
    const error = (await response.json()) as BusinessError;
    return { ok: false, code: error.code ?? "UNAVAILABLE", latestQuote: error.details?.latestQuote };
  } catch {
    return { ok: false, code: "UNAVAILABLE" };
  }
}
