import { createHash } from "node:crypto";
import { cookies } from "next/headers";

const cookieName = "marry_customer";

export async function getCustomerSession() {
  const value = (await cookies()).get(cookieName)?.value ?? "";
  const match = /^([a-f0-9]{64})(?:\.([a-f0-9]{64}))?$/.exec(value);
  if (!match) return null;
  const [, token, customerScope] = match;
  const scope = customerScope ?? retryScope(token);
  return { token, scope };
}

export async function saveCustomerSession(token: string, customerId?: string) {
  const value = customerId ? `${token}.${retryScope(customerId)}` : token;
  (await cookies()).set(cookieName, value, {
    httpOnly: true,
    secure: process.env.NODE_ENV === "production",
    sameSite: "lax",
    path: "/",
  });
}

function retryScope(value: string) {
  return createHash("sha256").update(`marry-order-retry:${value}`).digest("hex");
}

export async function clearCustomerSession() {
  (await cookies()).delete(cookieName);
}
