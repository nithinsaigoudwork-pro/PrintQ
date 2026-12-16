export interface ShopPricing {
  bwSinglePaise: number;
  bwDoublePaise: number;
  colorSinglePaise: number;
  colorDoublePaise: number;
  a3MultiplierBps: number;
  aadhaar2upPaise: number;
  passportGridPaise: number;
}

export interface AuthResponse {
  token: string;
  shopId: string;
  shopName: string;
  slug: string;
  email: string;
}

export interface ShopProfile {
  id: string;
  name: string;
  slug: string;
  ownerEmail: string;
  open: boolean;
  razorpayConfigured: boolean;
  pricing: ShopPricing;
}

export interface PublicShop {
  id: string;
  name: string;
  slug: string;
  open: boolean;
  onlinePaymentEnabled: boolean;
  pricing: ShopPricing;
}

export interface ApiErrorPayload {
  status: number;
  code: string;
  message: string;
  fields?: Record<string, string>;
}

export type PrintMode = 'STANDARD' | 'AADHAAR_ID_2UP' | 'PASSPORT_GRID';
export type ColorMode = 'BW' | 'COLOR';
export type Sided = 'SINGLE' | 'DOUBLE';
export type PaperSize = 'A4' | 'A3' | 'LETTER';
export type Orientation = 'PORTRAIT' | 'LANDSCAPE';

export interface InitUploadResponse {
  objectKey: string;
  uploadUrl: string;
  headers: Record<string, string>;
  fallbackUploadUrl?: string;
}

export interface ConfirmUploadResponse {
  objectKey: string;
  mimeType: string;
  sizeBytes: number;
  totalPages: number;
}

export interface QuoteItemRequest {
  mode: PrintMode;
  copies: number;
  colorMode: ColorMode;
  sided: Sided;
  paperSize: PaperSize;
  orientation: Orientation;
  pageRange: string;
  totalPages: number;
}

export interface QuoteResponse {
  items: { billablePages: number; lineTotalPaise: number }[];
  totalPaise: number;
}

export type OrderStatus =
  | 'AWAITING_PAYMENT'
  | 'RECEIVED'
  | 'PRINTING'
  | 'READY'
  | 'COLLECTED'
  | 'CANCELLED';

export type PaymentMethod = 'RAZORPAY' | 'PAY_AT_COUNTER';
export type PaymentStatus =
  | 'UNPAID'
  | 'PENDING'
  | 'PAID'
  | 'FAILED'
  | 'REFUND_PENDING'
  | 'REFUNDED'
  | 'REFUND_FAILED';

export interface OrderFileItem {
  id: string;
  originalFilename: string;
  mimeType: string;
  sizeBytes: number;
  totalPages: number;
  mode: PrintMode;
  copies: number;
  colorMode: ColorMode;
  sided: Sided;
  paperSize: PaperSize;
  orientation: Orientation;
  pageRange: string;
  billablePages: number;
  lineTotalPaise: number;
  fileAvailable: boolean;
}

export interface PublicOrder {
  id: string;
  shopName: string;
  shopSlug: string;
  tokenNumber: string;
  guestToken: string;
  customerName: string | null;
  status: OrderStatus;
  cancelReason: string | null;
  paymentMethod: PaymentMethod;
  paymentStatus: PaymentStatus;
  totalPaise: number;
  filesDeleted: boolean;
  createdAt: string;
  updatedAt: string;
  files: OrderFileItem[];
}

export interface ShopOrder {
  id: string;
  tokenNumber: string;
  customerName: string | null;
  status: OrderStatus;
  cancelReason: string | null;
  paymentMethod: PaymentMethod;
  paymentStatus: PaymentStatus;
  totalPaise: number;
  filesDeleted: boolean;
  createdAt: string;
  updatedAt: string;
  files: OrderFileItem[];
}

export interface PagedOrders {
  content: ShopOrder[];
  totalPages: number;
  totalElements: number;
  number: number;
  size: number;
}

export interface DailySummary {
  totalOrdersToday: number;
  activeQueueCount: number;
  collectedCount: number;
  cancelledCount: number;
  paidOnlinePaise: number;
  payAtCounterPaise: number;
  totalRevenuePaise: number;
}

export interface RazorpaySettings {
  configured: boolean;
  keyId: string | null;
  testModeOnly: boolean;
}

export interface CreateRazorpayOrderResponse {
  razorpayOrderId: string;
  amountPaise: number;
  currency: string;
  keyId: string;
  shopName: string;
  tokenNumber: string;
}

export interface PeriodCard {
  label: string;
  netRevenuePaise: number;
  grossPaidPaise: number;
  refundedPaise: number;
  onlinePaise: number;
  counterPaise: number;
  orderCount: number;
  previousRevenuePaise: number;
  previousOrderCount: number;
  deltaPercent: number | null;
  comparedDays: number;
}

export interface DailyRevenuePoint {
  date: string;
  label: string;
  netPaise: number;
  onlinePaise: number;
  counterPaise: number;
  refundedPaise: number;
  orderCount: number;
}

export interface SalesOrderRow {
  id: string;
  dateIst: string;
  createdAtIso: string;
  tokenNumber: string;
  customerName: string | null;
  amountPaise: number;
  refundedPaise: number;
  netPaise: number;
  paymentMethod: PaymentMethod;
  status: OrderStatus;
  paymentStatus: PaymentStatus;
}

export interface SalesOverview {
  mode: 'week' | 'month';
  selectedPeriod: string;
  periodLabel: string;
  startDate: string;
  endDate: string;
  today: PeriodCard;
  thisWeek: PeriodCard;
  thisMonth: PeriodCard;
  selectedSummary: PeriodCard;
  dailySeries: DailyRevenuePoint[];
  orders: SalesOrderRow[];
}




