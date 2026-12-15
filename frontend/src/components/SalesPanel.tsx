import { useCallback, useEffect, useMemo, useState } from 'react';
import {
  ArrowDownRight,
  ArrowUpRight,
  Banknote,
  Calendar,
  ChevronLeft,
  ChevronRight,
  CreditCard,
  Download,
  Loader2,
  RefreshCw,
  TrendingUp,
} from 'lucide-react';
import { api, formatRupees } from '../lib/api';
import type { DailyRevenuePoint, PeriodCard, SalesOverview } from '../types/api';

function shiftDateString(ymd: string, deltaDays: number): string {
  const [y, m, d] = ymd.split('-').map(Number);
  const dt = new Date(Date.UTC(y, m - 1, d + deltaDays));
  return dt.toISOString().slice(0, 10);
}

function shiftMonthString(ym: string, deltaMonths: number): string {
  const [y, m] = ym.split('-').map(Number);
  const dt = new Date(Date.UTC(y, m - 1 + deltaMonths, 1));
  return dt.toISOString().slice(0, 7);
}

export function SalesPanel() {
  const [mode, setMode] = useState<'week' | 'month'>('week');
  const [period, setPeriod] = useState<string>('');
  const [data, setData] = useState<SalesOverview | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [exporting, setExporting] = useState(false);
  const [selectedDay, setSelectedDay] = useState<DailyRevenuePoint | null>(null);

  const loadSales = useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      const overview = await api.getSalesOverview(mode, period || undefined);
      setData(overview);
      setSelectedDay(null);
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Failed to load sales report');
    } finally {
      setLoading(false);
    }
  }, [mode, period]);

  useEffect(() => {
    loadSales();
  }, [loadSales]);

  async function handleExportCsv() {
    if (exporting) return;
    setExporting(true);
    setError(null);
    try {
      await api.downloadSalesCsv(mode, period || data?.selectedPeriod);
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Unable to export CSV');
    } finally {
      setExporting(false);
    }
  }

  function handleModeChange(nextMode: 'week' | 'month') {
    if (nextMode === mode) return;
    setMode(nextMode);
    setPeriod('');
  }

  function handleShiftPeriod(dir: -1 | 1) {
    if (!data) return;
    if (mode === 'week') {
      setPeriod(shiftDateString(data.selectedPeriod, dir * 7));
    } else {
      setPeriod(shiftMonthString(data.selectedPeriod, dir));
    }
  }

  const maxDailyPaise = useMemo(() => {
    if (!data) return 100;
    const peak = data.dailySeries.reduce((m, d) => Math.max(m, Math.max(0, d.netPaise)), 0);
    return peak > 0 ? peak : 100;
  }, [data]);

  if (loading && !data) {
    return (
      <div className="bg-white rounded-3xl border border-[#111312]/10 p-12 flex flex-col items-center gap-3">
        <Loader2 className="w-7 h-7 animate-spin text-[#143A26]" />
        <p className="text-sm text-[#111312]/60">Calculating sales in Asia/Kolkata (IST)...</p>
      </div>
    );
  }

  if (error && !data) {
    return (
      <div className="bg-white rounded-3xl border border-[#111312]/10 p-10 text-center space-y-4">
        <p className="text-sm text-red-600">{error}</p>
        <button
          type="button"
          onClick={loadSales}
          className="inline-flex items-center gap-2 rounded-full bg-[#B8F227] px-5 py-2.5 text-xs font-bold text-[#111312]"
        >
          <RefreshCw className="w-4 h-4" />
          Retry Sales Report
        </button>
      </div>
    );
  }

  if (!data) return null;

  return (
    <div className="space-y-6">
      {error && (
        <div
          role="alert"
          className="rounded-2xl bg-red-50 border border-red-200 px-4 py-3 text-sm text-red-700"
        >
          {error}
        </div>
      )}

      {/* 1. Three Cards: Today, This Week, This Month */}
      <div className="grid gap-4 md:grid-cols-3">
        <SalesSummaryCard card={data.today} highlight={false} comparisonNoun="yesterday" />
        <SalesSummaryCard card={data.thisWeek} highlight={false} comparisonNoun="last week" />
        <SalesSummaryCard card={data.thisMonth} highlight comparisonNoun="last month" />
      </div>

      {/* 2. Period Controls, Toggle & CSV Export */}
      <div className="bg-white rounded-3xl border border-[#111312]/10 p-5 sm:p-6 space-y-5 shadow-sm">
        <div className="flex flex-wrap items-center justify-between gap-3">
          <div>
            <span className="inline-block rounded-full bg-[#143A26]/10 px-3 py-1 text-[11px] font-semibold uppercase tracking-wider text-[#143A26]">
              India Time (IST) • Mon–Sun Weeks
            </span>
            <h2 className="mt-2 font-display text-2xl sm:text-3xl uppercase tracking-wide text-[#111312]">
              {data.periodLabel}
            </h2>
          </div>

          <div className="flex flex-wrap items-center gap-2">
            {/* Week / Month Toggle */}
            <div className="inline-flex rounded-full bg-[#FAF9F6] p-1 border border-[#111312]/10">
              <button
                type="button"
                onClick={() => handleModeChange('week')}
                className={`rounded-full px-4 py-1.5 text-xs font-bold transition ${
                  mode === 'week'
                    ? 'bg-[#143A26] text-[#B8F227]'
                    : 'text-[#111312]/70 hover:text-[#111312]'
                }`}
              >
                Week
              </button>
              <button
                type="button"
                onClick={() => handleModeChange('month')}
                className={`rounded-full px-4 py-1.5 text-xs font-bold transition ${
                  mode === 'month'
                    ? 'bg-[#143A26] text-[#B8F227]'
                    : 'text-[#111312]/70 hover:text-[#111312]'
                }`}
              >
                Month
              </button>
            </div>

            {/* Period Navigator */}
            <div className="inline-flex items-center gap-1.5 rounded-full border border-[#111312]/15 bg-[#FAF9F6] px-2 py-1">
              <button
                type="button"
                aria-label="Previous period"
                onClick={() => handleShiftPeriod(-1)}
                className="rounded-full p-1.5 hover:bg-white transition"
              >
                <ChevronLeft className="w-4 h-4" />
              </button>
              <label className="inline-flex items-center gap-1.5 text-xs font-semibold px-1">
                <Calendar className="w-3.5 h-3.5 text-[#143A26]" />
                {mode === 'week' ? (
                  <input
                    type="date"
                    aria-label="Select week"
                    value={data.selectedPeriod}
                    onChange={(e) => setPeriod(e.target.value)}
                    className="bg-transparent text-xs font-semibold focus:outline-none"
                  />
                ) : (
                  <input
                    type="month"
                    aria-label="Select month"
                    value={data.selectedPeriod}
                    onChange={(e) => setPeriod(e.target.value)}
                    className="bg-transparent text-xs font-semibold focus:outline-none"
                  />
                )}
              </label>
              <button
                type="button"
                aria-label="Next period"
                onClick={() => handleShiftPeriod(1)}
                className="rounded-full p-1.5 hover:bg-white transition"
              >
                <ChevronRight className="w-4 h-4" />
              </button>
            </div>

            {/* CSV Export */}
            <button
              type="button"
              onClick={handleExportCsv}
              disabled={exporting}
              className="inline-flex items-center gap-2 rounded-full bg-[#B8F227] px-4 py-2 text-xs font-bold text-[#111312] hover:bg-[#A6E01A] disabled:opacity-60 transition"
            >
              {exporting ? (
                <Loader2 className="w-3.5 h-3.5 animate-spin" />
              ) : (
                <Download className="w-3.5 h-3.5" />
              )}
              <span>Export CSV</span>
            </button>
          </div>
        </div>

        {/* Counter vs Online Totals for Selected Period */}
        <div className="grid gap-3 sm:grid-cols-3">
          <div className="rounded-2xl bg-[#FAF9F6] border border-[#111312]/10 p-4 flex items-center justify-between">
            <div>
              <p className="text-[11px] font-semibold uppercase tracking-wider text-[#111312]/60">
                Cash / Counter
              </p>
              <p className="font-display text-2xl text-[#111312] mt-0.5">
                {formatRupees(data.selectedSummary.counterPaise)}
              </p>
            </div>
            <div className="h-10 w-10 rounded-xl bg-[#143A26]/10 text-[#143A26] flex items-center justify-center">
              <Banknote className="w-5 h-5" />
            </div>
          </div>

          <div className="rounded-2xl bg-[#FAF9F6] border border-[#111312]/10 p-4 flex items-center justify-between">
            <div>
              <p className="text-[11px] font-semibold uppercase tracking-wider text-[#111312]/60">
                Online (Razorpay)
              </p>
              <p className="font-display text-2xl text-[#111312] mt-0.5">
                {formatRupees(data.selectedSummary.onlinePaise)}
              </p>
            </div>
            <div className="h-10 w-10 rounded-xl bg-[#143A26]/10 text-[#143A26] flex items-center justify-center">
              <CreditCard className="w-5 h-5" />
            </div>
          </div>

          <div className="rounded-2xl bg-[#143A26] text-white p-4 flex items-center justify-between">
            <div>
              <p className="text-[11px] font-semibold uppercase tracking-wider text-white/70">
                Net Period Revenue
              </p>
              <p className="font-display text-2xl text-[#B8F227] mt-0.5">
                {formatRupees(data.selectedSummary.netRevenuePaise)}
              </p>
              {data.selectedSummary.refundedPaise > 0 && (
                <p className="text-[11px] text-white/75 mt-0.5">
                  Refunds subtracted: {formatRupees(data.selectedSummary.refundedPaise)}
                </p>
              )}
            </div>
            <div className="h-10 w-10 rounded-xl bg-white/10 text-[#B8F227] flex items-center justify-center">
              <TrendingUp className="w-5 h-5" />
            </div>
          </div>
        </div>

        {/* Daily Revenue Bar Chart */}
        <div className="rounded-2xl bg-[#FAF9F6] border border-[#111312]/10 p-4 sm:p-5 space-y-4">
          <div className="flex flex-wrap items-center justify-between gap-2">
            <h3 className="text-xs font-bold uppercase tracking-wider text-[#111312]/70">
              Daily Revenue ({mode === 'week' ? 'Mon–Sun' : 'Day of Month'})
            </h3>
            {selectedDay ? (
              <div className="text-xs font-medium text-[#111312] bg-white rounded-full px-3 py-1 border border-[#111312]/10">
                <span className="font-bold">{selectedDay.date}:</span>{' '}
                {formatRupees(selectedDay.netPaise)} ({selectedDay.orderCount}{' '}
                {selectedDay.orderCount === 1 ? 'order' : 'orders'}) • Online{' '}
                {formatRupees(selectedDay.onlinePaise)} • Counter{' '}
                {formatRupees(selectedDay.counterPaise)}
              </div>
            ) : (
              <span className="text-[11px] text-[#111312]/55">
                Tap or hover a bar to inspect day breakdown
              </span>
            )}
          </div>

          <div
            className="flex items-end gap-1 sm:gap-2 h-44 pt-4 overflow-x-auto"
            role="img"
            aria-label="Daily revenue bar chart"
          >
            {data.dailySeries.map((pt) => {
              const ratio = Math.max(0, pt.netPaise) / maxDailyPaise;
              const heightPct = pt.netPaise > 0 ? Math.max(8, Math.round(ratio * 100)) : 3;
              const isSelected = selectedDay?.date === pt.date;
              return (
                <button
                  key={pt.date}
                  type="button"
                  onClick={() => setSelectedDay(pt)}
                  onMouseEnter={() => setSelectedDay(pt)}
                  title={`${pt.date}: ${formatRupees(pt.netPaise)} (${pt.orderCount} orders)`}
                  className="flex-1 min-w-[18px] h-full flex flex-col items-center justify-end group focus:outline-none"
                >
                  <div className="w-full flex-1 flex items-end justify-center">
                    <div
                      style={{ height: `${heightPct}%` }}
                      className={`w-full max-w-[34px] rounded-t-lg transition-all ${
                        pt.netPaise <= 0
                          ? 'bg-[#111312]/10'
                          : isSelected
                          ? 'bg-[#B8F227] ring-2 ring-[#143A26]'
                          : 'bg-[#143A26] group-hover:bg-[#B8F227]'
                      }`}
                    />
                  </div>
                  <span className="mt-1.5 text-[10px] font-medium text-[#111312]/60 whitespace-nowrap">
                    {pt.label}
                  </span>
                </button>
              );
            })}
          </div>
        </div>
      </div>

      {/* 3. Recent Orders Table */}
      <div className="bg-white rounded-3xl border border-[#111312]/10 p-5 sm:p-6 space-y-4 shadow-sm">
        <div className="flex flex-wrap items-center justify-between gap-2">
          <h3 className="font-display text-xl uppercase tracking-wide text-[#111312]">
            ORDERS IN THIS PERIOD ({data.orders.length})
          </h3>
          <span className="text-xs text-[#111312]/60">
            Excludes unpaid &amp; uncollected counter orders
          </span>
        </div>

        {data.orders.length === 0 ? (
          <div className="rounded-2xl bg-[#FAF9F6] border border-[#111312]/10 p-8 text-center space-y-1">
            <p className="text-sm font-semibold text-[#111312]">No paid orders in this period</p>
            <p className="text-xs text-[#111312]/60">
              Paid online orders and counter orders marked as paid appear here automatically.
            </p>
          </div>
        ) : (
          <div className="overflow-x-auto">
            <table className="w-full text-left text-xs">
              <thead>
                <tr className="border-b border-[#111312]/10 text-[11px] uppercase tracking-wider text-[#111312]/55">
                  <th className="py-2.5 pr-4 font-semibold">Date (IST)</th>
                  <th className="py-2.5 pr-4 font-semibold">Token</th>
                  <th className="py-2.5 pr-4 font-semibold">Amount</th>
                  <th className="py-2.5 pr-4 font-semibold">Payment Method</th>
                  <th className="py-2.5 font-semibold">Status</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-[#111312]/10">
                {data.orders.map((row) => (
                  <tr key={row.id} className="hover:bg-[#FAF9F6]/70">
                    <td className="py-3 pr-4 whitespace-nowrap text-[#111312]/75">{row.dateIst}</td>
                    <td className="py-3 pr-4 whitespace-nowrap">
                      <span className="rounded-lg bg-[#143A26] px-2.5 py-1 font-display text-xs tracking-wider text-[#B8F227]">
                        {row.tokenNumber}
                      </span>
                    </td>
                    <td className="py-3 pr-4 whitespace-nowrap font-bold text-[#111312]">
                      {formatRupees(row.netPaise)}
                      {row.refundedPaise > 0 && (
                        <span className="ml-1.5 text-[10px] font-medium text-red-600">
                          (Refunded {formatRupees(row.refundedPaise)})
                        </span>
                      )}
                    </td>
                    <td className="py-3 pr-4 whitespace-nowrap text-[#111312]/80">
                      {row.paymentMethod === 'PAY_AT_COUNTER' ? 'Pay at Counter' : 'Razorpay Online'}
                    </td>
                    <td className="py-3 whitespace-nowrap">
                      <span className="rounded-full bg-[#FAF9F6] border border-[#111312]/15 px-2.5 py-0.5 text-[11px] font-semibold text-[#111312]">
                        {row.status} • {row.paymentStatus}
                      </span>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </div>
    </div>
  );
}

function SalesSummaryCard({
  card,
  highlight,
  comparisonNoun,
}: {
  card: PeriodCard;
  highlight: boolean;
  comparisonNoun: string;
}) {
  const positive = card.deltaPercent !== null && card.deltaPercent >= 0;

  return (
    <div
      className={`rounded-3xl p-6 border space-y-3 ${
        highlight
          ? 'bg-[#143A26] text-white border-[#143A26]'
          : 'bg-white text-[#111312] border-[#111312]/10 shadow-sm'
      }`}
    >
      <div className="flex items-center justify-between gap-2">
        <span
          className={`text-xs font-bold uppercase tracking-wider ${
            highlight ? 'text-[#B8F227]' : 'text-[#143A26]'
          }`}
        >
          {card.label}
        </span>
        <span
          className={`rounded-full px-2.5 py-0.5 text-[11px] font-semibold ${
            highlight ? 'bg-white/10 text-white' : 'bg-[#FAF9F6] text-[#111312]/70'
          }`}
        >
          {card.orderCount} {card.orderCount === 1 ? 'order' : 'orders'}
        </span>
      </div>

      <p className="font-display text-4xl tracking-wide">
        {formatRupees(card.netRevenuePaise)}
      </p>

      <div className="flex flex-wrap items-center justify-between gap-2 text-xs">
        {card.deltaPercent === null ? (
          <span className={highlight ? 'text-white/75' : 'text-[#111312]/60'}>
            No prior {comparisonNoun} data ({card.comparedDays}d)
          </span>
        ) : (
          <span
            className={`inline-flex items-center gap-1 font-semibold ${
              positive
                ? highlight
                  ? 'text-[#B8F227]'
                  : 'text-emerald-700'
                : 'text-red-500'
            }`}
          >
            {positive ? (
              <ArrowUpRight className="w-3.5 h-3.5" />
            ) : (
              <ArrowDownRight className="w-3.5 h-3.5" />
            )}
            {positive ? '+' : ''}
            {card.deltaPercent}% vs {comparisonNoun} ({card.comparedDays}d)
          </span>
        )}
      </div>

      <div
        className={`pt-2 border-t text-[11px] flex justify-between ${
          highlight ? 'border-white/15 text-white/75' : 'border-[#111312]/10 text-[#111312]/60'
        }`}
      >
        <span>Online: {formatRupees(card.onlinePaise)}</span>
        <span>Counter: {formatRupees(card.counterPaise)}</span>
      </div>
    </div>
  );
}
