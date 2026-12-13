import { createHash } from "node:crypto";
import { cookies } from "next/headers";

const cookieName = "marry_customer";

export async function getCustomerSession() {
  const token = (await cookies()).get(cookieName)?.value;
  if (!token || !/^[a-f0-9]{64}$/.test(token)) return null;
  const scope = createHash("sha256").update(`marry-order-retry:${token}`).digest("hex");
  return { token, scope };
}

export async function saveCustomerSession(token: string) {
  (await cookies()).set(cookieName, token, {
    httpOnly: true,
    secure: process.env.NODE_ENV === "production",
    sameSite: "lax",
    path: "/",
  });
}

export async function clearCustomerSession() {
  (await cookies()).delete(cookieName);
}
