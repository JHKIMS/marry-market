export type Selection = {
  productId: number;
  optionIds: number[];
  quantity: number;
};

export type Quote = {
  productId: number;
  productName: string;
  options: { id: number; name: string; unitPriceDelta: number }[];
  quantity: number;
  unitPrice: number;
  subtotal: number;
  shippingFee: number;
  total: number;
};

export type Order = {
  id: string;
  createdAt: string;
  priceSnapshot: Quote;
};

export type OrderPage = {
  items: Order[];
  page: number;
  size: number;
  hasNext: boolean;
};

export type OrderAttempt = {
  key: string;
  selection: Selection;
  quote: Quote;
};

export type Slot = {
  id: number;
  startsAt: string;
  endsAt: string;
  remainingQuantity: number;
  available: boolean;
};

export type Reservation = Order & Pick<Slot, "startsAt" | "endsAt"> & {
  slotId: number;
  status: "CONFIRMED" | "CANCELLED";
  cancelledAt: string | null;
};

export type ReservationPage = Omit<OrderPage, "items"> & { items: Reservation[] };

export const bookingDate = new Intl.DateTimeFormat("ko-KR", {
  dateStyle: "medium",
  timeStyle: "short",
  timeZone: "Asia/Seoul",
});

export function bookingTime(window: Pick<Slot, "startsAt" | "endsAt">) {
  return bookingDate.formatRange(new Date(window.startsAt), new Date(window.endsAt));
}
