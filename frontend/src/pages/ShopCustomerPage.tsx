import { ChangeEvent, useCallback, useEffect, useMemo, useState } from 'react';
import { Link, useNavigate, useParams } from 'react-router-dom';
import {
  AlertCircle,
  ArrowRight,
  FileText,
  Loader2,
  RefreshCw,
  RotateCcw,
  ShieldCheck,
  Trash2,
  Upload,
} from 'lucide-react';
import { api, ApiError, formatRupees } from '../lib/api';
import { openRazorpayCheckout } from '../lib/razorpayCheckout';
import type {
  ColorMode,
  Orientation,
  PaperSize,
  PaymentMethod,
  PrintMode,
  PublicShop,
  QuoteResponse,
  Sided,
} from '../types/api';
import { OfflineBanner } from '../components/OfflineBanner';

const MAX_FILE_BYTES = 25 * 1024 * 1024;

interface UploadedJobItem {
  localId: string;
  file: File;
  previewUrl: string | null;
  uploadStatus: 'uploading' | 'ready' | 'error';
  progress: number;
  uploadError: string | null;
  objectKey: string | null;
  mimeType: string | null;
  totalPages: number;
  backFile: File | null;
  backObjectKey: string | null;
  backStatus: 'idle' | 'uploading' | 'ready' | 'error';
  backProgress: number;
  backError: string | null;
  mode: PrintMode;
  copies: number;
  colorMode: ColorMode;
  sided: Sided;
  paperSize: PaperSize;
  orientation: Orientation;
  pageRange: string;
}

export default function ShopCustomerPage() {
  const { slug } = useParams<{ slug: string }>();
  const navigate = useNavigate();
  const [shop, setShop] = useState<PublicShop | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [notFound, setNotFound] = useState(false);

  const [items, setItems] = useState<UploadedJobItem[]>([]);
  const [quote, setQuote] = useState<QuoteResponse | null>(null);
  const [quoteError, setQuoteError] = useState<string | null>(null);
  const [quoting, setQuoting] = useState(false);
  const [customerName, setCustomerName] = useState('');
  const [paymentMethod, setPaymentMethod] = useState<PaymentMethod>('PAY_AT_COUNTER');
  const [idempotencyKey, setIdempotencyKey] = useState(() => crypto.randomUUID());
  const [submitting, setSubmitting] = useState(false);
  const [submitError, setSubmitError] = useState<string | null>(null);

  const loadShop = useCallback(async () => {
    if (!slug) return;
    setLoading(true);
    setError(null);
    setNotFound(false);
    try {
      const data = await api.getPublicShop(slug);
      setShop(data);
    } catch (err) {
      if (err instanceof ApiError && err.status === 404) {
        setNotFound(true);
      } else {
        setError(err instanceof Error ? err.message : 'Unable to load shop');
      }
    } finally {
      setLoading(false);
    }
  }, [slug]);

  useEffect(() => {
    loadShop();
  }, [loadShop]);

  const updateItem = useCallback((localId: string, patch: Partial<UploadedJobItem>) => {
    setItems((prev) => prev.map((it) => (it.localId === localId ? { ...it, ...patch } : it)));
    setIdempotencyKey(crypto.randomUUID());
  }, []);

  const uploadPrimaryFile = useCallback(
    async (localId: string, file: File) => {
      if (!slug) return;
      if (file.size > MAX_FILE_BYTES) {
        updateItem(localId, {
          uploadStatus: 'error',
          progress: 0,
          uploadError: 'File exceeds 25 MB limit',
        });
        return;
      }

      updateItem(localId, { uploadStatus: 'uploading', progress: 0, uploadError: null });
      try {
        const init = await api.initUpload(slug, file);
        try {
          await api.uploadToPresignedUrl(init.uploadUrl, file, init.headers, (pct) => {
            updateItem(localId, { progress: pct });
          });
        } catch (directErr) {
          if (!init.fallbackUploadUrl || init.fallbackUploadUrl === init.uploadUrl) {
            throw directErr;
          }
          await api.uploadToPresignedUrl(
            init.fallbackUploadUrl,
            file,
            { 'Content-Type': file.type || 'application/octet-stream' },
            (pct) => {
              updateItem(localId, { progress: pct });
            }
          );
        }
        const confirmed = await api.confirmUpload(slug, init.objectKey);
        updateItem(localId, {
          uploadStatus: 'ready',
          progress: 100,
          objectKey: confirmed.objectKey,
          mimeType: confirmed.mimeType,
          totalPages: confirmed.totalPages,
        });
      } catch (err) {
        updateItem(localId, {
          uploadStatus: 'error',
          uploadError: err instanceof Error ? err.message : 'Upload failed',
        });
      }
    },
    [slug, updateItem]
  );

  const uploadBackFile = useCallback(
    async (localId: string, file: File) => {
      if (!slug) return;
      if (file.size > MAX_FILE_BYTES) {
        updateItem(localId, {
          backFile: file,
          backStatus: 'error',
          backProgress: 0,
          backError: 'File exceeds 25 MB limit',
        });
        return;
      }

      updateItem(localId, {
        backFile: file,
        backStatus: 'uploading',
        backProgress: 0,
        backError: null,
      });
      try {
        const init = await api.initUpload(slug, file);
        try {
          await api.uploadToPresignedUrl(init.uploadUrl, file, init.headers, (pct) => {
            updateItem(localId, { backProgress: pct });
          });
        } catch (directErr) {
          if (!init.fallbackUploadUrl || init.fallbackUploadUrl === init.uploadUrl) {
            throw directErr;
          }
          await api.uploadToPresignedUrl(
            init.fallbackUploadUrl,
            file,
            { 'Content-Type': file.type || 'application/octet-stream' },
            (pct) => {
              updateItem(localId, { backProgress: pct });
            }
          );
        }
        const confirmed = await api.confirmUpload(slug, init.objectKey);
        updateItem(localId, {
          backStatus: 'ready',
          backProgress: 100,
          backObjectKey: confirmed.objectKey,
        });
      } catch (err) {
        updateItem(localId, {
          backStatus: 'error',
          backError: err instanceof Error ? err.message : 'Back upload failed',
        });
      }
    },
    [slug, updateItem]
  );

  function handleFilesSelected(e: ChangeEvent<HTMLInputElement>) {
    const fileList = e.target.files;
    if (!fileList || fileList.length === 0) return;

    const newItems: UploadedJobItem[] = Array.from(fileList).map((file) => ({
      localId: crypto.randomUUID(),
      file,
      previewUrl: file.type.startsWith('image/') ? URL.createObjectURL(file) : null,
      uploadStatus: 'uploading',
      progress: 0,
      uploadError: null,
      objectKey: null,
      mimeType: null,
      totalPages: 1,
      backFile: null,
      backObjectKey: null,
      backStatus: 'idle',
      backProgress: 0,
      backError: null,
      mode: 'STANDARD',
      copies: 1,
      colorMode: 'BW',
      sided: 'SINGLE',
      paperSize: 'A4',
      orientation: 'PORTRAIT',
      pageRange: 'all',
    }));

    setItems((prev) => [...prev, ...newItems]);
    setIdempotencyKey(crypto.randomUUID());
    newItems.forEach((it) => uploadPrimaryFile(it.localId, it.file));
    e.target.value = '';
  }

  function removeItem(localId: string) {
    setItems((prev) => {
      const target = prev.find((it) => it.localId === localId);
      if (target?.previewUrl) URL.revokeObjectURL(target.previewUrl);
      return prev.filter((it) => it.localId !== localId);
    });
    setIdempotencyKey(crypto.randomUUID());
  }

  async function handleSubmitOrder() {
    if (!slug || readyItems.length === 0 || submitting) return;
    setSubmitting(true);
    setSubmitError(null);
    try {
      const order = await api.createOrder(slug, idempotencyKey, {
        customerName: customerName.trim() || undefined,
        paymentMethod,
        files: readyItems.map((it) => ({
          objectKey: it.objectKey!,
          backObjectKey: it.backObjectKey || undefined,
          originalFilename: it.file.name,
          mode: it.mode,
          copies: it.copies,
          colorMode: it.colorMode,
          sided: it.sided,
          paperSize: it.paperSize,
          orientation: it.orientation,
          pageRange: it.pageRange || 'all',
        })),
      });

      if (paymentMethod === 'RAZORPAY') {
        try {
          const rpOrder = await api.createRazorpayOrder(order.guestToken);
          await openRazorpayCheckout(rpOrder, {
            onSuccess: async (res) => {
              try {
                await api.verifyRazorpayPayment(order.guestToken, {
                  razorpayOrderId: res.razorpay_order_id,
                  razorpayPaymentId: res.razorpay_payment_id,
                  razorpaySignature: res.razorpay_signature,
                });
              } catch {
                // Webhook or tracking page will reconcile
              }
              navigate(`/order/${order.guestToken}`);
            },
            onFailure: async (reason) => {
              try {
                await api.markPaymentFailed(order.guestToken, rpOrder.razorpayOrderId, reason);
              } catch {
                // ignore
              }
              navigate(`/order/${order.guestToken}`);
            },
          });
          return;
        } catch {
          navigate(`/order/${order.guestToken}`);
          return;
        }
      }

      navigate(`/order/${order.guestToken}`);
    } catch (err) {
      setSubmitError(err instanceof Error ? err.message : 'Failed to submit print job');
    } finally {
      setSubmitting(false);
    }
  }

  const readyItems = useMemo(
    () => items.filter((it) => it.uploadStatus === 'ready'),
    [items]
  );

  useEffect(() => {
    if (!slug || readyItems.length === 0) {
      setQuote(null);
      setQuoteError(null);
      return;
    }

    let cancelled = false;
    const timer = setTimeout(async () => {
      setQuoting(true);
      setQuoteError(null);
      try {
        const res = await api.getQuote(
          slug,
          readyItems.map((it) => ({
            mode: it.mode,
            copies: it.copies,
            colorMode: it.colorMode,
            sided: it.sided,
            paperSize: it.paperSize,
            orientation: it.orientation,
            pageRange: it.pageRange || 'all',
            totalPages: it.totalPages,
          }))
        );
        if (!cancelled) setQuote(res);
      } catch (err) {
        if (!cancelled) {
          setQuote(null);
          setQuoteError(err instanceof Error ? err.message : 'Unable to calculate price');
        }
      } finally {
        if (!cancelled) setQuoting(false);
      }
    }, 200);

    return () => {
      cancelled = true;
      clearTimeout(timer);
    };
  }, [slug, readyItems]);

  return (
    <div className="min-h-screen bg-[#FAF9F6] text-[#111312] flex flex-col font-sans">
      <OfflineBanner />
      <header className="sticky top-0 z-30 border-b border-[#111312]/10 bg-[#FAF9F6]/90 backdrop-blur-md">
        <div className="max-w-2xl mx-auto px-4 py-3.5 flex items-center justify-between">
          <Link to="/" className="font-display text-2xl uppercase tracking-wider text-[#111312]">
            PRINTQ
          </Link>
          <span className="inline-flex items-center gap-1.5 text-[11px] font-medium text-[#143A26]">
            <ShieldCheck className="w-3.5 h-3.5" />
            Private Guest Upload
          </span>
        </div>
      </header>

      <main className="flex-1 max-w-2xl w-full mx-auto px-4 py-6 space-y-5">
        {loading && (
          <div className="bg-white rounded-3xl border border-[#111312]/10 p-10 flex flex-col items-center gap-3">
            <Loader2 className="w-7 h-7 animate-spin text-[#143A26]" />
            <p className="text-sm text-[#111312]/60">Loading print shop...</p>
          </div>
        )}

        {!loading && notFound && (
          <div className="bg-white rounded-3xl border border-[#111312]/10 p-8 text-center space-y-4">
            <AlertCircle className="w-10 h-10 text-[#111312]/40 mx-auto" />
            <h1 className="font-display text-2xl uppercase text-[#111312]">Print shop not found</h1>
            <p className="text-sm text-[#111312]/65">
              No shop matched <code className="bg-[#FAF9F6] px-2 py-0.5 rounded">{slug}</code>.
            </p>
            <Link
              to="/"
              className="inline-flex items-center gap-2 rounded-full bg-[#B8F227] px-6 py-2.5 text-sm font-bold text-[#111312] hover:bg-[#A6E01A]"
            >
              Try Another Code
            </Link>
          </div>
        )}

        {!loading && error && (
          <div className="bg-white rounded-3xl border border-[#111312]/10 p-8 text-center space-y-4">
            <p className="text-sm text-red-600">{error}</p>
            <button
              onClick={loadShop}
              className="inline-flex items-center gap-2 rounded-full bg-[#B8F227] px-5 py-2.5 text-sm font-bold text-[#111312]"
            >
              <RefreshCw className="w-4 h-4" />
              Retry Loading Shop
            </button>
          </div>
        )}

        {!loading && shop && (
          <>
            <div className="rounded-3xl bg-gradient-to-br from-[#FDE2F3] via-[#F4E3FC] to-[#E6DCFF] p-6 border border-[#111312]/10 flex items-center justify-between gap-4">
              <div>
                <h1 className="font-display text-3xl uppercase tracking-wide text-[#111312]">
                  {shop.name}
                </h1>
                <p className="text-xs text-[#111312]/65 mt-0.5">/s/{shop.slug}</p>
              </div>
              <span
                className={`inline-flex items-center gap-1.5 rounded-full px-3.5 py-1.5 text-xs font-bold ${
                  shop.open
                    ? 'bg-[#143A26] text-[#B8F227]'
                    : 'bg-white/80 text-[#111312]/60 border border-[#111312]/15'
                }`}
              >
                {shop.open ? 'Open Now' : 'Currently Closed'}
              </span>
            </div>

            {!shop.open && (
              <div className="rounded-2xl bg-amber-50 border border-amber-200 p-4 text-sm text-amber-800">
                This shop is currently closed and not accepting new print jobs.
              </div>
            )}

            {shop.open && (
              <label className="block bg-white rounded-3xl border-2 border-dashed border-[#143A26]/25 hover:border-[#143A26] transition p-7 text-center cursor-pointer space-y-3">
                <div className="mx-auto flex h-12 w-12 items-center justify-center rounded-2xl bg-[#143A26] text-[#B8F227]">
                  <Upload className="w-6 h-6" />
                </div>
                <div>
                  <p className="text-sm font-bold text-[#111312]">
                    Tap to upload PDF, JPG, or PNG files
                  </p>
                  <p className="text-xs text-[#111312]/60 mt-1">
                    Select multiple files at once • Max 25 MB each • Verified by content
                  </p>
                </div>
                <span className="inline-flex items-center gap-1.5 rounded-full bg-[#B8F227] px-5 py-2 text-xs font-bold text-[#111312]">
                  Choose Files
                </span>
                <input
                  type="file"
                  multiple
                  accept=".pdf,image/jpeg,image/png,application/pdf"
                  onChange={handleFilesSelected}
                  className="hidden"
                />
              </label>
            )}

            {items.map((item) => {
              const readyIdx = readyItems.findIndex((r) => r.localId === item.localId);
              const lineQuote = readyIdx >= 0 && quote?.items[readyIdx] ? quote.items[readyIdx] : null;

              return (
                <div
                  key={item.localId}
                  className="bg-white rounded-3xl border border-[#111312]/10 p-5 space-y-4 shadow-sm"
                >
                  <div className="flex items-start gap-3">
                    {item.previewUrl ? (
                      <img
                        src={item.previewUrl}
                        alt={item.file.name}
                        className="w-12 h-12 rounded-xl object-cover border border-[#111312]/10 shrink-0"
                      />
                    ) : (
                      <div className="w-12 h-12 rounded-xl bg-[#143A26]/10 flex items-center justify-center shrink-0">
                        <FileText className="w-6 h-6 text-[#143A26]" />
                      </div>
                    )}

                    <div className="flex-1 min-w-0">
                      <p className="text-sm font-bold text-[#111312] truncate">{item.file.name}</p>
                      <p className="text-xs text-[#111312]/60">
                        {(item.file.size / (1024 * 1024)).toFixed(2)} MB
                        {item.uploadStatus === 'ready' &&
                          ` • ${item.totalPages} ${item.totalPages === 1 ? 'page' : 'pages'}`}
                      </p>

                      {item.uploadStatus === 'uploading' && (
                        <div className="mt-2 space-y-1">
                          <div className="w-full h-1.5 bg-[#FAF9F6] rounded-full overflow-hidden">
                            <div
                              className="h-full bg-[#143A26] transition-all"
                              style={{ width: `${item.progress}%` }}
                            />
                          </div>
                          <p className="text-[11px] text-[#111312]/60">Uploading {item.progress}%</p>
                        </div>
                      )}

                      {item.uploadStatus === 'error' && (
                        <div className="mt-2 flex items-center gap-2 text-xs text-red-600">
                          <span>{item.uploadError}</span>
                          <button
                            type="button"
                            onClick={() => uploadPrimaryFile(item.localId, item.file)}
                            className="inline-flex items-center gap-1 rounded-full bg-[#B8F227] px-3 py-1 text-[11px] font-bold text-[#111312]"
                          >
                            <RotateCcw className="w-3 h-3" />
                            Retry Upload
                          </button>
                        </div>
                      )}
                    </div>

                    <button
                      type="button"
                      onClick={() => removeItem(item.localId)}
                      aria-label="Remove file"
                      className="text-[#111312]/40 hover:text-red-600 p-1.5 rounded-full hover:bg-red-50 transition"
                    >
                      <Trash2 className="w-4 h-4" />
                    </button>
                  </div>

                  {item.uploadStatus === 'ready' && (
                    <div className="space-y-3 pt-3 border-t border-[#111312]/10">
                      <div className="grid grid-cols-2 sm:grid-cols-3 gap-3 text-xs">
                        <label className="block space-y-1 col-span-2 sm:col-span-3">
                          <span className="font-semibold text-[#111312]/75">Print Mode</span>
                          <select
                            value={item.mode}
                            onChange={(e) =>
                              updateItem(item.localId, { mode: e.target.value as PrintMode })
                            }
                            className="w-full rounded-xl border border-[#111312]/15 px-3 py-2 bg-[#FAF9F6]"
                          >
                            <option value="STANDARD">Standard Print</option>
                            <option value="AADHAAR_ID_2UP">Aadhaar / ID (Front &amp; Back on A4)</option>
                            <option value="PASSPORT_GRID">Passport Photo Grid (8 on A4)</option>
                          </select>
                        </label>

                        <label className="block space-y-1">
                          <span className="font-semibold text-[#111312]/75">Copies</span>
                          <input
                            type="number"
                            min={1}
                            max={100}
                            value={item.copies}
                            onChange={(e) =>
                              updateItem(item.localId, {
                                copies: Math.max(1, Math.min(100, Number(e.target.value) || 1)),
                              })
                            }
                            className="w-full rounded-xl border border-[#111312]/15 bg-[#FAF9F6] px-3 py-2"
                          />
                        </label>

                        {item.mode === 'STANDARD' && (
                          <>
                            <label className="block space-y-1">
                              <span className="font-semibold text-[#111312]/75">Color</span>
                              <select
                                value={item.colorMode}
                                onChange={(e) =>
                                  updateItem(item.localId, {
                                    colorMode: e.target.value as ColorMode,
                                  })
                                }
                                className="w-full rounded-xl border border-[#111312]/15 px-3 py-2 bg-[#FAF9F6]"
                              >
                                <option value="BW">Black &amp; White</option>
                                <option value="COLOR">Color</option>
                              </select>
                            </label>

                            <label className="block space-y-1">
                              <span className="font-semibold text-[#111312]/75">Sides</span>
                              <select
                                value={item.sided}
                                onChange={(e) =>
                                  updateItem(item.localId, { sided: e.target.value as Sided })
                                }
                                className="w-full rounded-xl border border-[#111312]/15 px-3 py-2 bg-[#FAF9F6]"
                              >
                                <option value="SINGLE">Single-Sided</option>
                                <option value="DOUBLE">Double-Sided</option>
                              </select>
                            </label>

                            <label className="block space-y-1">
                              <span className="font-semibold text-[#111312]/75">Paper Size</span>
                              <select
                                value={item.paperSize}
                                onChange={(e) =>
                                  updateItem(item.localId, {
                                    paperSize: e.target.value as PaperSize,
                                  })
                                }
                                className="w-full rounded-xl border border-[#111312]/15 px-3 py-2 bg-[#FAF9F6]"
                              >
                                <option value="A4">A4</option>
                                <option value="A3">A3</option>
                                <option value="LETTER">Letter</option>
                              </select>
                            </label>

                            <label className="block space-y-1">
                              <span className="font-semibold text-[#111312]/75">Orientation</span>
                              <select
                                value={item.orientation}
                                onChange={(e) =>
                                  updateItem(item.localId, {
                                    orientation: e.target.value as Orientation,
                                  })
                                }
                                className="w-full rounded-xl border border-[#111312]/15 px-3 py-2 bg-[#FAF9F6]"
                              >
                                <option value="PORTRAIT">Portrait</option>
                                <option value="LANDSCAPE">Landscape</option>
                              </select>
                            </label>

                            <label className="block space-y-1">
                              <span className="font-semibold text-[#111312]/75">Page Range</span>
                              <input
                                type="text"
                                value={item.pageRange}
                                onChange={(e) =>
                                  updateItem(item.localId, { pageRange: e.target.value })
                                }
                                placeholder="all or 1-3,5"
                                className="w-full rounded-xl border border-[#111312]/15 bg-[#FAF9F6] px-3 py-2"
                              />
                            </label>
                          </>
                        )}
                      </div>

                      {item.mode === 'AADHAAR_ID_2UP' && (
                        <div className="rounded-2xl bg-[#FAF9F6] border border-[#111312]/10 p-3.5 space-y-2">
                          <p className="text-xs font-semibold text-[#111312]/75">
                            Back Side (optional — combined with Front onto one A4 page)
                          </p>
                          <input
                            type="file"
                            accept=".pdf,image/jpeg,image/png,application/pdf"
                            onChange={(e) => {
                              const f = e.target.files?.[0];
                              if (f) uploadBackFile(item.localId, f);
                            }}
                            className="block w-full text-xs text-[#111312]/70"
                          />
                          {item.backStatus === 'uploading' && (
                            <p className="text-[11px] text-[#111312]/60">
                              Uploading back side: {item.backProgress}%
                            </p>
                          )}
                          {item.backStatus === 'ready' && item.backFile && (
                            <p className="text-[11px] text-emerald-700 font-medium">
                              Back side ready: {item.backFile.name}
                            </p>
                          )}
                          {item.backStatus === 'error' && (
                            <p className="text-[11px] text-red-600">{item.backError}</p>
                          )}
                        </div>
                      )}

                      {lineQuote && (
                        <div className="flex items-center justify-between text-xs pt-1 text-[#111312]/65">
                          <span>Billable pages: {lineQuote.billablePages}</span>
                          <span className="font-bold text-[#111312]">
                            {formatRupees(lineQuote.lineTotalPaise)}
                          </span>
                        </div>
                      )}
                    </div>
                  )}
                </div>
              );
            })}

            {readyItems.length > 0 && (
              <div className="bg-white rounded-3xl border border-[#111312]/10 p-6 space-y-4 shadow-sm">
                {quoteError ? (
                  <p className="text-sm text-red-600">{quoteError}</p>
                ) : (
                  <>
                    <div className="flex items-center justify-between">
                      <div>
                        <p className="text-xs font-medium text-[#111312]/60">
                          Total Amount (Server Calculated)
                        </p>
                        <p className="font-display text-3xl text-[#111312]">
                          {quoting || !quote ? 'Calculating...' : formatRupees(quote.totalPaise)}
                        </p>
                      </div>
                      <span className="rounded-full bg-[#143A26]/10 px-3 py-1 text-xs font-semibold text-[#143A26]">
                        {readyItems.length} {readyItems.length === 1 ? 'file' : 'files'} ready
                      </span>
                    </div>

                    <div>
                      <label
                        htmlFor="customerName"
                        className="block text-xs font-semibold text-[#111312]/75 mb-1.5"
                      >
                        Your Name (optional, helps at counter)
                      </label>
                      <input
                        id="customerName"
                        type="text"
                        maxLength={100}
                        value={customerName}
                        onChange={(e) => setCustomerName(e.target.value)}
                        placeholder="e.g. Rahul"
                        className="w-full rounded-2xl border border-[#111312]/15 bg-[#FAF9F6] px-3.5 py-2.5 text-sm focus:outline-none focus:ring-2 focus:ring-[#143A26]"
                      />
                    </div>

                    {shop.onlinePaymentEnabled && (
                      <div className="space-y-1.5">
                        <span className="block text-xs font-semibold text-[#111312]/75">
                          Payment Method
                        </span>
                        <div className="grid grid-cols-2 gap-2.5">
                          <button
                            type="button"
                            onClick={() => setPaymentMethod('RAZORPAY')}
                            className={`rounded-full border px-4 py-2.5 text-xs font-bold transition ${
                              paymentMethod === 'RAZORPAY'
                                ? 'border-[#143A26] bg-[#143A26] text-[#B8F227]'
                                : 'border-[#111312]/15 bg-white text-[#111312]/75'
                            }`}
                          >
                            Pay Online • Razorpay Test
                          </button>
                          <button
                            type="button"
                            onClick={() => setPaymentMethod('PAY_AT_COUNTER')}
                            className={`rounded-full border px-4 py-2.5 text-xs font-bold transition ${
                              paymentMethod === 'PAY_AT_COUNTER'
                                ? 'border-[#143A26] bg-[#143A26] text-[#B8F227]'
                                : 'border-[#111312]/15 bg-white text-[#111312]/75'
                            }`}
                          >
                            Pay at Counter • Cash/UPI
                          </button>
                        </div>
                      </div>
                    )}

                    {submitError && (
                      <p role="alert" className="text-xs text-red-600">
                        {submitError}
                      </p>
                    )}

                    <button
                      type="button"
                      onClick={handleSubmitOrder}
                      disabled={
                        submitting ||
                        quoting ||
                        !quote ||
                        items.some((i) => i.uploadStatus === 'uploading')
                      }
                      className="w-full inline-flex items-center justify-center gap-2 rounded-full bg-[#B8F227] px-6 py-4 text-sm font-bold text-[#111312] hover:bg-[#A6E01A] disabled:opacity-60 transition"
                    >
                      {submitting && <Loader2 className="w-4 h-4 animate-spin" />}
                      <span>
                        {submitting
                          ? 'Processing...'
                          : paymentMethod === 'RAZORPAY'
                          ? 'Proceed to Pay Online'
                          : 'Submit & Pay at Counter'}
                      </span>
                      {!submitting && <ArrowRight className="w-4 h-4" />}
                    </button>
                    <p className="text-center text-[11px] text-[#111312]/55">
                      Instant token issued • Files auto-deleted after collection or 24 hours
                    </p>
                  </>
                )}
              </div>
            )}

            <div className="bg-white rounded-3xl border border-[#111312]/10 p-6 space-y-3">
              <h2 className="font-display text-lg uppercase tracking-wide text-[#111312]">
                Print Rates
              </h2>
              <div className="grid grid-cols-2 gap-2.5 text-sm">
                <RateRow label="B/W Single-Sided" value={formatRupees(shop.pricing.bwSinglePaise)} />
                <RateRow label="B/W Double-Sided" value={formatRupees(shop.pricing.bwDoublePaise)} />
                <RateRow label="Color Single-Sided" value={formatRupees(shop.pricing.colorSinglePaise)} />
                <RateRow label="Color Double-Sided" value={formatRupees(shop.pricing.colorDoublePaise)} />
                <RateRow label="Aadhaar / ID (2-Up A4)" value={formatRupees(shop.pricing.aadhaar2upPaise)} />
                <RateRow label="Passport Photo Grid" value={formatRupees(shop.pricing.passportGridPaise)} />
              </div>
            </div>
          </>
        )}
      </main>
    </div>
  );
}

function RateRow({ label, value }: { label: string; value: string }) {
  return (
    <div className="flex items-center justify-between rounded-2xl bg-[#FAF9F6] border border-[#111312]/8 px-3.5 py-2.5">
      <span className="text-xs text-[#111312]/70">{label}</span>
      <span className="font-bold text-[#111312]">{value}</span>
    </div>
  );
}
