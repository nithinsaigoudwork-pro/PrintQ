import { FormEvent, useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { ArrowRight, Loader2 } from 'lucide-react';
import { api, ApiError, setAuthToken } from '../lib/api';
import { OfflineBanner } from '../components/OfflineBanner';

export default function AuthPage() {
  const [mode, setMode] = useState<'login' | 'register'>('login');
  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');
  const [shopName, setShopName] = useState('');
  const [slug, setSlug] = useState('');
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const navigate = useNavigate();

  async function handleSubmit(e: FormEvent) {
    e.preventDefault();
    setError(null);
    setLoading(true);
    try {
      const normalizedEmail = email.trim().toLowerCase();
      const normalizedSlug = slug.trim().toLowerCase();
      const res =
        mode === 'login'
          ? await api.login({ email: normalizedEmail, password })
          : await api.register({
              email: normalizedEmail,
              password,
              shopName: shopName.trim(),
              slug: normalizedSlug,
            });
      setAuthToken(res.token);
      navigate('/dashboard');
    } catch (err) {
      if (err instanceof ApiError) {
        if (err.fields && Object.keys(err.fields).length > 0) {
          const details = Object.entries(err.fields)
            .map(([field, msg]) => `${field}: ${msg}`)
            .join(' • ');
          setError(details);
        } else if (err.status === 403) {
          setError(
            'Request blocked (403). Ensure CORS_ALLOWED_ORIGINS on the backend includes this site URL.'
          );
        } else {
          setError(err.message);
        }
      } else {
        setError('Something went wrong. Please try again.');
      }
    } finally {
      setLoading(false);
    }
  }

  return (
    <div className="min-h-screen flex flex-col bg-[#FAF9F6] text-[#111312] font-sans">
      <OfflineBanner />
      <header className="border-b border-[#111312]/10 bg-[#FAF9F6]">
        <div className="max-w-5xl mx-auto px-4 py-4 flex items-center justify-between">
          <Link to="/" className="font-display text-2xl uppercase tracking-wider text-[#111312]">
            PRINTQ
          </Link>
          <Link to="/" className="text-xs font-semibold text-[#143A26] hover:underline">
            Back to Home
          </Link>
        </div>
      </header>

      <main className="flex-1 flex items-center justify-center px-4 py-10 bg-gradient-to-br from-[#FDE2F3]/50 via-[#FAF9F6] to-[#E6DCFF]/50">
        <div className="max-w-md w-full bg-white rounded-3xl shadow-sm border border-[#111312]/10 p-6 sm:p-8 space-y-6">
          <div className="space-y-1 text-center">
            <h1 className="font-display text-3xl uppercase tracking-wide text-[#111312]">
              {mode === 'login' ? 'SHOP OWNER SIGN IN' : 'CREATE YOUR PRINT SHOP'}
            </h1>
            <p className="text-xs text-[#111312]/65">
              {mode === 'login'
                ? 'Access your live queue, pricing, and QR standee.'
                : 'Get an instant customer link and live print queue.'}
            </p>
          </div>

          <div className="flex rounded-full bg-[#FAF9F6] p-1 border border-[#111312]/10">
            <button
              type="button"
              onClick={() => {
                setMode('login');
                setError(null);
              }}
              className={`flex-1 py-2 text-xs font-bold rounded-full transition ${
                mode === 'login'
                  ? 'bg-[#143A26] text-[#B8F227]'
                  : 'text-[#111312]/65 hover:text-[#111312]'
              }`}
            >
              Sign In
            </button>
            <button
              type="button"
              onClick={() => {
                setMode('register');
                setError(null);
              }}
              className={`flex-1 py-2 text-xs font-bold rounded-full transition ${
                mode === 'register'
                  ? 'bg-[#143A26] text-[#B8F227]'
                  : 'text-[#111312]/65 hover:text-[#111312]'
              }`}
            >
              Register Shop
            </button>
          </div>

          {error && (
            <div role="alert" className="rounded-2xl bg-red-50 border border-red-200 px-4 py-3 text-sm text-red-700">
              {error}
            </div>
          )}

          <form onSubmit={handleSubmit} className="space-y-4">
            {mode === 'register' && (
              <>
                <div>
                  <label htmlFor="shopName" className="block text-xs font-semibold text-[#111312]/75 mb-1.5">
                    Shop Name
                  </label>
                  <input
                    id="shopName"
                    type="text"
                    required
                    minLength={2}
                    maxLength={120}
                    value={shopName}
                    onChange={(e) => setShopName(e.target.value)}
                    placeholder="Campus Copy Center"
                    className="w-full rounded-2xl border border-[#111312]/15 bg-[#FAF9F6] px-3.5 py-2.5 text-sm focus:outline-none focus:ring-2 focus:ring-[#143A26]"
                  />
                </div>
                <div>
                  <label htmlFor="slug" className="block text-xs font-semibold text-[#111312]/75 mb-1.5">
                    Short Link Code
                  </label>
                  <div className="flex items-center rounded-2xl border border-[#111312]/15 bg-[#FAF9F6] overflow-hidden focus-within:ring-2 focus-within:ring-[#143A26]">
                    <span className="px-3 py-2.5 text-xs text-[#111312]/50 border-r border-[#111312]/10">
                      /s/
                    </span>
                    <input
                      id="slug"
                      type="text"
                      required
                      pattern="^[a-z0-9][a-z0-9-]{1,58}[a-z0-9]$"
                      title="3-60 lowercase letters, numbers, or hyphens"
                      value={slug}
                      onChange={(e) =>
                        setSlug(e.target.value.toLowerCase().replace(/[^a-z0-9-]/g, '-'))
                      }
                      placeholder="campus-copy"
                      className="flex-1 bg-transparent px-3 py-2.5 text-sm focus:outline-none"
                    />
                  </div>
                  <p className="mt-1 text-[11px] text-[#111312]/55">
                    3–60 lowercase letters, numbers, or hyphens (no spaces)
                  </p>
                </div>
              </>
            )}

            <div>
              <label htmlFor="email" className="block text-xs font-semibold text-[#111312]/75 mb-1.5">
                Owner Email
              </label>
              <input
                id="email"
                type="email"
                required
                value={email}
                onChange={(e) => setEmail(e.target.value)}
                placeholder="owner@printshop.in"
                className="w-full rounded-2xl border border-[#111312]/15 bg-[#FAF9F6] px-3.5 py-2.5 text-sm focus:outline-none focus:ring-2 focus:ring-[#143A26]"
              />
            </div>

            <div>
              <label htmlFor="password" className="block text-xs font-semibold text-[#111312]/75 mb-1.5">
                Password
              </label>
              <input
                id="password"
                type="password"
                required
                minLength={mode === 'register' ? 8 : 1}
                value={password}
                onChange={(e) => setPassword(e.target.value)}
                placeholder="••••••••"
                className="w-full rounded-2xl border border-[#111312]/15 bg-[#FAF9F6] px-3.5 py-2.5 text-sm focus:outline-none focus:ring-2 focus:ring-[#143A26]"
              />
            </div>

            <button
              type="submit"
              disabled={loading}
              className="w-full inline-flex items-center justify-center gap-2 rounded-full bg-[#B8F227] px-6 py-3.5 text-sm font-bold text-[#111312] hover:bg-[#A6E01A] disabled:opacity-60 transition"
            >
              {loading && <Loader2 className="w-4 h-4 animate-spin" />}
              <span>{mode === 'login' ? 'Sign In' : 'Create Shop'}</span>
              {!loading && <ArrowRight className="w-4 h-4" />}
            </button>
          </form>
        </div>
      </main>
    </div>
  );
}
