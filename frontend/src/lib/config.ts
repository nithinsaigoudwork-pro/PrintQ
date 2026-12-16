const rawApiBase = (import.meta.env.VITE_API_BASE_URL || '').trim().replace(/\/+$/, '');
const rawPublicBase = (import.meta.env.VITE_PUBLIC_BASE_URL || '').trim().replace(/\/+$/, '');

export const API_BASE_URL = rawApiBase;

export function getPublicBaseUrl(): string {
  if (rawPublicBase) return rawPublicBase;
  if (typeof window !== 'undefined') return window.location.origin;
  return '';
}

export function apiUrl(path: string): string {
  if (/^https?:\/\//i.test(path)) {
    return path;
  }
  const normalized = path.startsWith('/') ? path : `/${path}`;
  return `${API_BASE_URL}${normalized}`;
}
