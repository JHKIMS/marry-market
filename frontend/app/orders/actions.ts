"use server";

import type { Order, Quote, Selection } from "../../lib/checkout";
import { customerRequest } from "../../lib/customer-api";

export async function requestQuote(selection: Selection, scope: string) {
  return customerRequest<Quote>("/api/quotes", { body: selection, scope });
}

export async function placeOrder(selection: Selection, confirmedTotal: number, key: string, scope: string) {
  return customerRequest<Order>("/api/orders", {
    body: { ...selection, confirmedTotal },
    key,
    scope,
  });
}
