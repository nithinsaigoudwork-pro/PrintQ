import { FormEvent, useCallback, useEffect, useRef, useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import QRCode from 'qrcode';
import {
  ArrowRight,
  Banknote,
  Check,
  CheckCircle2,
  Copy,
  CreditCard,
  Download,
  ExternalLink,
  FileText,
  Loader2,
  LogOut,
  Play,
  Printer,
  QrCode,
  RefreshCw,
  ShieldCheck,
  Sparkles,
  Volume2,
  VolumeX,
  XCircle,
} from 'lucide-react';
import { api, ApiError, clearAuthToken, formatRupees, getAuthToken } from '../lib/api';
import { apiUrl, getPublicBaseUrl } from '../lib/config';
import { PrintError, printOrderFile } from '../lib/printFile';
import type {
  DailySummary,
  OrderFileItem,
  OrderStatus,
  PagedOrders,
  ShopOrder,
  ShopPricing,
  ShopProfile,
} from '../types/api';
import { OfflineBanner } from '../components/OfflineBanner';
import { SalesPanel } from '../components/SalesPanel';

function playNewOrderChime() {
  try {
    const AudioCtx =
      window.AudioContext ||
      (window as unknown as { webkitAudioContext: typeof AudioContext }).webkitAudioContext;
    if (!AudioCtx) return;
    const ctx = new AudioCtx();
    const now = ctx.currentTime;
    [587.33, 880].forEach((freq, idx) => {
      const osc = ctx.createOscillator();
      const gain = ctx.createGain();
      osc.type = 'sine';
      osc.frequency.value = freq;
      gain.gain.setValueAtTime(0.15, now + idx * 0.14);
      gain.gain.exponentialRampToValueAtTime(0.001, now + idx * 0.14 + 0.25);
      osc.connect(gain);
      gain.connect(ctx.destination);
      osc.start(now + idx * 0.14);
      osc.stop(now + idx * 0.14 + 0.26);
    });
  } catch {
    // ignore audio autoplay restrictions
  }
}

export default function DashboardPage({
  initialTab = 'queue',
}: {
  initialTab?: 'queue' | 'sales' | 'settings';
} = {}) {
  const navigate = useNavigate();
  const [tab, setTab] = useState<'queue' | 'sales' | 'settings'>(initialTab);

  useEffect(() => {
    setTab(initialTab);
  }, [initialTab]);
  const [shop, setShop] = useState<ShopProfile | null>(null);
  const [pricing, setPricing] = useState<ShopPricing | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  // Queue state
  const [ordersPage, setOrdersPage] = useState<PagedOrders | null>(null);
  const [statusFilter, setStatusFilter] = useState<OrderStatus | 'ACTIVE'>('ACTIVE');
  const [pageIdx, setPageIdx] = useState(0);
  const [summary, setSummary] = useState<DailySummary | null>(null);
  const [queueLoading, setQueueLoading] = useState(false);
  const [soundEnabled, setSoundEnabled] = useState(true);
  const soundRef = useRef(soundEnabled);
  soundRef.current = soundEnabled;

  // Cancel modal state
  const [cancelTarget, setCancelTarget] = useState<ShopOrder | null>(null);
  const [cancelReason, setCancelReason] = useState('');
  const [cancelling, setCancelling] = useState(false);

  // Print state
  const [printingFileIds, setPrintingFileIds] = useState<Record<string, boolean>>({});
  const [printToast, setPrintToast] = useState<{ message: string; downloadUrl?: string } | null>(
    null
  );

  // Settings state
  const [savingStatus, setSavingStatus] = useState(false);
  const [savingPricing, setSavingPricing] = useState(false);
  const [saveMessage, setSaveMessage] = useState<string | null>(null);
  const [copied, setCopied] = useState(false);
  const [qrDataUrl, setQrDataUrl] = useState<string | null>(null);

  // Razorpay Test Mode state
  const [rpKeyId, setRpKeyId] = useState('');
  const [rpKeySecret, setRpKeySecret] = useState('');
  const [rpWebhookSecret, setRpWebhookSecret] = useState('');
  const [rpConfigured, setRpConfigured] = useState(false);
  const [savingRp, setSavingRp] = useState(false);
  const [rpMessage, setRpMessage] = useState<string | null>(null);

  const loadQueue = useCallback(
    async (page = pageIdx, filter = statusFilter) => {
      setQueueLoading(true);
      try {
        const [orders, sum] = await Promise.all([
          api.listShopOrders(page, 20, filter === 'ACTIVE' ? undefined : filter),
          api.getDailySummary(),
        ]);
        setOrdersPage(orders);
        setSummary(sum);
      } catch (err) {
        if (err instanceof ApiError && err.status === 401) {
          clearAuthToken();
          navigate('/auth');
          return;
        }
        setError(err instanceof Error ? err.message : 'Failed to load queue');
      } finally {
        setQueueLoading(false);
      }
    },
    [navigate, pageIdx, statusFilter]
  );

  const loadShop = useCallback(async () => {
    if (!getAuthToken()) {
      navigate('/auth');
      return;
    }
    setLoading(true);
    setError(null);
    try {
      const [data, rpSettings] = await Promise.all([api.getOwnShop(), api.getRazorpaySettings()]);
      setShop(data);
      setPricing(data.pricing);
      setRpConfigured(rpSettings.configured);
      if (rpSettings.keyId) setRpKeyId(rpSettings.keyId);
      const url = `${getPublicBaseUrl()}/s/${data.slug}`;
      const qr = await QRCode.toDataURL(url, { width: 240, margin: 2 });
      setQrDataUrl(qr);
    } catch (err) {
      if (err instanceof ApiError && err.status === 401) {
        clearAuthToken();
        navigate('/auth');
        return;
      }
      setError(err instanceof Error ? err.message : 'Failed to load shop profile');
    } finally {
      setLoading(false);
    }
  }, [navigate]);

  useEffect(() => {
    loadShop();
  }, [loadShop]);

  useEffect(() => {
    if (shop) {
      loadQueue(pageIdx, statusFilter);
    }
  }, [shop, pageIdx, statusFilter, loadQueue]);

  // Live SSE queue subscription
  useEffect(() => {
    const token = getAuthToken();
    if (!shop || !token) return;

    const es = new EventSource(apiUrl(`/api/shop/orders/events?token=${encodeURIComponent(token)}`));
    es.addEventListener('new-order', () => {
      if (soundRef.current) {
        playNewOrderChime();
      }
      loadQueue(0, statusFilter);
    });
    es.addEventListener('order-updated', () => {
      loadQueue(pageIdx, statusFilter);
    });
    return () => es.close();
  }, [shop, pageIdx, statusFilter, loadQueue]);

  async function handleToggleOpen() {
    if (!shop) return;
    setSavingStatus(true);
    setError(null);
    try {
      const updated = await api.updateShopStatus(!shop.open);
      setShop(updated);
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Failed to update shop status');
    } finally {
      setSavingStatus(false);
    }
  }

  async function handleSavePricing(e: FormEvent) {
    e.preventDefault();
    if (!pricing) return;
    setSavingPricing(true);
    setError(null);
    setSaveMessage(null);
    try {
      const updated = await api.updatePricing(pricing);
      setPricing(updated);
      setSaveMessage('Pricing saved and active for new orders.');
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Failed to save pricing');
    } finally {
      setSavingPricing(false);
    }
  }

  async function handleSaveRazorpay(e: FormEvent) {
    e.preventDefault();
    setSavingRp(true);
    setError(null);
    setRpMessage(null);
    try {
      const res = await api.updateRazorpaySettings({
        keyId: rpKeyId.trim(),
        keySecret: rpKeySecret.trim(),
        webhookSecret: rpWebhookSecret.trim(),
      });
      setRpConfigured(res.configured);
      setRpKeySecret('');
      setRpWebhookSecret('');
      setRpMessage('Razorpay Test Mode keys encrypted and saved.');
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Failed to save Razorpay settings');
    } finally {
      setSavingRp(false);
    }
  }

  async function handleUpdateOrderStatus(orderId: string, nextStatus: OrderStatus) {
    setError(null);
    try {
      await api.updateOrderStatus(orderId, nextStatus);
      await loadQueue(pageIdx, statusFilter);
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Failed to update order status');
    }
  }

  async function handleMarkOrderPaid(orderId: string) {
    setError(null);
    try {
      await api.markOrderPaid(orderId);
      await loadQueue(pageIdx, statusFilter);
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Failed to mark order as paid');
    }
  }

  async function handleCancelSubmit(e: FormEvent) {
    e.preventDefault();
    if (!cancelTarget || !cancelReason.trim()) return;
    setCancelling(true);
    setError(null);
    try {
      await api.cancelOrder(cancelTarget.id, cancelReason.trim());
      setCancelTarget(null);
      setCancelReason('');
      await loadQueue(pageIdx, statusFilter);
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Failed to cancel order');
    } finally {
      setCancelling(false);
    }
  }

  async function handleOpenFile(orderId: string, fileId: string) {
    setError(null);
    try {
      const { url } = await api.getPrintFileUrl(orderId, fileId);
      window.open(apiUrl(url), '_blank', 'noopener,noreferrer');
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Unable to open print file');
    }
  }

  async function handlePrintFile(orderId: string, file: OrderFileItem) {
    if (printingFileIds[file.id]) return;
    setPrintToast(null);
    setPrintingFileIds((prev) => ({ ...prev, [file.id]: true }));
    try {
      await printOrderFile(orderId, file);
    } catch (err) {
      if (err instanceof PrintError) {
        setPrintToast({ message: err.message, downloadUrl: err.downloadUrl });
      } else {
        setPrintToast({
          message: err instanceof Error ? err.message : 'Failed to print file.',
        });
      }
    } finally {
      setPrintingFileIds((prev) => {
        const next = { ...prev };
        delete next[file.id];
        return next;
      });
    }
  }

  function handleCopyLink() {
    if (!shop) return;
    const url = `${getPublicBaseUrl()}/s/${shop.slug}`;
    navigator.clipboard.writeText(url);
    setCopied(true);
    setTimeout(() => setCopied(false), 2000);
  }

  function handleLogout() {
    clearAuthToken();
    navigate('/auth');
  }

  if (loading) {
    return (
      <div className="min-h-screen bg-[#FAF9F6] flex items-center justify-center">
        <Loader2 className="w-7 h-7 animate-spin text-[#143A26]" />
      </div>
    );
  }

  if (!shop || !pricing) {
    return (
      <div className="min-h-screen bg-[#FAF9F6] flex flex-col">
        <OfflineBanner />
        <div className="flex-1 flex items-center justify-center p-4">
          <div className="max-w-md w-full bg-white rounded-3xl border border-[#111312]/10 p-8 text-center space-y-4">
            <p className="text-sm text-red-600">{error || 'Unable to load dashboard.'}</p>
            <button
              onClick={loadShop}
              className="inline-flex items-center gap-2 rounded-full bg-[#B8F227] px-6 py-2.5 text-sm font-bold text-[#111312] hover:bg-[#A6E01A]"
            >
              <RefreshCw className="w-4 h-4" />
              Retry Loading Dashboard
            </button>
          </div>
        </div>
      </div>
    );
  }

  const publicUrl = `${getPublicBaseUrl()}/s/${shop.slug}`;

  return (
    <div className="min-h-screen bg-[#FAF9F6] text-[#111312] flex flex-col font-sans">
      <OfflineBanner />

      <header className="sticky top-0 z-30 border-b border-[#111312]/10 bg-[#FAF9F6]/90 backdrop-blur-md">
        <div className="max-w-6xl mx-auto px-4 sm:px-6 py-3.5 flex flex-wrap items-center justify-between gap-3">
          <div className="flex items-center gap-3.5">
            <Link
              to="/"
              className="font-display text-2xl uppercase tracking-wider text-[#111312]"
            >
              PRINTQ
            </Link>
            <span className="h-5 w-px bg-[#111312]/15 hidden sm:block" />
            <div>
              <h1 className="font-bold text-sm sm:text-base text-[#111312] leading-tight">
                {shop.name}
              </h1>
              <p className="text-[11px] text-[#111312]/60">{shop.ownerEmail}</p>
            </div>
          </div>

          <div className="flex flex-wrap items-center gap-2">
            <button
              type="button"
              onClick={() => setSoundEnabled((s) => !s)}
              title="Toggle chime alert when a new print job arrives"
              className={`inline-flex items-center gap-1.5 rounded-full border px-3.5 py-2 text-xs font-semibold transition ${
                soundEnabled
                  ? 'border-[#143A26]/20 bg-white text-[#143A26] hover:bg-[#FAF9F6]'
                  : 'border-[#111312]/15 bg-white/60 text-[#111312]/60'
              }`}
            >
              {soundEnabled ? (
                <Volume2 className="w-3.5 h-3.5 text-[#143A26]" />
              ) : (
                <VolumeX className="w-3.5 h-3.5" />
              )}
              <span>{soundEnabled ? 'Sound On • Chime active' : 'Sound Off • Muted'}</span>
            </button>

            <button
              type="button"
              onClick={handleToggleOpen}
              disabled={savingStatus}
              title="Switch whether customers can upload new print jobs"
              className={`inline-flex items-center gap-2 rounded-full px-4 py-2 text-xs font-bold transition ${
                shop.open
                  ? 'bg-[#143A26] text-[#B8F227] hover:bg-[#0E291B]'
                  : 'border border-[#111312]/20 bg-white text-[#111312]/70 hover:bg-slate-100'
              }`}
            >
              <span
                className={`h-2 w-2 rounded-full ${
                  shop.open ? 'bg-[#B8F227] animate-pulse' : 'bg-slate-400'
                }`}
              />
              <span>
                {savingStatus
                  ? 'Updating...'
                  : shop.open
                  ? 'Open • Accepting jobs'
                  : 'Closed • Orders paused'}
              </span>
            </button>

            <button
              type="button"
              onClick={handleLogout}
              className="inline-flex items-center gap-1.5 rounded-full border border-[#111312]/15 bg-white px-3.5 py-2 text-xs font-semibold text-[#111312] hover:bg-black/5 transition"
            >
              <LogOut className="w-3.5 h-3.5" />
              Sign Out
            </button>
          </div>
        </div>

        <div className="max-w-6xl mx-auto px-4 sm:px-6 flex gap-6 text-sm font-semibold overflow-x-auto">
          <button
            type="button"
            onClick={() => {
              setTab('queue');
              navigate('/dashboard');
            }}
            className={`py-3 border-b-2 whitespace-nowrap transition ${
              tab === 'queue'
                ? 'border-[#143A26] text-[#143A26]'
                : 'border-transparent text-[#111312]/55 hover:text-[#111312]'
            }`}
          >
            Live Printing Queue
          </button>
          <button
            type="button"
            onClick={() => {
              setTab('sales');
              navigate('/dashboard/sales');
            }}
            className={`py-3 border-b-2 whitespace-nowrap transition ${
              tab === 'sales'
                ? 'border-[#143A26] text-[#143A26]'
                : 'border-transparent text-[#111312]/55 hover:text-[#111312]'
            }`}
          >
            Sales
          </button>
          <button
            type="button"
            onClick={() => {
              setTab('settings');
              navigate('/dashboard');
            }}
            className={`py-3 border-b-2 whitespace-nowrap transition ${
              tab === 'settings'
                ? 'border-[#143A26] text-[#143A26]'
                : 'border-transparent text-[#111312]/55 hover:text-[#111312]'
            }`}
          >
            Pricing, QR &amp; Razorpay
          </button>
        </div>
      </header>

      <main className="max-w-6xl w-full mx-auto px-4 sm:px-6 py-6 sm:py-8 space-y-6">
        {error && (
          <div
            role="alert"
            className="rounded-2xl bg-red-50 border border-red-200 px-4 py-3 text-sm text-red-700"
          >
            {error}
          </div>
        )}

        {tab === 'queue' && (
          <>
            {/* Daily Summary Hero Banner */}
            {summary && (
              <section className="rounded-3xl bg-[#143A26] p-6 sm:p-7 text-white shadow-sm">
                <div className="flex flex-wrap items-center justify-between gap-2 mb-5">
                  <div>
                    <span className="inline-block rounded-full bg-white/10 px-3 py-1 text-[11px] font-semibold uppercase tracking-wider text-[#B8F227]">
                      Today&apos;s Counter Overview
                    </span>
                    <h2 className="mt-2 font-display text-2xl sm:text-3xl uppercase tracking-wide">
                      LIVE PRINT QUEUE
                    </h2>
                  </div>
                  <Link
                    to={`/s/${shop.slug}`}
                    target="_blank"
                    className="inline-flex items-center gap-2 rounded-full bg-[#B8F227] px-4 py-2 text-xs font-bold text-[#111312] hover:bg-[#A6E01A] transition"
                  >
                    Open Customer Page
                    <ExternalLink className="w-3.5 h-3.5" />
                  </Link>
                </div>

                <div className="grid grid-cols-2 lg:grid-cols-4 gap-3.5">
                  <SummaryCard
                    label="Orders Today"
                    value={String(summary.totalOrdersToday)}
                    hint="Total submitted today"
                  />
                  <SummaryCard
                    label="Active Queue"
                    value={String(summary.activeQueueCount)}
                    hint="Waiting or printing"
                  />
                  <SummaryCard
                    label="Collected"
                    value={String(summary.collectedCount)}
                    hint="Completed & files purged"
                  />
                  <SummaryCard
                    label="Revenue Today"
                    value={formatRupees(summary.totalRevenuePaise)}
                    hint={`Online ${formatRupees(summary.paidOnlinePaise)} • Counter ${formatRupees(summary.payAtCounterPaise)}`}
                  />
                </div>
              </section>
            )}

            {/* Filter Pills & Refresh */}
            <div className="flex flex-wrap items-center justify-between gap-3">
              <div className="flex flex-wrap gap-2">
                {[
                  { id: 'ACTIVE' as const, label: 'Active Queue', hint: 'Received • Printing • Ready' },
                  { id: 'COLLECTED' as const, label: 'COLLECTED', hint: 'Completed & deleted' },
                  { id: 'CANCELLED' as const, label: 'CANCELLED', hint: 'Closed / refunded' },
                ].map((f) => {
                  const active = statusFilter === f.id;
                  return (
                    <button
                      key={f.id}
                      type="button"
                      onClick={() => {
                        setStatusFilter(f.id);
                        setPageIdx(0);
                      }}
                      className={`inline-flex items-center gap-2 rounded-full px-4 py-2 text-xs font-bold transition ${
                        active
                          ? 'bg-[#B8F227] text-[#111312] shadow-sm'
                          : 'bg-white border border-[#111312]/12 text-[#111312]/80 hover:bg-black/5'
                      }`}
                    >
                      <span>{f.label}</span>
                      <span
                        className={`hidden sm:inline text-[11px] font-normal ${
                          active ? 'text-[#111312]/70' : 'text-[#111312]/50'
                        }`}
                      >
                        • {f.hint}
                      </span>
                    </button>
                  );
                })}
              </div>

              <button
                type="button"
                onClick={() => loadQueue(pageIdx, statusFilter)}
                className="inline-flex items-center gap-1.5 rounded-full border border-[#111312]/15 bg-white px-4 py-2 text-xs font-semibold text-[#111312] hover:bg-black/5 transition"
              >
                <RefreshCw className={`w-3.5 h-3.5 ${queueLoading ? 'animate-spin' : ''}`} />
                Refresh Queue
              </button>
            </div>

            <p className="text-xs text-[#111312]/65 flex items-center gap-1.5">
              <Printer className="w-3.5 h-3.5 text-[#143A26] shrink-0" />
              <span>
                The browser print dialog lets you choose the printer, copies, and page range.
              </span>
            </p>

            {printToast && (
              <div
                role="alert"
                className="rounded-2xl bg-red-50 border border-red-200 px-4 py-3 text-sm text-red-800 flex flex-wrap items-center justify-between gap-3"
              >
                <span>{printToast.message}</span>
                <div className="flex items-center gap-2">
                  {printToast.downloadUrl && (
                    <a
                      href={printToast.downloadUrl}
                      target="_blank"
                      rel="noopener noreferrer"
                      download
                      className="inline-flex items-center gap-1.5 rounded-full bg-[#111312] px-3.5 py-1.5 text-xs font-semibold text-white hover:bg-[#143A26] transition"
                    >
                      <Download className="w-3.5 h-3.5 text-[#B8F227]" />
                      Download
                    </a>
                  )}
                  <button
                    type="button"
                    onClick={() => setPrintToast(null)}
                    className="rounded-full px-2.5 py-1 text-xs font-semibold text-red-700 hover:bg-red-100 transition"
                  >
                    Dismiss
                  </button>
                </div>
              </div>
            )}

            {queueLoading && !ordersPage && (
              <div className="bg-white rounded-3xl border border-[#111312]/10 p-12 flex justify-center">
                <Loader2 className="w-6 h-6 animate-spin text-[#143A26]" />
              </div>
            )}

            {ordersPage && ordersPage.content.length === 0 && (
              <div className="bg-white rounded-3xl border border-[#111312]/10 p-12 text-center space-y-3">
                <div className="mx-auto flex h-12 w-12 items-center justify-center rounded-2xl bg-[#143A26]/10 text-[#143A26]">
                  <Printer className="w-6 h-6" />
                </div>
                <p className="font-display text-xl uppercase tracking-wide text-[#111312]">
                  NO ORDERS IN THIS VIEW
                </p>
                <p className="text-xs text-[#111312]/60 max-w-sm mx-auto">
                  Share your shop link or counter QR code so customers can send print files straight into your queue.
                </p>
                <button
                  type="button"
                  onClick={() => setTab('settings')}
                  className="inline-flex items-center gap-1.5 rounded-full bg-[#B8F227] px-5 py-2.5 text-xs font-bold text-[#111312] hover:bg-[#A6E01A]"
                >
                  View Shop QR Code
                  <ArrowRight className="w-3.5 h-3.5" />
                </button>
              </div>
            )}

            {ordersPage && ordersPage.content.length > 0 && (
              <div className="space-y-4">
                {ordersPage.content.map((order) => (
                  <article
                    key={order.id}
                    className="bg-white rounded-3xl border border-[#111312]/10 p-5 sm:p-6 shadow-sm space-y-4"
                  >
                    <div className="flex flex-wrap items-center justify-between gap-3">
                      <div className="flex items-center gap-3.5">
                        <span className="rounded-2xl bg-[#143A26] px-4 py-2 font-display text-xl tracking-wider text-[#B8F227]">
                          {order.tokenNumber}
                        </span>
                        <div>
                          <p className="text-base font-bold text-[#111312]">
                            {order.customerName || 'Walk-in Guest'}
                          </p>
                          <p className="text-xs text-[#111312]/65">
                            {formatRupees(order.totalPaise)} •{' '}
                            {order.paymentMethod === 'PAY_AT_COUNTER'
                              ? `Pay at Counter (${order.paymentStatus})`
                              : `Razorpay (${order.paymentStatus})`}
                          </p>
                        </div>
                      </div>

                      <span className="rounded-full bg-gradient-to-r from-[#FDE2F3] to-[#E6DCFF] px-3.5 py-1 text-xs font-bold uppercase tracking-wide text-[#111312]">
                        {order.status}
                      </span>
                    </div>

                    {/* Files list */}
                    <div className="divide-y divide-[#111312]/10 rounded-2xl bg-[#FAF9F6] px-4 border border-[#111312]/8">
                      {order.files.map((f) => (
                        <div
                          key={f.id}
                          className="py-3 flex flex-wrap items-center justify-between gap-3 text-xs"
                        >
                          <div className="min-w-0">
                            <p className="font-semibold text-[#111312] truncate">
                              {f.originalFilename}
                            </p>
                            <p className="text-[#111312]/65 mt-0.5">
                              {f.mode} • {f.copies}x • {f.colorMode} • {f.sided} • {f.paperSize} (
                              pages: {f.pageRange})
                            </p>
                          </div>

                          {f.fileAvailable ? (
                            <div className="flex flex-wrap items-center gap-2">
                              <button
                                type="button"
                                disabled={Boolean(printingFileIds[f.id])}
                                onClick={() => handlePrintFile(order.id, f)}
                                className="inline-flex items-center gap-2 rounded-full bg-[#B8F227] px-4 py-2 text-xs font-bold text-[#111312] hover:bg-[#A6E01A] disabled:opacity-60 disabled:cursor-not-allowed transition"
                              >
                                {printingFileIds[f.id] ? (
                                  <Loader2 className="w-3.5 h-3.5 animate-spin" />
                                ) : (
                                  <Printer className="w-3.5 h-3.5" />
                                )}
                                <span>{printingFileIds[f.id] ? 'Preparing…' : 'Print'}</span>
                              </button>
                              <button
                                type="button"
                                onClick={() => handleOpenFile(order.id, f.id)}
                                className="inline-flex items-center gap-2 rounded-full bg-[#111312] px-4 py-2 text-xs font-semibold text-white hover:bg-[#143A26] transition"
                              >
                                <FileText className="w-3.5 h-3.5 text-[#B8F227]" />
                                <span>Open Print File</span>
                                <span className="hidden sm:inline text-[10px] text-white/65 font-normal">
                                  • Signed PDF/Image
                                </span>
                              </button>
                            </div>
                          ) : (
                            <span className="inline-flex items-center gap-1 rounded-full bg-emerald-50 px-3 py-1 text-[11px] font-medium text-emerald-700">
                              <ShieldCheck className="w-3.5 h-3.5" />
                              Deleted for privacy
                            </span>
                          )}
                        </div>
                      ))}
                    </div>

                    {/* Detailed workflow action buttons */}
                    {order.status !== 'COLLECTED' && order.status !== 'CANCELLED' && (
                      <div className="flex flex-wrap items-center gap-2.5 pt-1">
                        {order.status === 'RECEIVED' && (
                          <button
                            type="button"
                            onClick={() => handleUpdateOrderStatus(order.id, 'PRINTING')}
                            className="inline-flex items-center gap-2 rounded-full bg-[#143A26] px-4 py-2.5 text-xs font-bold text-[#B8F227] hover:bg-[#0E291B] transition"
                          >
                            <Play className="w-3.5 h-3.5" />
                            <span>Start Printing</span>
                            <span className="hidden sm:inline font-normal text-white/75">
                              • Update live status
                            </span>
                          </button>
                        )}
                        {(order.status === 'RECEIVED' || order.status === 'PRINTING') && (
                          <button
                            type="button"
                            onClick={() => handleUpdateOrderStatus(order.id, 'READY')}
                            className="inline-flex items-center gap-2 rounded-full bg-[#B8F227] px-4 py-2.5 text-xs font-bold text-[#111312] hover:bg-[#A6E01A] transition"
                          >
                            <Sparkles className="w-3.5 h-3.5" />
                            <span>Mark Ready</span>
                            <span className="hidden sm:inline font-normal text-[#111312]/70">
                              • Notify for pickup
                            </span>
                          </button>
                        )}
                        <button
                          type="button"
                          onClick={() => handleUpdateOrderStatus(order.id, 'COLLECTED')}
                          className="inline-flex items-center gap-2 rounded-full border border-[#143A26]/25 bg-emerald-50 px-4 py-2.5 text-xs font-bold text-[#143A26] hover:bg-emerald-100 transition"
                        >
                          <CheckCircle2 className="w-3.5 h-3.5" />
                          <span>Mark Collected</span>
                          <span className="hidden sm:inline font-normal text-[#143A26]/70">
                            • Purge files
                          </span>
                        </button>

                        {order.paymentMethod === 'PAY_AT_COUNTER' &&
                          order.paymentStatus === 'UNPAID' && (
                            <button
                              type="button"
                              onClick={() => handleMarkOrderPaid(order.id)}
                              className="inline-flex items-center gap-2 rounded-full border border-[#111312]/15 bg-[#FAF9F6] px-4 py-2.5 text-xs font-bold text-[#111312] hover:bg-black/5 transition"
                            >
                              <Banknote className="w-3.5 h-3.5 text-[#143A26]" />
                              <span>Mark Paid</span>
                              <span className="hidden sm:inline font-normal text-[#111312]/60">
                                • Cash/UPI received
                              </span>
                            </button>
                          )}

                        <button
                          type="button"
                          onClick={() => setCancelTarget(order)}
                          className="inline-flex items-center gap-1.5 rounded-full border border-red-200 bg-white px-4 py-2.5 text-xs font-semibold text-red-600 hover:bg-red-50 ml-auto transition"
                        >
                          <XCircle className="w-3.5 h-3.5" />
                          <span>Cancel</span>
                          <span className="hidden sm:inline font-normal text-red-500">
                            • Refund &amp; delete
                          </span>
                        </button>
                      </div>
                    )}

                    {order.status === 'CANCELLED' && order.cancelReason && (
                      <p className="text-xs font-medium text-red-600">
                        Cancelled reason: {order.cancelReason}
                      </p>
                    )}
                  </article>
                ))}

                {ordersPage.totalPages > 1 && (
                  <div className="flex items-center justify-between pt-2">
                    <button
                      type="button"
                      disabled={pageIdx === 0}
                      onClick={() => setPageIdx((p) => Math.max(0, p - 1))}
                      className="rounded-full border border-[#111312]/15 bg-white px-4 py-2 text-xs font-semibold disabled:opacity-50"
                    >
                      Previous Page
                    </button>
                    <span className="text-xs text-[#111312]/60">
                      Page {pageIdx + 1} of {ordersPage.totalPages}
                    </span>
                    <button
                      type="button"
                      disabled={pageIdx + 1 >= ordersPage.totalPages}
                      onClick={() => setPageIdx((p) => p + 1)}
                      className="rounded-full border border-[#111312]/15 bg-white px-4 py-2 text-xs font-semibold disabled:opacity-50"
                    >
                      Next Page
                    </button>
                  </div>
                )}
              </div>
            )}
          </>
        )}

        {tab === 'sales' && <SalesPanel />}

        {tab === 'settings' && (
          <>
            <div className="grid sm:grid-cols-2 gap-5">
              <div className="bg-white rounded-3xl border border-[#111312]/10 p-6 space-y-4">
                <div>
                  <span className="inline-block rounded-full bg-[#143A26]/10 px-3 py-1 text-[11px] font-semibold uppercase tracking-wider text-[#143A26]">
                    Customer Short Link
                  </span>
                  <p className="text-xs text-[#111312]/65 mt-2">
                    Share this link or print the QR standee for your shop counter.
                  </p>
                </div>

                <code className="block truncate rounded-2xl bg-[#FAF9F6] border border-[#111312]/10 px-3.5 py-2.5 text-xs text-[#111312]">
                  {publicUrl}
                </code>

                <div className="flex flex-wrap gap-2">
                  <button
                    type="button"
                    onClick={handleCopyLink}
                    className="inline-flex items-center gap-1.5 rounded-full border border-[#111312]/15 bg-white px-4 py-2 text-xs font-semibold text-[#111312] hover:bg-black/5 transition"
                  >
                    {copied ? (
                      <Check className="w-3.5 h-3.5 text-emerald-600" />
                    ) : (
                      <Copy className="w-3.5 h-3.5" />
                    )}
                    {copied ? 'Link Copied' : 'Copy Shop Link'}
                  </button>
                  <Link
                    to={`/s/${shop.slug}`}
                    className="inline-flex items-center gap-1.5 rounded-full bg-[#B8F227] px-4 py-2 text-xs font-bold text-[#111312] hover:bg-[#A6E01A] transition"
                  >
                    <ExternalLink className="w-3.5 h-3.5" />
                    Preview Customer Page
                  </Link>
                </div>
              </div>

              <div className="bg-white rounded-3xl border border-[#111312]/10 p-6 flex items-center justify-between gap-4">
                <div className="space-y-3">
                  <span className="inline-flex items-center gap-1.5 rounded-full bg-[#143A26]/10 px-3 py-1 text-[11px] font-semibold uppercase tracking-wider text-[#143A26]">
                    <QrCode className="w-3.5 h-3.5" />
                    Counter QR Standee
                  </span>
                  <p className="text-xs text-[#111312]/65">
                    Customers scan this to upload directly—no WhatsApp needed.
                  </p>
                  {qrDataUrl && (
                    <a
                      href={qrDataUrl}
                      download={`${shop.slug}-qr.png`}
                      className="inline-flex items-center gap-2 rounded-full bg-[#143A26] px-4 py-2 text-xs font-bold text-[#B8F227] hover:bg-[#0E291B] transition"
                    >
                      <Download className="w-3.5 h-3.5" />
                      Download QR PNG
                    </a>
                  )}
                </div>
                {qrDataUrl && (
                  <img
                    src={qrDataUrl}
                    alt={`QR code for ${shop.name}`}
                    className="w-28 h-28 rounded-2xl border border-[#111312]/10 bg-white p-1 shrink-0"
                  />
                )}
              </div>
            </div>

            <form
              onSubmit={handleSavePricing}
              className="bg-white rounded-3xl border border-[#111312]/10 p-6 sm:p-8 space-y-5"
            >
              <div className="flex flex-wrap items-center justify-between gap-2">
                <div>
                  <h2 className="font-display text-2xl uppercase tracking-wide text-[#111312]">
                    PRINT PRICING (IN PAISE)
                  </h2>
                  <p className="text-xs text-[#111312]/60 mt-0.5">
                    100 paise = ₹1. Server quotes update immediately for customers.
                  </p>
                </div>
                {saveMessage && (
                  <span className="rounded-full bg-emerald-50 px-3 py-1 text-xs font-semibold text-emerald-700">
                    {saveMessage}
                  </span>
                )}
              </div>

              <div className="grid sm:grid-cols-2 lg:grid-cols-3 gap-4">
                <PricingInput
                  label={`B/W Single (${formatRupees(pricing.bwSinglePaise)})`}
                  value={pricing.bwSinglePaise}
                  onChange={(v) => setPricing({ ...pricing, bwSinglePaise: v })}
                />
                <PricingInput
                  label={`B/W Double (${formatRupees(pricing.bwDoublePaise)})`}
                  value={pricing.bwDoublePaise}
                  onChange={(v) => setPricing({ ...pricing, bwDoublePaise: v })}
                />
                <PricingInput
                  label={`Color Single (${formatRupees(pricing.colorSinglePaise)})`}
                  value={pricing.colorSinglePaise}
                  onChange={(v) => setPricing({ ...pricing, colorSinglePaise: v })}
                />
                <PricingInput
                  label={`Color Double (${formatRupees(pricing.colorDoublePaise)})`}
                  value={pricing.colorDoublePaise}
                  onChange={(v) => setPricing({ ...pricing, colorDoublePaise: v })}
                />
                <PricingInput
                  label={`Aadhaar / ID 2-Up (${formatRupees(pricing.aadhaar2upPaise)})`}
                  value={pricing.aadhaar2upPaise}
                  onChange={(v) => setPricing({ ...pricing, aadhaar2upPaise: v })}
                />
                <PricingInput
                  label={`Passport Grid (${formatRupees(pricing.passportGridPaise)})`}
                  value={pricing.passportGridPaise}
                  onChange={(v) => setPricing({ ...pricing, passportGridPaise: v })}
                />
                <PricingInput
                  label={`A3 Multiplier (${(pricing.a3MultiplierBps / 10000).toFixed(2)}x)`}
                  value={pricing.a3MultiplierBps}
                  min={10000}
                  onChange={(v) => setPricing({ ...pricing, a3MultiplierBps: v })}
                />
              </div>

              <div className="flex justify-end">
                <button
                  type="submit"
                  disabled={savingPricing}
                  className="inline-flex items-center gap-2 rounded-full bg-[#B8F227] px-6 py-3 text-sm font-bold text-[#111312] hover:bg-[#A6E01A] disabled:opacity-60 transition"
                >
                  {savingPricing && <Loader2 className="w-4 h-4 animate-spin" />}
                  <span>Save Pricing</span>
                  <span className="text-xs font-normal text-[#111312]/70">• Apply to shop</span>
                </button>
              </div>
            </form>

            <form
              onSubmit={handleSaveRazorpay}
              className="bg-white rounded-3xl border border-[#111312]/10 p-6 sm:p-8 space-y-5"
            >
              <div className="flex flex-wrap items-center justify-between gap-2">
                <div>
                  <h2 className="font-display text-2xl uppercase tracking-wide text-[#111312] flex items-center gap-2">
                    <CreditCard className="w-5 h-5 text-[#143A26]" />
                    RAZORPAY ONLINE PAYMENTS (TEST MODE ONLY)
                  </h2>
                  <p className="text-xs text-[#111312]/60 mt-1">
                    Only <code className="bg-[#FAF9F6] px-1.5 py-0.5 rounded">rzp_test_...</code> keys are accepted. Secrets are encrypted with AES-256-GCM and never sent to the browser.
                  </p>
                </div>
                <span
                  className={`rounded-full px-3.5 py-1 text-xs font-bold ${
                    rpConfigured
                      ? 'bg-[#143A26] text-[#B8F227]'
                      : 'bg-[#FAF9F6] border border-[#111312]/15 text-[#111312]/70'
                  }`}
                >
                  {rpConfigured ? 'Test Mode Active' : 'Not Configured'}
                </span>
              </div>

              {rpMessage && (
                <p className="rounded-full bg-emerald-50 inline-block px-3.5 py-1 text-xs font-semibold text-emerald-700">
                  {rpMessage}
                </p>
              )}

              <div className="grid sm:grid-cols-3 gap-4">
                <label className="block space-y-1.5">
                  <span className="block text-xs font-semibold text-[#111312]/75">Test Key ID</span>
                  <input
                    type="text"
                    required
                    pattern="^rzp_test_[A-Za-z0-9]+$"
                    title="Must start with rzp_test_"
                    value={rpKeyId}
                    onChange={(e) => setRpKeyId(e.target.value)}
                    placeholder="rzp_test_..."
                    className="w-full rounded-2xl border border-[#111312]/15 bg-[#FAF9F6] px-3.5 py-2.5 text-sm focus:outline-none focus:ring-2 focus:ring-[#143A26]"
                  />
                </label>
                <label className="block space-y-1.5">
                  <span className="block text-xs font-semibold text-[#111312]/75">
                    Test Key Secret
                  </span>
                  <input
                    type="password"
                    required
                    minLength={8}
                    value={rpKeySecret}
                    onChange={(e) => setRpKeySecret(e.target.value)}
                    placeholder="Enter to set/update"
                    className="w-full rounded-2xl border border-[#111312]/15 bg-[#FAF9F6] px-3.5 py-2.5 text-sm focus:outline-none focus:ring-2 focus:ring-[#143A26]"
                  />
                </label>
                <label className="block space-y-1.5">
                  <span className="block text-xs font-semibold text-[#111312]/75">
                    Webhook Secret
                  </span>
                  <input
                    type="password"
                    required
                    minLength={8}
                    value={rpWebhookSecret}
                    onChange={(e) => setRpWebhookSecret(e.target.value)}
                    placeholder="Enter to set/update"
                    className="w-full rounded-2xl border border-[#111312]/15 bg-[#FAF9F6] px-3.5 py-2.5 text-sm focus:outline-none focus:ring-2 focus:ring-[#143A26]"
                  />
                </label>
              </div>

              <div className="flex justify-end">
                <button
                  type="submit"
                  disabled={savingRp}
                  className="inline-flex items-center gap-2 rounded-full bg-[#143A26] px-6 py-3 text-sm font-bold text-[#B8F227] hover:bg-[#0E291B] disabled:opacity-60 transition"
                >
                  {savingRp && <Loader2 className="w-4 h-4 animate-spin" />}
                  <span>Save Razorpay Keys</span>
                  <span className="text-xs font-normal text-white/75">• Encrypted</span>
                </button>
              </div>
            </form>
          </>
        )}
      </main>

      {cancelTarget && (
        <div className="fixed inset-0 bg-black/50 backdrop-blur-sm flex items-center justify-center p-4 z-50">
          <form
            onSubmit={handleCancelSubmit}
            className="bg-white rounded-3xl max-w-md w-full p-6 sm:p-8 space-y-4 shadow-2xl"
          >
            <h2 className="font-display text-2xl uppercase tracking-wide text-[#111312]">
              CANCEL ORDER {cancelTarget.tokenNumber}
            </h2>
            <p className="text-xs text-[#111312]/70 leading-relaxed">
              Uploaded files will be deleted immediately, and any paid Razorpay order will be refunded automatically.
            </p>
            <textarea
              required
              minLength={2}
              maxLength={500}
              rows={3}
              value={cancelReason}
              onChange={(e) => setCancelReason(e.target.value)}
              placeholder="e.g. Corrupted PDF or printer maintenance"
              className="w-full rounded-2xl border border-[#111312]/20 bg-[#FAF9F6] px-3.5 py-2.5 text-sm focus:outline-none focus:ring-2 focus:ring-[#143A26]"
            />
            <div className="flex justify-end gap-2.5">
              <button
                type="button"
                onClick={() => {
                  setCancelTarget(null);
                  setCancelReason('');
                }}
                className="rounded-full border border-[#111312]/15 bg-white px-5 py-2.5 text-xs font-semibold text-[#111312]"
              >
                Keep Order
              </button>
              <button
                type="submit"
                disabled={cancelling}
                className="rounded-full bg-red-600 px-5 py-2.5 text-xs font-bold text-white hover:bg-red-700 disabled:opacity-60"
              >
                {cancelling ? 'Cancelling...' : 'Confirm Cancel'}
              </button>
            </div>
          </form>
        </div>
      )}
    </div>
  );
}

function SummaryCard({
  label,
  value,
  hint,
}: {
  label: string;
  value: string;
  hint: string;
}) {
  return (
    <div className="rounded-2xl bg-white/10 border border-white/10 p-4">
      <p className="text-[11px] font-medium uppercase tracking-wider text-white/70">{label}</p>
      <p className="font-display text-2xl sm:text-3xl tracking-wide text-white mt-1">{value}</p>
      <p className="text-[11px] text-white/65 mt-1">{hint}</p>
    </div>
  );
}

function PricingInput({
  label,
  value,
  min = 0,
  onChange,
}: {
  label: string;
  value: number;
  min?: number;
  onChange: (val: number) => void;
}) {
  return (
    <label className="block space-y-1.5">
      <span className="block text-xs font-semibold text-[#111312]/75">{label}</span>
      <input
        type="number"
        min={min}
        max={100000}
        required
        value={value}
        onChange={(e) => onChange(Number(e.target.value))}
        className="w-full rounded-2xl border border-[#111312]/15 bg-[#FAF9F6] px-3.5 py-2.5 text-sm focus:outline-none focus:ring-2 focus:ring-[#143A26]"
      />
    </label>
  );
}
