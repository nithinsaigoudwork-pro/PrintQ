import type {
  ApiErrorPayload,
  AuthResponse,
  ConfirmUploadResponse,
  CreateRazorpayOrderResponse,
  DailySummary,
  InitUploadResponse,
  OrderStatus,
  PagedOrders,
  PaymentMethod,
  PublicOrder,
  PublicShop,
  QuoteItemRequest,
  QuoteResponse,
  RazorpaySettings,
  SalesOverview,
  ShopOrder,
  ShopPricing,
  ShopProfile,
} from '../types/api';
import { apiUrl } from './config';

const TOKEN_STORAGE_KEY = 'printq_shop_token';

export class ApiError extends Error {
  status: number;
  code: string;
  fields?: Record<string, string>;

  constructor(payload: ApiErrorPayload) {
    super(payload.message || 'Request failed');
    this.status = payload.status;
    this.code = payload.code;
    this.fields = payload.fields;
  }
}

export function getAuthToken(): string | null {
  return localStorage.getItem(TOKEN_STORAGE_KEY);
}

export function setAuthToken(token: string): void {
  localStorage.setItem(TOKEN_STORAGE_KEY, token);
}

export function clearAuthToken(): void {
  localStorage.removeItem(TOKEN_STORAGE_KEY);
}

async function request<T>(path: string, init: RequestInit = {}, auth = false): Promise<T> {
  if (!navigator.onLine) {
    throw new ApiError({
      status: 0,
      code: 'OFFLINE',
      message: 'You appear to be offline. Please check your internet connection.',
    });
  }

  const headers = new Headers(init.headers);
  if (init.body && !headers.has('Content-Type')) {
    headers.set('Content-Type', 'application/json');
  }
  if (auth) {
    const token = getAuthToken();
    if (token) {
      headers.set('Authorization', `Bearer ${token}`);
    }
  }

  const res = await fetch(apiUrl(path), { ...init, headers });
  if (!res.ok) {
    let payload: ApiErrorPayload = {
      status: res.status,
      code: 'HTTP_ERROR',
      message: `Request failed (${res.status})`,
    };
    try {
      const json = await res.json();
      payload = {
        status: res.status,
        code: json.code || payload.code,
        message: json.message || payload.message,
        fields: json.fields,
      };
    } catch {
      // ignore non-JSON error body
    }
    throw new ApiError(payload);
  }

  if (res.status === 204) {
    return undefined as T;
  }
  return (await res.json()) as T;
}

export function formatRupees(paise: number): string {
  return `₹${(paise / 100).toFixed(2).replace(/\.00$/, '')}`;
}

export const api = {
  register(data: { email: string; password: string; shopName: string; slug: string }) {
    return request<AuthResponse>('/api/auth/register', {
      method: 'POST',
      body: JSON.stringify(data),
    });
  },

  login(data: { email: string; password: string }) {
    return request<AuthResponse>('/api/auth/login', {
      method: 'POST',
      body: JSON.stringify(data),
    });
  },

  getOwnShop() {
    return request<ShopProfile>('/api/shop/me', {}, true);
  },

  updateShopStatus(open: boolean) {
    return request<ShopProfile>(
      '/api/shop/status',
      {
        method: 'PATCH',
        body: JSON.stringify({ open }),
      },
      true
    );
  },

  updatePricing(pricing: ShopPricing) {
    return request<ShopPricing>(
      '/api/shop/pricing',
      {
        method: 'PUT',
        body: JSON.stringify(pricing),
      },
      true
    );
  },

  getPublicShop(slug: string) {
    return request<PublicShop>(`/api/public/shops/${encodeURIComponent(slug)}`);
  },

  initUpload(slug: string, file: File) {
    return request<InitUploadResponse>(
      `/api/public/shops/${encodeURIComponent(slug)}/uploads/init`,
      {
        method: 'POST',
        body: JSON.stringify({
          filename: file.name,
          contentType: file.type || 'application/octet-stream',
          sizeBytes: file.size,
        }),
      }
    );
  },

  uploadToPresignedUrl(
    uploadUrl: string,
    file: File,
    headers: Record<string, string>,
    onProgress: (percent: number) => void
  ): Promise<void> {
    return new Promise((resolve, reject) => {
      const xhr = new XMLHttpRequest();
      xhr.open('PUT', apiUrl(uploadUrl), true);
      Object.entries(headers).forEach(([k, v]) => xhr.setRequestHeader(k, v));

      xhr.upload.onprogress = (ev) => {
        if (ev.lengthComputable) {
          onProgress(Math.round((ev.loaded / ev.total) * 100));
        }
      };

      xhr.onload = () => {
        if (xhr.status >= 200 && xhr.status < 300) {
          onProgress(100);
          resolve();
        } else {
          let msg = `Upload failed (${xhr.status})`;
          try {
            const parsed = JSON.parse(xhr.responseText);
            if (parsed?.message) msg = parsed.message;
          } catch {
            // ignore non-JSON body
          }
          reject(new Error(msg));
        }
      };

      xhr.onerror = () => reject(new Error('Network error during file upload'));
      xhr.send(file);
    });
  },

  confirmUpload(slug: string, objectKey: string) {
    return request<ConfirmUploadResponse>(
      `/api/public/shops/${encodeURIComponent(slug)}/uploads/confirm`,
      {
        method: 'POST',
        body: JSON.stringify({ objectKey }),
      }
    );
  },

  getQuote(slug: string, items: QuoteItemRequest[]) {
    return request<QuoteResponse>(`/api/public/shops/${encodeURIComponent(slug)}/quote`, {
      method: 'POST',
      body: JSON.stringify({ items }),
    });
  },

  createOrder(
    slug: string,
    idempotencyKey: string,
    payload: {
      customerName?: string;
      paymentMethod: PaymentMethod;
      files: Array<{
        objectKey: string;
        backObjectKey?: string;
        originalFilename: string;
        mode: string;
        copies: number;
        colorMode: string;
        sided: string;
        paperSize: string;
        orientation: string;
        pageRange: string;
      }>;
    }
  ) {
    return request<PublicOrder>(`/api/public/shops/${encodeURIComponent(slug)}/orders`, {
      method: 'POST',
      headers: { 'Idempotency-Key': idempotencyKey },
      body: JSON.stringify(payload),
    });
  },

  getPublicOrder(guestToken: string) {
    return request<PublicOrder>(`/api/public/orders/${encodeURIComponent(guestToken)}`);
  },

  async listShopOrders(page = 0, size = 20, status?: OrderStatus): Promise<PagedOrders> {
    const params = new URLSearchParams({ page: String(page), size: String(size) });
    if (status) params.set('status', status);
    const raw = await request<
      PagedOrders & {
        page?: { totalPages?: number; totalElements?: number; number?: number; size?: number };
      }
    >(`/api/shop/orders?${params.toString()}`, {}, true);
    const meta = raw.page ?? raw;
    return {
      content: raw.content ?? [],
      totalPages: meta.totalPages ?? 0,
      totalElements: meta.totalElements ?? 0,
      number: meta.number ?? 0,
      size: meta.size ?? size,
    };
  },

  getDailySummary() {
    return request<DailySummary>('/api/shop/orders/summary', {}, true);
  },

  updateOrderStatus(orderId: string, status: OrderStatus) {
    return request<ShopOrder>(
      `/api/shop/orders/${encodeURIComponent(orderId)}/status`,
      {
        method: 'PATCH',
        body: JSON.stringify({ status }),
      },
      true
    );
  },

  cancelOrder(orderId: string, reason: string) {
    return request<ShopOrder>(
      `/api/shop/orders/${encodeURIComponent(orderId)}/cancel`,
      {
        method: 'POST',
        body: JSON.stringify({ reason }),
      },
      true
    );
  },

  getPrintFileUrl(orderId: string, fileId: string) {
    return request<{ url: string }>(
      `/api/shop/orders/${encodeURIComponent(orderId)}/files/${encodeURIComponent(fileId)}/url`,
      {},
      true
    );
  },

  async getPrintFileBlob(orderId: string, fileId: string): Promise<Blob> {
    const token = getAuthToken();
    const res = await fetch(
      apiUrl(`/api/shop/orders/${encodeURIComponent(orderId)}/files/${encodeURIComponent(fileId)}/content`),
      {
        headers: token ? { Authorization: `Bearer ${token}` } : {},
      }
    );
    if (!res.ok) {
      throw new ApiError({
        status: res.status,
        code: res.status === 410 ? 'FILE_DELETED' : res.status === 401 ? 'UNAUTHORIZED' : 'HTTP_ERROR',
        message:
          res.status === 410
            ? 'File has already been deleted or expired.'
            : res.status === 401
              ? 'Session expired. Please sign in again.'
              : `Failed to load file (${res.status})`,
      });
    }
    return res.blob();
  },

  getRazorpaySettings() {
    return request<RazorpaySettings>('/api/shop/razorpay', {}, true);
  },

  updateRazorpaySettings(data: { keyId: string; keySecret: string; webhookSecret: string }) {
    return request<RazorpaySettings>(
      '/api/shop/razorpay',
      {
        method: 'PUT',
        body: JSON.stringify(data),
      },
      true
    );
  },

  createRazorpayOrder(guestToken: string) {
    return request<CreateRazorpayOrderResponse>(
      `/api/public/orders/${encodeURIComponent(guestToken)}/razorpay/create-order`,
      { method: 'POST' }
    );
  },

  verifyRazorpayPayment(
    guestToken: string,
    payload: { razorpayOrderId: string; razorpayPaymentId: string; razorpaySignature: string }
  ) {
    return request<PublicOrder>(
      `/api/public/orders/${encodeURIComponent(guestToken)}/razorpay/verify`,
      {
        method: 'POST',
        body: JSON.stringify(payload),
      }
    );
  },

  markPaymentFailed(guestToken: string, razorpayOrderId: string, reason: string) {
    return request<PublicOrder>(
      `/api/public/orders/${encodeURIComponent(guestToken)}/razorpay/mark-failed`,
      {
        method: 'POST',
        body: JSON.stringify({ razorpayOrderId, reason }),
      }
    );
  },

  switchToPayAtCounter(guestToken: string) {
    return request<PublicOrder>(
      `/api/public/orders/${encodeURIComponent(guestToken)}/pay-at-counter`,
      { method: 'POST' }
    );
  },

  markOrderPaid(orderId: string) {
    return request<ShopOrder>(
      `/api/shop/orders/${encodeURIComponent(orderId)}/mark-paid`,
      { method: 'POST' },
      true
    );
  },

  getSalesOverview(mode: 'week' | 'month', period?: string) {
    const params = new URLSearchParams({ mode });
    if (period) params.set('period', period);
    return request<SalesOverview>(`/api/shop/sales/overview?${params.toString()}`, {}, true);
  },

  async downloadSalesCsv(mode: 'week' | 'month', period?: string) {
    if (!navigator.onLine) {
      throw new ApiError({
        status: 0,
        code: 'OFFLINE',
        message: 'You appear to be offline.',
      });
    }
    const params = new URLSearchParams({ mode });
    if (period) params.set('period', period);
    const token = getAuthToken();
    const res = await fetch(apiUrl(`/api/shop/sales/export?${params.toString()}`), {
      headers: token ? { Authorization: `Bearer ${token}` } : {},
    });
    if (!res.ok) {
      throw new ApiError({
        status: res.status,
        code: 'CSV_EXPORT_FAILED',
        message: `Failed to export CSV (${res.status})`,
      });
    }
    const blob = await res.blob();
    const cd = res.headers.get('Content-Disposition') || '';
    const match = /filename="([^"]+)"/.exec(cd);
    const filename = match?.[1] || `printq-sales-${mode}.csv`;
    const url = URL.createObjectURL(blob);
    const a = document.createElement('a');
    a.href = url;
    a.download = filename;
    document.body.appendChild(a);
    a.click();
    a.remove();
    URL.revokeObjectURL(url);
  },
};
