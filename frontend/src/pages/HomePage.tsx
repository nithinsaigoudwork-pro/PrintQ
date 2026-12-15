import { FormEvent, useEffect, useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import {
  ArrowRight,
  Bell,
  ChevronDown,
  CreditCard,
  FileText,
  Lock,
  Menu,
  Printer,
  QrCode,
  Radio,
  SlidersHorizontal,
  Sparkles,
  Upload,
  X,
} from 'lucide-react';
import { OfflineBanner } from '../components/OfflineBanner';
import { PublicImage } from '../components/PublicImage';

const FAQS = [
  {
    q: 'Which files can I upload?',
    a: 'You can upload PDF, JPG, and PNG files up to 25 MB each. Every file is verified by its actual file contents on the server before it reaches the shop.',
  },
  {
    q: 'Do I need an account?',
    a: 'No. Customers order as guests—just open the print shop’s short link or scan its QR code, upload your files, and track your job live with a token number.',
  },
  {
    q: 'When are my files deleted?',
    a: 'Your uploaded and print-ready files are deleted automatically as soon as your order is marked Collected or Cancelled. Any remaining files are purged automatically after 24 hours.',
  },
  {
    q: 'How do I pay?',
    a: 'You can pay online via Razorpay Checkout (when enabled by the shop) or choose Pay at Counter when collecting your prints.',
  },
];

export default function HomePage() {
  const navigate = useNavigate();
  const [mobileMenuOpen, setMobileMenuOpen] = useState(false);
  const [shopModalOpen, setShopModalOpen] = useState(false);
  const [shopSlug, setShopSlug] = useState('');
  const [openFaq, setOpenFaq] = useState<number | null>(0);

  useEffect(() => {
    if (!shopModalOpen) return;
    const onKeyDown = (e: KeyboardEvent) => {
      if (e.key === 'Escape') setShopModalOpen(false);
    };
    window.addEventListener('keydown', onKeyDown);
    return () => window.removeEventListener('keydown', onKeyDown);
  }, [shopModalOpen]);

  function handleOpenShop(e: FormEvent) {
    e.preventDefault();
    const cleaned = shopSlug.trim().toLowerCase();
    if (!cleaned) return;
    setShopModalOpen(false);
    navigate(`/s/${encodeURIComponent(cleaned)}`);
  }

  return (
    <div className="min-h-screen flex flex-col bg-[#FAF9F6] text-[#111312] font-sans">
      <OfflineBanner />

      {/* 1. NAVBAR */}
      <header className="sticky top-0 z-40 border-b border-[#111312]/10 bg-[#FAF9F6]/85 backdrop-blur-md">
        <div className="mx-auto flex max-w-6xl items-center justify-between px-4 py-4 sm:px-6 lg:px-8">
          <a
            href="#"
            className="font-display text-2xl sm:text-3xl uppercase tracking-wider text-[#111312]"
          >
            PRINTQ
          </a>

          <nav className="hidden md:flex items-center gap-8 text-sm font-medium text-[#111312]/80">
            <a href="#features" className="hover:text-[#143A26] transition">
              Features
            </a>
            <a href="#how-it-works" className="hover:text-[#143A26] transition">
              How It Works
            </a>
            <a href="#faq" className="hover:text-[#143A26] transition">
              FAQ
            </a>
            <Link to="/auth" className="hover:text-[#143A26] transition">
              Shop Login
            </Link>
          </nav>

          <div className="hidden md:flex items-center gap-3">
            <button
              type="button"
              onClick={() => setShopModalOpen(true)}
              className="rounded-full bg-[#B8F227] px-5 py-2.5 text-sm font-semibold text-[#111312] shadow-sm hover:bg-[#A6E01A] transition"
            >
              Print Now
            </button>
          </div>

          <button
            type="button"
            aria-label={mobileMenuOpen ? 'Close menu' : 'Open menu'}
            onClick={() => setMobileMenuOpen((v) => !v)}
            className="md:hidden inline-flex items-center justify-center rounded-full border border-[#111312]/15 bg-white p-2.5 text-[#111312]"
          >
            {mobileMenuOpen ? <X className="h-5 w-5" /> : <Menu className="h-5 w-5" />}
          </button>
        </div>

        {mobileMenuOpen && (
          <div className="md:hidden border-t border-[#111312]/10 bg-[#FAF9F6] px-4 py-5 space-y-3">
            <a
              href="#features"
              onClick={() => setMobileMenuOpen(false)}
              className="block rounded-xl px-3 py-2 text-sm font-medium text-[#111312] hover:bg-black/5"
            >
              Features
            </a>
            <a
              href="#how-it-works"
              onClick={() => setMobileMenuOpen(false)}
              className="block rounded-xl px-3 py-2 text-sm font-medium text-[#111312] hover:bg-black/5"
            >
              How It Works
            </a>
            <a
              href="#faq"
              onClick={() => setMobileMenuOpen(false)}
              className="block rounded-xl px-3 py-2 text-sm font-medium text-[#111312] hover:bg-black/5"
            >
              FAQ
            </a>
            <Link
              to="/auth"
              onClick={() => setMobileMenuOpen(false)}
              className="block rounded-xl px-3 py-2 text-sm font-medium text-[#111312] hover:bg-black/5"
            >
              Shop Login
            </Link>
            <button
              type="button"
              onClick={() => {
                setMobileMenuOpen(false);
                setShopModalOpen(true);
              }}
              className="w-full rounded-full bg-[#B8F227] px-5 py-3 text-sm font-semibold text-[#111312] hover:bg-[#A6E01A] transition"
            >
              Print Now
            </button>
          </div>
        )}
      </header>

      <main className="flex-1">
        {/* 2. HERO (pink-to-lavender gradient) */}
        <section className="relative overflow-hidden bg-gradient-to-br from-[#FDE2F3] via-[#F4E3FC] to-[#E6DCFF] py-16 sm:py-24 lg:py-28">
          <div className="mx-auto max-w-5xl px-4 text-center sm:px-6 lg:px-8">
            <span className="inline-flex items-center gap-2 rounded-full bg-[#143A26] px-4 py-1.5 text-xs font-semibold uppercase tracking-wider text-[#B8F227]">
              <QrCode className="h-3.5 w-3.5" />
              No WhatsApp • No Email • Guest Friendly
            </span>

            <h1 className="mt-6 font-display text-5xl leading-[0.98] tracking-wide uppercase text-[#111312] sm:text-7xl lg:text-8xl">
              PRINT WITHOUT THE QUEUE
            </h1>

            <p className="mx-auto mt-6 max-w-2xl text-base leading-relaxed text-[#111312]/75 sm:text-lg">
              Upload your file, choose your settings and collect it from your print shop with a token number.
            </p>

            <div className="mt-9 flex flex-col sm:flex-row items-center justify-center gap-3.5">
              <button
                type="button"
                onClick={() => setShopModalOpen(true)}
                className="w-full sm:w-auto inline-flex items-center justify-center gap-2 rounded-full bg-[#B8F227] px-8 py-4 text-sm font-bold text-[#111312] shadow-sm hover:bg-[#A6E01A] transition"
              >
                Start Printing
                <ArrowRight className="h-4 w-4" />
              </button>
              <a
                href="#how-it-works"
                className="w-full sm:w-auto inline-flex items-center justify-center rounded-full border border-[#143A26]/25 bg-white/75 px-8 py-4 text-sm font-semibold text-[#143A26] backdrop-blur-sm hover:bg-white transition"
              >
                See How It Works
              </a>
            </div>
          </div>
        </section>

        {/* 3. THREE FEATURE CARDS */}
        <section id="features" className="py-16 sm:py-24">
          <div className="mx-auto max-w-6xl px-4 sm:px-6 lg:px-8">
            <div className="grid gap-6 md:grid-cols-3">
              <FeatureCard
                icon={<Upload className="h-6 w-6 text-[#B8F227]" />}
                title="Easy Upload"
                description="Send multiple PDF, JPG, or PNG files up to 25 MB each straight from your phone browser with live upload progress."
              />
              <FeatureCard
                icon={<SlidersHorizontal className="h-6 w-6 text-[#B8F227]" />}
                title="Your Print Settings"
                description="Pick copies, B/W or colour, single or double-sided, paper size, orientation, and exact page ranges before you pay."
              />
              <FeatureCard
                icon={<Radio className="h-6 w-6 text-[#B8F227]" />}
                title="Live Order Status"
                description="Get an instant token number and watch your job move from Received to Printing, Ready, and Collected in real time."
              />
            </div>
          </div>
        </section>

        {/* 4. THREE LARGE IMAGE BLOCKS */}
        <section className="pb-16 sm:pb-24">
          <div className="mx-auto max-w-6xl space-y-10 px-4 sm:px-6 lg:space-y-16 lg:px-8">
            <ImageShowcaseBlock
              eyebrow="Direct Link & QR"
              title="No more WhatsApp files"
              body="Stop scrolling through shop chats or forwarding personal PDFs to strangers' phones. Scan the counter QR code, drop your documents, and keep your contact details private."
              filename="no-whatsapp.jpg"
              imageLabel="Customer scanning shop QR code"
              imageAlt="Customer sending print files directly through PrintQ without WhatsApp"
            />

            <ImageShowcaseBlock
              eyebrow="Built-in A4 Layouts"
              title="ID cards and photo grids made simple"
              body="Need Aadhaar or ID front and back on one A4 sheet, or a neat 8-photo passport grid? PrintQ composes the print-ready A4 layout automatically so the shop prints with one click."
              filename="id-and-passport.jpg"
              imageLabel="Aadhaar 2-up & passport photo grid preview"
              imageAlt="Aadhaar ID front-and-back and passport photo grid print layouts"
              reverse
            />

            <ImageShowcaseBlock
              eyebrow="Built for Counters"
              title="A clear queue for shopkeepers"
              body="Every incoming job lands in one calm, numbered queue with chime alerts, ready-to-print files, and automatic cleanup after collection."
              filename="shop-queue.jpg"
              imageLabel="Print shop live order queue"
              imageAlt="Shopkeeper managing print jobs from the PrintQ queue"
            />
          </div>
        </section>

        {/* 5. HOW IT WORKS + PHONE MOCKUP */}
        <section id="how-it-works" className="bg-white py-16 sm:py-24 border-y border-[#111312]/10">
          <div className="mx-auto max-w-6xl px-4 sm:px-6 lg:px-8">
            <div className="grid items-center gap-12 lg:grid-cols-12">
              <div className="lg:col-span-6 space-y-8">
                <div>
                  <span className="inline-block rounded-full bg-[#143A26]/10 px-3.5 py-1 text-xs font-semibold uppercase tracking-wider text-[#143A26]">
                    Three Simple Steps
                  </span>
                  <h2 className="mt-4 font-display text-4xl uppercase tracking-wide text-[#111312] sm:text-5xl">
                    HOW IT WORKS
                  </h2>
                </div>

                <div className="space-y-6">
                  <StepItem
                    num="01"
                    text="Open the shop's link or scan its QR code"
                  />
                  <StepItem
                    num="02"
                    text="Upload files and choose copies, colour and sides"
                  />
                  <StepItem
                    num="03"
                    text="Get a token, track the status, pay and collect at the shop"
                  />
                </div>

                <div className="pt-2">
                  <button
                    type="button"
                    onClick={() => setShopModalOpen(true)}
                    className="inline-flex items-center gap-2 rounded-full bg-[#B8F227] px-7 py-3.5 text-sm font-bold text-[#111312] hover:bg-[#A6E01A] transition"
                  >
                    Start Printing
                    <ArrowRight className="h-4 w-4" />
                  </button>
                </div>
              </div>

              {/* Phone Mockup of PrintQ Order Screen */}
              <div className="lg:col-span-6 flex justify-center">
                <div className="w-full max-w-[330px] rounded-[2.75rem] border-[10px] border-[#111312] bg-[#FAF9F6] p-4 shadow-2xl">
                  <div className="mx-auto mb-4 h-1.5 w-16 rounded-full bg-[#111312]/20" />

                  <div className="space-y-3.5">
                    <div className="flex items-center justify-between rounded-2xl bg-white p-3.5 border border-[#111312]/10">
                      <div>
                        <p className="text-xs font-bold text-[#111312]">PRINTQ</p>
                        <p className="text-[11px] text-[#111312]/60">/s/local-print-shop</p>
                      </div>
                      <span className="rounded-full bg-[#143A26] px-2.5 py-0.5 text-[10px] font-semibold text-[#B8F227]">
                        Open Now
                      </span>
                    </div>

                    <div className="rounded-2xl bg-white p-3.5 border border-[#111312]/10 space-y-3">
                      <div className="flex items-center gap-2.5">
                        <div className="flex h-9 w-9 items-center justify-center rounded-xl bg-[#143A26]/10 text-[#143A26]">
                          <FileText className="h-4 w-4" />
                        </div>
                        <div className="min-w-0 flex-1">
                          <p className="truncate text-xs font-semibold text-[#111312]">
                            semester-notes.pdf
                          </p>
                          <p className="text-[10px] text-[#111312]/60">12 pages • Verified PDF</p>
                        </div>
                      </div>

                      <div className="grid grid-cols-2 gap-2 text-[10px]">
                        <div className="rounded-lg bg-[#FAF9F6] px-2.5 py-1.5 border border-[#111312]/10">
                          <span className="text-[#111312]/50 block">Color</span>
                          <span className="font-semibold text-[#111312]">Black &amp; White</span>
                        </div>
                        <div className="rounded-lg bg-[#FAF9F6] px-2.5 py-1.5 border border-[#111312]/10">
                          <span className="text-[#111312]/50 block">Sides</span>
                          <span className="font-semibold text-[#111312]">Double-Sided</span>
                        </div>
                        <div className="rounded-lg bg-[#FAF9F6] px-2.5 py-1.5 border border-[#111312]/10">
                          <span className="text-[#111312]/50 block">Pages</span>
                          <span className="font-semibold text-[#111312]">1-12 • 2 copies</span>
                        </div>
                        <div className="rounded-lg bg-[#FAF9F6] px-2.5 py-1.5 border border-[#111312]/10">
                          <span className="text-[#111312]/50 block">Paper</span>
                          <span className="font-semibold text-[#111312]">A4 Portrait</span>
                        </div>
                      </div>
                    </div>

                    <div className="rounded-2xl bg-[#143A26] p-4 text-white space-y-3">
                      <div className="flex items-center justify-between">
                        <div>
                          <p className="text-[10px] uppercase tracking-wider text-white/70">
                            Ready to Submit
                          </p>
                          <p className="text-lg font-bold text-white">Token Issued Instantly</p>
                        </div>
                        <Printer className="h-5 w-5 text-[#B8F227]" />
                      </div>
                      <button
                        type="button"
                        onClick={() => setShopModalOpen(true)}
                        className="w-full rounded-full bg-[#B8F227] py-2.5 text-xs font-bold text-[#111312] hover:bg-[#A6E01A] transition"
                      >
                        Try With a Shop Code
                      </button>
                    </div>
                  </div>
                </div>
              </div>
            </div>
          </div>
        </section>

        {/* 6. FOR PRINT SHOPS */}
        <section id="for-shops" className="py-16 sm:py-24">
          <div className="mx-auto max-w-6xl px-4 sm:px-6 lg:px-8">
            <div className="rounded-3xl bg-[#143A26] p-8 sm:p-12 lg:p-16 text-white">
              <div className="grid gap-10 lg:grid-cols-12 lg:items-center">
                <div className="lg:col-span-5 space-y-5">
                  <span className="inline-block rounded-full bg-white/10 px-3.5 py-1 text-xs font-semibold uppercase tracking-wider text-[#B8F227]">
                    For Print Shops
                  </span>
                  <h2 className="font-display text-4xl uppercase tracking-wide sm:text-5xl">
                    BUILT FOR BUSY COUNTERS
                  </h2>
                  <p className="text-sm sm:text-base leading-relaxed text-white/80">
                    Run your shop queue from any browser—set your own per-page pricing, connect your Razorpay account or take counter payments, and keep customer IDs off your chat history.
                  </p>
                  <div className="pt-2">
                    <Link
                      to="/auth"
                      className="inline-flex items-center gap-2 rounded-full bg-[#B8F227] px-7 py-3.5 text-sm font-bold text-[#111312] hover:bg-[#A6E01A] transition"
                    >
                      Open Shop Dashboard
                      <ArrowRight className="h-4 w-4" />
                    </Link>
                  </div>
                </div>

                <div className="lg:col-span-7 grid gap-4 sm:grid-cols-2">
                  <ShopBenefit
                    icon={<Bell className="h-5 w-5 text-[#B8F227]" />}
                    title="Live Queue & Sound Alert"
                    text="New orders appear instantly with an optional chime so you never miss a customer job."
                  />
                  <ShopBenefit
                    icon={<Sparkles className="h-5 w-5 text-[#B8F227]" />}
                    title="Print-Ready ID & Photo PDFs"
                    text="Aadhaar 2-up and passport photo grids arrive already arranged on A4."
                  />
                  <ShopBenefit
                    icon={<CreditCard className="h-5 w-5 text-[#B8F227]" />}
                    title="Your Own Razorpay Account"
                    text="Accept online payments or Pay at Counter, with automatic refunds on cancellations."
                  />
                  <ShopBenefit
                    icon={<Lock className="h-5 w-5 text-[#B8F227]" />}
                    title="Zero Manual Cleanup"
                    text="Files delete automatically after collection or 24 hours, protecting customer privacy."
                  />
                </div>
              </div>
            </div>
          </div>
        </section>

        {/* 7. FAQ */}
        <section id="faq" className="py-16 sm:py-24 bg-white border-t border-[#111312]/10">
          <div className="mx-auto max-w-3xl px-4 sm:px-6 lg:px-8">
            <div className="text-center space-y-3 mb-12">
              <span className="inline-block rounded-full bg-[#143A26]/10 px-3.5 py-1 text-xs font-semibold uppercase tracking-wider text-[#143A26]">
                Common Questions
              </span>
              <h2 className="font-display text-4xl uppercase tracking-wide text-[#111312] sm:text-5xl">
                FREQUENTLY ASKED QUESTIONS
              </h2>
            </div>

            <div className="space-y-3">
              {FAQS.map((item, idx) => {
                const isOpen = openFaq === idx;
                return (
                  <div
                    key={item.q}
                    className="rounded-2xl border border-[#111312]/12 bg-[#FAF9F6] overflow-hidden"
                  >
                    <button
                      type="button"
                      aria-expanded={isOpen}
                      onClick={() => setOpenFaq(isOpen ? null : idx)}
                      className="flex w-full items-center justify-between px-6 py-5 text-left"
                    >
                      <span className="text-base font-semibold text-[#111312]">{item.q}</span>
                      <ChevronDown
                        className={`h-5 w-5 shrink-0 text-[#143A26] transition-transform ${
                          isOpen ? 'rotate-180' : ''
                        }`}
                      />
                    </button>
                    {isOpen && (
                      <div className="px-6 pb-5 text-sm leading-relaxed text-[#111312]/75">
                        {item.a}
                      </div>
                    )}
                  </div>
                );
              })}
            </div>
          </div>
        </section>

        {/* 8. CLOSING CALL TO ACTION */}
        <section className="bg-gradient-to-br from-[#FDE2F3] via-[#F3E2FC] to-[#E6DCFF] py-16 sm:py-24">
          <div className="mx-auto max-w-4xl px-4 text-center sm:px-6 lg:px-8 space-y-6">
            <h2 className="font-display text-5xl uppercase tracking-wide text-[#111312] sm:text-7xl">
              SKIP THE LINE TODAY
            </h2>
            <p className="mx-auto max-w-xl text-base text-[#111312]/75">
              Send your files ahead from anywhere and walk up to the counter only when your token is ready.
            </p>
            <div className="flex flex-col sm:flex-row items-center justify-center gap-3.5 pt-2">
              <button
                type="button"
                onClick={() => setShopModalOpen(true)}
                className="w-full sm:w-auto inline-flex items-center justify-center gap-2 rounded-full bg-[#B8F227] px-8 py-4 text-sm font-bold text-[#111312] shadow-sm hover:bg-[#A6E01A] transition"
              >
                Start Printing
                <ArrowRight className="h-4 w-4" />
              </button>
              <Link
                to="/auth"
                className="w-full sm:w-auto inline-flex items-center justify-center rounded-full border border-[#143A26]/25 bg-white/80 px-8 py-4 text-sm font-semibold text-[#143A26] hover:bg-white transition"
              >
                Register Your Print Shop
              </Link>
            </div>
          </div>
        </section>
      </main>

      {/* 9. FOOTER (near-black) */}
      <footer className="bg-[#111312] text-white py-14 sm:py-16">
        <div className="mx-auto max-w-6xl px-4 sm:px-6 lg:px-8">
          <div className="grid gap-10 sm:grid-cols-2 lg:grid-cols-5">
            <div className="lg:col-span-1 space-y-3">
              <p className="font-display text-3xl uppercase tracking-wider text-white">PRINTQ</p>
              <p className="text-xs leading-relaxed text-white/60">
                Fast, private print job ordering for local print shops.
              </p>
            </div>

            <FooterCol title="Customers">
              <button
                type="button"
                onClick={() => setShopModalOpen(true)}
                className="hover:text-[#B8F227] transition text-left"
              >
                Start Printing
              </button>
              <a href="#how-it-works" className="hover:text-[#B8F227] transition">
                How It Works
              </a>
              <a href="#faq" className="hover:text-[#B8F227] transition">
                FAQ
              </a>
            </FooterCol>

            <FooterCol title="Shops">
              <Link to="/auth" className="hover:text-[#B8F227] transition">
                Shop Login
              </Link>
              <Link to="/auth" className="hover:text-[#B8F227] transition">
                Register Shop
              </Link>
              <a href="#for-shops" className="hover:text-[#B8F227] transition">
                Dashboard Features
              </a>
            </FooterCol>

            <FooterCol title="Privacy">
              <a href="#faq" className="hover:text-[#B8F227] transition">
                Auto-Delete Policy
              </a>
              <a href="#features" className="hover:text-[#B8F227] transition">
                Content Validation
              </a>
              <a href="#for-shops" className="hover:text-[#B8F227] transition">
                No WhatsApp Sharing
              </a>
            </FooterCol>

            <FooterCol title="Contact">
              <a href="mailto:hello@printq.app" className="hover:text-[#B8F227] transition">
                hello@printq.app
              </a>
              <Link to="/auth" className="hover:text-[#B8F227] transition">
                Shop Support Portal
              </Link>
            </FooterCol>
          </div>

          <div className="mt-12 border-t border-white/10 pt-6 flex flex-col sm:flex-row items-center justify-between gap-2 text-xs text-white/50">
            <span>PRINTQ — Local Print Queue</span>
            <span>All uploaded files are deleted automatically after collection or 24 hours.</span>
          </div>
        </div>
      </footer>

      {/* SHOP LAUNCHER MODAL */}
      {shopModalOpen && (
        <div
          role="dialog"
          aria-modal="true"
          aria-labelledby="shop-modal-title"
          className="fixed inset-0 z-50 flex items-center justify-center bg-black/50 p-4 backdrop-blur-sm"
          onClick={(e) => {
            if (e.target === e.currentTarget) setShopModalOpen(false);
          }}
        >
          <div className="w-full max-w-md rounded-3xl bg-white p-6 sm:p-8 shadow-2xl space-y-5">
            <div className="flex items-start justify-between gap-4">
              <div>
                <h2 id="shop-modal-title" className="font-display text-2xl uppercase text-[#111312]">
                  OPEN A PRINT SHOP
                </h2>
                <p className="mt-1 text-sm text-[#111312]/65">
                  Enter the shop&apos;s short code from their counter QR or link.
                </p>
              </div>
              <button
                type="button"
                aria-label="Close dialog"
                onClick={() => setShopModalOpen(false)}
                className="rounded-full p-1.5 text-[#111312]/50 hover:bg-black/5 hover:text-[#111312]"
              >
                <X className="h-5 w-5" />
              </button>
            </div>

            <form onSubmit={handleOpenShop} className="space-y-4">
              <div>
                <label htmlFor="modal-shop-slug" className="block text-xs font-semibold uppercase tracking-wide text-[#111312]/70 mb-1.5">
                  Shop Short Code
                </label>
                <div className="flex items-center rounded-2xl border border-[#111312]/20 bg-[#FAF9F6] px-3.5 focus-within:ring-2 focus-within:ring-[#143A26]">
                  <span className="text-xs text-[#111312]/50 pr-1.5">/s/</span>
                  <input
                    id="modal-shop-slug"
                    type="text"
                    autoFocus
                    required
                    value={shopSlug}
                    onChange={(e) => setShopSlug(e.target.value)}
                    placeholder="campus-copy"
                    className="w-full bg-transparent py-3 text-sm text-[#111312] focus:outline-none"
                  />
                </div>
              </div>

              <button
                type="submit"
                className="w-full inline-flex items-center justify-center gap-2 rounded-full bg-[#B8F227] px-6 py-3.5 text-sm font-bold text-[#111312] hover:bg-[#A6E01A] transition"
              >
                Go to Shop Page
                <ArrowRight className="h-4 w-4" />
              </button>
            </form>

            <div className="border-t border-[#111312]/10 pt-4 text-center text-xs text-[#111312]/60">
              Own a print shop?{' '}
              <Link
                to="/auth"
                onClick={() => setShopModalOpen(false)}
                className="font-semibold text-[#143A26] underline"
              >
                Sign in or register here
              </Link>
            </div>
          </div>
        </div>
      )}
    </div>
  );
}

function FeatureCard({
  icon,
  title,
  description,
}: {
  icon: React.ReactNode;
  title: string;
  description: string;
}) {
  return (
    <div className="rounded-3xl border border-[#111312]/10 bg-white p-7 sm:p-8 shadow-sm space-y-4">
      <div className="inline-flex h-12 w-12 items-center justify-center rounded-2xl bg-[#143A26]">
        {icon}
      </div>
      <h2 className="font-display text-2xl uppercase tracking-wide text-[#111312]">{title}</h2>
      <p className="text-sm leading-relaxed text-[#111312]/70">{description}</p>
    </div>
  );
}

function ImageShowcaseBlock({
  eyebrow,
  title,
  body,
  filename,
  imageLabel,
  imageAlt,
  reverse = false,
}: {
  eyebrow: string;
  title: string;
  body: string;
  filename: string;
  imageLabel: string;
  imageAlt: string;
  reverse?: boolean;
}) {
  return (
    <div className="grid items-center gap-8 rounded-3xl border border-[#111312]/10 bg-white p-6 sm:p-10 lg:grid-cols-12 lg:gap-12">
      <div className={`lg:col-span-6 space-y-4 ${reverse ? 'lg:order-2' : ''}`}>
        <span className="inline-block rounded-full bg-[#143A26]/10 px-3.5 py-1 text-xs font-semibold uppercase tracking-wider text-[#143A26]">
          {eyebrow}
        </span>
        <h2 className="font-display text-3xl uppercase tracking-wide text-[#111312] sm:text-4xl">
          {title}
        </h2>
        <p className="text-sm sm:text-base leading-relaxed text-[#111312]/75">{body}</p>
      </div>
      <div className={`lg:col-span-6 ${reverse ? 'lg:order-1' : ''}`}>
        <PublicImage
          filename={filename}
          label={imageLabel}
          alt={imageAlt}
          className="h-64 sm:h-80 w-full"
        />
      </div>
    </div>
  );
}

function StepItem({ num, text }: { num: string; text: string }) {
  return (
    <div className="flex items-start gap-4">
      <span className="inline-flex h-11 w-11 shrink-0 items-center justify-center rounded-2xl bg-[#143A26] font-display text-lg tracking-wider text-[#B8F227]">
        {num}
      </span>
      <p className="pt-2 text-base font-medium text-[#111312]">{text}</p>
    </div>
  );
}

function ShopBenefit({
  icon,
  title,
  text,
}: {
  icon: React.ReactNode;
  title: string;
  text: string;
}) {
  return (
    <div className="rounded-2xl bg-white/10 p-5 space-y-2.5 border border-white/10">
      <div className="inline-flex h-9 w-9 items-center justify-center rounded-xl bg-white/10">
        {icon}
      </div>
      <h3 className="text-sm font-bold text-white">{title}</h3>
      <p className="text-xs leading-relaxed text-white/75">{text}</p>
    </div>
  );
}

function FooterCol({ title, children }: { title: string; children: React.ReactNode }) {
  return (
    <div className="space-y-3">
      <h3 className="text-xs font-bold uppercase tracking-wider text-white/50">{title}</h3>
      <div className="flex flex-col space-y-2 text-sm text-white/85">{children}</div>
    </div>
  );
}
