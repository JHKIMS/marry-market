"use server";

import { revalidatePath } from "next/cache";
import { redirect } from "next/navigation";
import { customerRequest } from "../../lib/customer-api";
import { clearCustomerSession, saveCustomerSession } from "../../lib/customer-session";

const unavailable = "고객 계정을 확인할 수 없습니다. 잠시 후 다시 시도해 주세요.";
const uuid = /^[a-f0-9]{8}(?:-[a-f0-9]{4}){3}-[a-f0-9]{12}$/;

async function authenticate(path: string, body: object, registered: boolean) {
  try {
    const response = await fetch(new URL(path, process.env.BACKEND_URL || "http://localhost:8080"), {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify(body),
      cache: "no-store",
      redirect: "error",
      signal: AbortSignal.timeout(5000),
    });
    const result = await response.json();
    if (!response.ok) return accountError(result.code);
    if (typeof result.token !== "string" || !/^[a-f0-9]{64}$/.test(result.token)) return unavailable;
    if (registered && (typeof result.customerId !== "string" || !uuid.test(result.customerId))) return unavailable;
    await saveCustomerSession(result.token, registered ? result.customerId : undefined);
    return "";
  } catch {
    return unavailable;
  }
}

function accountError(code: string): string {
  switch (code) {
    case "INVALID_CREDENTIALS": return "아이디 또는 비밀번호가 올바르지 않습니다.";
    case "INCORRECT_PASSWORD": return "현재 비밀번호가 올바르지 않습니다.";
    case "INVALID_PASSWORD": return "비밀번호는 8자 이상, UTF-8 기준 72바이트 이하여야 합니다.";
    case "USERNAME_TAKEN": return "이미 사용 중인 아이디입니다.";
    case "INVALID_REQUEST": return "입력 내용을 확인해 주세요.";
    case "CUSTOMER_ACCOUNT_NOT_FOUND": return "가입한 고객 계정에서 이용할 수 있습니다.";
    default: return unavailable;
  }
}

function textField(form: FormData, name: string): string {
  const value = form.get(name);
  return typeof value === "string" ? value : "";
}

function destination(next: string, fallback: string): string {
  return next === "/orders" || next === "/reservations" || next === "/customer/account"
    || /^\/products\/[1-9]\d{0,18}$/.test(next) ? next : fallback;
}

export async function signIn(next: string, _previous: string, form: FormData) {
  const username = textField(form, "username").trim().toLowerCase();
  const password = textField(form, "password");
  if (!username || !password || username.length > 32 || password.length > 72) {
    return "아이디와 비밀번호를 확인해 주세요.";
  }
  const testCustomer = username === "customer01" || username === "customer02";
  const error = await authenticate(
    testCustomer ? "/api/test-customer/login" : "/api/customers/sessions",
    { username, password },
    !testCustomer,
  );
  if (error) return error;
  redirect(destination(next, "/orders"));
}

export async function register(next: string, _previous: string, form: FormData) {
  const username = textField(form, "username").trim().toLowerCase();
  const displayName = textField(form, "displayName").trim();
  const password = textField(form, "password");
  if (!/^[a-z0-9_]{4,32}$/.test(username)) return "아이디는 영문, 숫자, 밑줄을 사용해 4~32자로 입력해 주세요.";
  if (!displayName || displayName.length > 50) return "표시 이름을 1~50자로 입력해 주세요.";
  if (password !== textField(form, "confirmPassword")) return "비밀번호가 일치하지 않습니다.";
  const error = await authenticate("/api/customers", { username, displayName, password }, true);
  if (error) return error;
  redirect(destination(next, "/customer/account"));
}

type AccountFormState = { error?: string; message?: string };

export async function updateProfile(_previous: AccountFormState, form: FormData): Promise<AccountFormState> {
  const displayName = textField(form, "displayName").trim();
  if (!displayName || displayName.length > 50) return { error: "표시 이름을 1~50자로 입력해 주세요." };
  const result = await customerRequest("/api/customers/me", { method: "PUT", body: { displayName } });
  if (!result.ok) return { error: accountError(result.code) };
  revalidatePath("/customer/account");
  return { message: "표시 이름을 저장했습니다." };
}

export async function updatePassword(_previous: AccountFormState, form: FormData): Promise<AccountFormState> {
  const currentPassword = textField(form, "currentPassword");
  const newPassword = textField(form, "newPassword");
  if (newPassword !== textField(form, "confirmPassword")) return { error: "새 비밀번호가 일치하지 않습니다." };
  const result = await customerRequest("/api/customers/me/password", {
    method: "PUT",
    body: { currentPassword, newPassword },
  });
  if (!result.ok) return { error: accountError(result.code) };
  await clearCustomerSession();
  redirect("/customer?next=/customer/account&notice=password");
}

export async function withdraw(_previous: AccountFormState, form: FormData): Promise<AccountFormState> {
  if (form.get("confirmWithdrawal") !== "on") return { error: "탈퇴 내용을 확인해 주세요." };
  const result = await customerRequest("/api/customers/me", {
    method: "DELETE",
    body: { password: textField(form, "password") },
  });
  if (!result.ok) return { error: accountError(result.code) };
  await clearCustomerSession();
  redirect("/customer?notice=withdrawn");
}

export async function signOut() {
  await customerRequest("/api/customers/sessions/current", { method: "DELETE" });
  await clearCustomerSession();
  redirect("/");
}
