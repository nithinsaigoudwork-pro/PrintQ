import type { CreateRazorpayOrderResponse } from '../types/api';

declare global {
  interface Window {
    Razorpay?: new (options: Record<string, unknown>) => {
      open: () => void;
      on: (event: string, cb: (resp: { error?: { description?: string } }) => void) => void;
    };
  }
}

let scriptPromise: Promise<void> | null = null;

export function loadRazorpayScript(): Promise<void> {
  if (window.Razorpay) return Promise.resolve();
  if (scriptPromise) return scriptPromise;

  scriptPromise = new Promise((resolve, reject) => {
    const script = document.createElement('script');
    script.src = 'https://checkout.razorpay.com/v1/checkout.js';
    script.async = true;
    script.onload = () => resolve();
    script.onerror = () => {
      scriptPromise = null;
      reject(new Error('Failed to load Razorpay Checkout script'));
    };
    document.body.appendChild(script);
  });
  return scriptPromise;
}

export async function openRazorpayCheckout(
  orderData: CreateRazorpayOrderResponse,
  callbacks: {
    onSuccess: (res: {
      razorpay_order_id: string;
      razorpay_payment_id: string;
      razorpay_signature: string;
    }) => void;
    onFailure: (reason: string) => void;
  }
): Promise<void> {
  await loadRazorpayScript();
  if (!window.Razorpay) {
    throw new Error('Razorpay Checkout unavailable');
  }

  let settled = false;
  const rzp = new window.Razorpay({
    key: orderData.keyId,
    amount: orderData.amountPaise,
    currency: orderData.currency,
    name: orderData.shopName,
    description: `PrintQ Order ${orderData.tokenNumber}`,
    order_id: orderData.razorpayOrderId,
    handler: (response: {
      razorpay_order_id: string;
      razorpay_payment_id: string;
      razorpay_signature: string;
    }) => {
      settled = true;
      callbacks.onSuccess(response);
    },
    modal: {
      ondismiss: () => {
        if (!settled) {
          callbacks.onFailure('Payment cancelled by customer');
        }
      },
    },
  });

  rzp.on('payment.failed', (resp) => {
    settled = true;
    callbacks.onFailure(resp.error?.description || 'Payment failed');
  });

  rzp.open();
}
