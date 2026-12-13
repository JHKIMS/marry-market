"use server";

import { redirect } from "next/navigation";
import type { OrderPage } from "../../lib/checkout";
import { customerRequest } from "../../lib/customer-api";
import { clearCustomerSession, saveCustomerSession } from "../../lib/customer-session";

export async function signIn(next: string, _previous: string, form: FormData) {
  const token = form.get("token")?.toString().trim() ?? "";
  if (!/^[a-f0-9]{64}$/.test(token)) return "발급받은 고객 토큰을 입력해 주세요.";

  const result = await customerRequest<OrderPage>("/api/orders?size=1", { token });
  if (!result.ok) {
    return result.code === "UNAVAILABLE"
      ? "고객 계정을 확인할 수 없습니다. 잠시 후 다시 시도해 주세요."
      : "유효한 고객 토큰을 입력해 주세요.";
  }

  await saveCustomerSession(token);
  redirect(next === "/reservations" || /^\/products\/[1-9]\d{0,18}$/.test(next) ? next : "/orders");
}

export async function signOut() {
  await clearCustomerSession();
  redirect("/");
}
