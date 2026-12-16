import { useCallback, useEffect, useState } from 'react';
import { Link, useParams } from 'react-router-dom';
import {
  AlertCircle,
  CheckCircle2,
  Clock,
  Loader2,
  RefreshCw,
  ShieldCheck,
  XCircle,
} from 'lucide-react';
import { api, formatRupees } from '../lib/api';
import { apiUrl } from '../lib/config';
import { openRazorpayCheckout } from '../lib/razorpayCheckout';
import type { OrderStatus, PublicOrder } from '../types/api';
import { OfflineBanner } from '../components/OfflineBanner';

const STEPS: { status: OrderStatus; label: string }[] = [
  { status: 'RECEIVED', label: 'Received' },
  { status: 'PRINTING', label: 'Printing' },
  { status: 'READY', label: 'Ready' },
  { status: 'COLLECTED', label: 'Collected' },
];

export default function OrderTrackingPage() {
  const { guestToken } = useParams<{ guestToken: string }>();
  const [order, setOrder] = useState<PublicOrder | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [actionLoading, setActionLoading] = useState(false);
  const [actionError, setActionError] = useState<string | null>(null);

  const loadOrder = useCallback(async () => {
    if (!guestToken) return;
    setLoading(true);
    setError(null);
    try {
      const data = await api.getPublicOrder(guestToken);
      setOrder(data);
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Unable to load order');
    } finally {
      setLoading(false);
    }
  }, [guestToken]);

  useEffect(() => {
    loadOrder();
  }, [loadOrder]);

  useEffect(() => {
    if (!guestToken) return;
    const es = new EventSource(apiUrl(`/api/public/orders/${encodeURIComponent(guestToken)}/events`));
    es.addEventListener('order-updated', (ev) => {
      try {
        const updated = JSON.parse((ev as MessageEvent).data) as PublicOrder;
        setOrder(updated);
      } catch {
        // ignore malformed event
      }
    });
    return () => es.close();
  }, [guestToken]);

  const currentIdx = order ? STEPS.findIndex((s) => s.status === order.status) : -1;

  async function handleRetryRazorpay() {
    if (!guestToken || actionLoading) return;
    setActionLoading(true);
    setActionError(null);
    try {
      const rpOrder = await api.createRazorpayOrder(guestToken);
      await openRazorpayCheckout(rpOrder, {
        onSuccess: async (res) => {
          try {
            const updated = await api.verifyRazorpayPayment(guestToken, {
              razorpayOrderId: res.razorpay_order_id,
              razorpayPaymentId: res.razorpay_payment_id,
              razorpaySignature: res.razorpay_signature,
            });
            setOrder(updated);
          } catch (err) {
            setActionError(err instanceof Error ? err.message : 'Verification failed');
          } finally {
            setActionLoading(false);
          }
        },
        onFailure: async (reason) => {
          try {
            const updated = await api.markPaymentFailed(guestToken, rpOrder.razorpayOrderId, reason);
            setOrder(updated);
          } catch {
            // ignore
          }
          setActionError(reason);
          setActionLoading(false);
        },
      });
    } catch (err) {
      setActionError(err instanceof Error ? err.message : 'Unable to start payment');
      setActionLoading(false);
    }
  }

  async function handleSwitchToCounter() {
    if (!guestToken || actionLoading) return;
    setActionLoading(true);
    setActionError(null);
    try {
      const updated = await api.switchToPayAtCounter(guestToken);
      setOrder(updated);
    } catch (err) {
      setActionError(err instanceof Error ? err.message : 'Unable to switch payment method');
    } finally {
      setActionLoading(false);
    }
  }

  return (
    <div className="min-h-screen bg-[#FAF9F6] text-[#111312] flex flex-col font-sans">
      <OfflineBanner />
      <header className="sticky top-0 z-30 border-b border-[#111312]/10 bg-[#FAF9F6]/90 backdrop-blur-md">
        <div className="max-w-xl mx-auto px-4 py-3.5 flex items-center justify-between">
          <Link to="/" className="font-display text-2xl uppercase tracking-wider text-[#111312]">
            PRINTQ
          </Link>
          {order && (
            <Link
              to={`/s/${order.shopSlug}`}
              className="rounded-full bg-[#B8F227] px-4 py-1.5 text-xs font-bold text-[#111312] hover:bg-[#A6E01A] transition"
            >
              Send Another File
            </Link>
          )}
        </div>
      </header>

      <main className="flex-1 max-w-xl w-full mx-auto px-4 py-6 space-y-5">
        {loading && (
          <div className="bg-white rounded-3xl border border-[#111312]/10 p-10 flex flex-col items-center gap-3">
            <Loader2 className="w-7 h-7 animate-spin text-[#143A26]" />
            <p className="text-sm text-[#111312]/60">Loading your print token...</p>
          </div>
        )}

        {!loading && error && (
          <div className="bg-white rounded-3xl border border-[#111312]/10 p-8 text-center space-y-4">
            <AlertCircle className="w-9 h-9 text-red-500 mx-auto" />
            <p className="text-sm text-red-600">{error}</p>
            <button
              onClick={loadOrder}
              className="inline-flex items-center gap-2 rounded-full bg-[#B8F227] px-5 py-2.5 text-sm font-bold text-[#111312]"
            >
              <RefreshCw className="w-4 h-4" />
              Retry
            </button>
          </div>
        )}

        {!loading && order && (
          <>
            <div className="rounded-3xl bg-gradient-to-br from-[#FDE2F3] via-[#F4E3FC] to-[#E6DCFF] border border-[#111312]/10 p-7 text-center space-y-2">
              <p className="text-xs font-bold uppercase tracking-wider text-[#143A26]">
                {order.shopName}
              </p>
              <p className="font-display text-5xl sm:text-6xl tracking-wide text-[#111312]">
                {order.tokenNumber}
              </p>
              <p className="text-xs text-[#111312]/70">
                Show this token at the counter • Total {formatRupees(order.totalPaise)} (
                {order.paymentMethod === 'PAY_AT_COUNTER' ? 'Pay at Counter' : order.paymentStatus})
              </p>
            </div>

            {order.status === 'CANCELLED' ? (
              <div className="bg-red-50 border border-red-200 rounded-3xl p-5 flex items-start gap-3">
                <XCircle className="w-6 h-6 text-red-600 shrink-0 mt-0.5" />
                <div>
                  <h2 className="font-bold text-red-900">Order Cancelled</h2>
                  <p className="text-sm text-red-700 mt-1">
                    {order.cancelReason || 'Cancelled by the print shop.'}
                  </p>
                  {order.paymentMethod === 'RAZORPAY' && (
                    <p className="text-xs font-medium text-red-800 mt-2">
                      Refund status: {order.paymentStatus}
                    </p>
                  )}
                </div>
              </div>
            ) : order.status === 'AWAITING_PAYMENT' ? (
              <div className="bg-amber-50 border border-amber-200 rounded-3xl p-5 space-y-4">
                <div className="flex items-start gap-3">
                  <Clock className="w-6 h-6 text-amber-600 shrink-0 mt-0.5" />
                  <div>
                    <h2 className="font-bold text-amber-900">
                      {order.paymentStatus === 'FAILED'
                        ? 'Payment Failed or Cancelled'
                        : 'Awaiting Payment'}
                    </h2>
                    <p className="text-sm text-amber-700 mt-1">
                      Complete your payment so the shop can start printing your files, or switch to Pay at Counter.
                    </p>
                  </div>
                </div>
                {actionError && <p className="text-xs text-red-600">{actionError}</p>}
                <div className="flex flex-wrap gap-2">
                  <button
                    type="button"
                    disabled={actionLoading}
                    onClick={handleRetryRazorpay}
                    className="rounded-full bg-[#B8F227] px-5 py-2.5 text-xs font-bold text-[#111312] hover:bg-[#A6E01A] disabled:opacity-60"
                  >
                    {actionLoading ? 'Opening...' : 'Pay Now (Razorpay Test)'}
                  </button>
                  <button
                    type="button"
                    disabled={actionLoading}
                    onClick={handleSwitchToCounter}
                    className="rounded-full border border-amber-300 bg-white px-5 py-2.5 text-xs font-bold text-amber-900 hover:bg-amber-100 disabled:opacity-60"
                  >
                    Pay at Counter Instead
                  </button>
                </div>
              </div>
            ) : (
              <div className="bg-white rounded-3xl border border-[#111312]/10 p-6 space-y-4">
                <h2 className="font-display text-lg uppercase tracking-wide text-[#111312]">
                  Live Print Status
                </h2>
                <div className="grid grid-cols-4 gap-2">
                  {STEPS.map((step, idx) => {
                    const done = currentIdx >= idx;
                    const active = currentIdx === idx;
                    return (
                      <div
                        key={step.status}
                        data-step-active={active ? 'true' : 'false'}
                        className={`rounded-2xl p-3 text-center border transition ${
                          active
                            ? 'border-[#143A26] bg-[#143A26] text-[#B8F227]'
                            : done
                            ? 'border-emerald-200 bg-emerald-50 text-[#143A26]'
                            : 'border-[#111312]/10 bg-[#FAF9F6] text-[#111312]/40'
                        }`}
                      >
                        <CheckCircle2 className="w-5 h-5 mx-auto mb-1" />
                        <p className="text-xs font-bold">{step.label}</p>
                      </div>
                    );
                  })}
                </div>
              </div>
            )}

            <div className="bg-white rounded-3xl border border-[#111312]/10 p-6 space-y-3">
              <div className="flex items-center justify-between">
                <h2 className="font-display text-lg uppercase tracking-wide text-[#111312]">
                  Files ({order.files.length})
                </h2>
                {order.filesDeleted && (
                  <span className="inline-flex items-center gap-1 text-[11px] font-semibold text-[#143A26] bg-emerald-50 px-3 py-1 rounded-full">
                    <ShieldCheck className="w-3.5 h-3.5" />
                    Files deleted for privacy
                  </span>
                )}
              </div>
              <ul className="divide-y divide-[#111312]/10 text-xs">
                {order.files.map((f) => (
                  <li key={f.id} className="py-3 flex items-center justify-between gap-2">
                    <div className="min-w-0">
                      <p className="font-semibold text-[#111312] truncate">{f.originalFilename}</p>
                      <p className="text-[#111312]/60">
                        {f.mode} • {f.copies}x • {f.colorMode} • {f.sided} • {f.paperSize} (
                        {f.pageRange})
                      </p>
                    </div>
                    <span className="font-bold text-[#111312] shrink-0">
                      {formatRupees(f.lineTotalPaise)}
                    </span>
                  </li>
                ))}
              </ul>
            </div>
          </>
        )}
      </main>
    </div>
  );
}
