"use server";

import { revalidatePath } from "next/cache";
import { listSlots } from "../../lib/catalog";
import type { Reservation, Selection } from "../../lib/checkout";
import { customerRequest } from "../../lib/customer-api";

export async function findSlots(productId: number, day: string) {
  if (!Number.isSafeInteger(productId) || productId < 1 || !/^\d{4}-\d{2}-\d{2}$/.test(day)) return null;

  const date = new Date(day + "T00:00:00Z");
  if (!Number.isFinite(date.getTime()) || date.toISOString().slice(0, 10) !== day || day < "0001-01-01" || day >= "9999-12-31") {
    return null;
  }
  date.setUTCDate(date.getUTCDate() + 1);
  try {
    return await listSlots(productId, day, date.toISOString().slice(0, 10));
  } catch {
    return null;
  }
}

export async function placeReservation(selection: Selection, slotId: number, confirmedTotal: number, key: string, scope: string) {
  return customerRequest<Reservation>("/api/reservations", {
    body: { ...selection, slotId, confirmedTotal },
    key,
    scope,
  });
}

export async function cancelReservation(id: string, scope: string) {
  if (!/^[a-f\d]{8}(?:-[a-f\d]{4}){3}-[a-f\d]{12}$/i.test(id)) {
    return { ok: false, code: "INVALID_REQUEST" } as const;
  }
  const result = await customerRequest<Reservation>(`/api/reservations/${id}/cancel`, { method: "POST", scope });
  if (result.ok) revalidatePath("/reservations");
  return result;
}
