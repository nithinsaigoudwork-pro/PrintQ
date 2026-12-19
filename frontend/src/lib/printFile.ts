import { api, ApiError } from './api';
import { apiUrl } from './config';
import type { OrderFileItem } from '../types/api';

export type PrintErrorCode =
  | 'UNSUPPORTED_TYPE'
  | 'EXPIRED_LINK'
  | 'LOAD_FAILED'
  | 'POPUP_BLOCKED';

export class PrintError extends Error {
  code: PrintErrorCode;
  downloadUrl?: string;

  constructor(code: PrintErrorCode, message: string, downloadUrl?: string) {
    super(message);
    this.name = 'PrintError';
    this.code = code;
    this.downloadUrl = downloadUrl;
  }
}

export type PrintableKind = 'pdf' | 'image' | 'unsupported';

export function detectPrintableKind(
  file: Pick<OrderFileItem, 'mimeType' | 'originalFilename' | 'mode'>
): PrintableKind {
  if (file.mode && file.mode !== 'STANDARD') {
    // Aadhaar 2-up and Passport grid are composed server-side as PDFs
    return 'pdf';
  }
  const mime = (file.mimeType || '').toLowerCase().split(';')[0].trim();
  const name = (file.originalFilename || '').toLowerCase();

  if (mime === 'application/pdf' || name.endsWith('.pdf')) {
    return 'pdf';
  }
  if (
    mime === 'image/jpeg' ||
    mime === 'image/jpg' ||
    mime === 'image/png' ||
    name.endsWith('.jpg') ||
    name.endsWith('.jpeg') ||
    name.endsWith('.png')
  ) {
    return 'image';
  }
  return 'unsupported';
}

async function fetchPrintBlob(
  orderId: string,
  fileId: string,
  signedUrl: string
): Promise<Blob> {
  const targetUrl = apiUrl(signedUrl);
  try {
    const res = await fetch(targetUrl);
    if (res.status === 403 || res.status === 404 || res.status === 410) {
      throw new PrintError(
        'EXPIRED_LINK',
        'Print link expired or file was deleted. Click Print again to refresh.'
      );
    }
    if (!res.ok) {
      throw new PrintError('LOAD_FAILED', `Failed to load file (${res.status}).`);
    }
    return await res.blob();
  } catch (err) {
    if (err instanceof PrintError) {
      throw err;
    }
    // Likely a CORS error when fetching directly from Supabase S3; fall back to authenticated backend stream
    try {
      return await api.getPrintFileBlob(orderId, fileId);
    } catch (fallbackErr) {
      if (fallbackErr instanceof ApiError && (fallbackErr.status === 404 || fallbackErr.status === 410)) {
        throw new PrintError(
          'EXPIRED_LINK',
          'Print link expired or file has already been deleted.'
        );
      }
      throw new PrintError(
        'LOAD_FAILED',
        fallbackErr instanceof Error ? fallbackErr.message : 'Failed to load file for printing.'
      );
    }
  }
}

function createHiddenIframe(): HTMLIFrameElement {
  const iframe = document.createElement('iframe');
  iframe.setAttribute('aria-hidden', 'true');
  iframe.tabIndex = -1;
  iframe.style.position = 'fixed';
  iframe.style.right = '0';
  iframe.style.bottom = '0';
  iframe.style.width = '0';
  iframe.style.height = '0';
  iframe.style.border = '0';
  iframe.style.opacity = '0';
  iframe.style.pointerEvents = 'none';
  return iframe;
}

function scheduleCleanup(iframe: HTMLIFrameElement, blobUrl: string) {
  let cleaned = false;
  const cleanup = () => {
    if (cleaned) return;
    cleaned = true;
    try {
      window.removeEventListener('afterprint', cleanup);
    } catch {
      // ignore
    }
    if (iframe.parentNode) {
      iframe.parentNode.removeChild(iframe);
    }
    URL.revokeObjectURL(blobUrl);
  };

  try {
    iframe.contentWindow?.addEventListener('afterprint', cleanup, { once: true });
  } catch {
    // ignore
  }
  window.addEventListener('afterprint', cleanup, { once: true });
  // Fallback cleanup if afterprint does not fire in headless/some browsers
  window.setTimeout(cleanup, 60_000);
}

function triggerIframePrint(iframe: HTMLIFrameElement) {
  const win = iframe.contentWindow;
  if (!win) {
    throw new PrintError(
      'POPUP_BLOCKED',
      'Print frame was blocked by the browser. Please allow printing/popups for this site.'
    );
  }
  try {
    win.focus();
    win.print();
  } catch {
    throw new PrintError(
      'POPUP_BLOCKED',
      'Browser blocked the print dialog. Please allow popups/printing for this site.'
    );
  }
}

export async function printOrderFile(orderId: string, file: OrderFileItem): Promise<void> {
  const kind = detectPrintableKind(file);

  let signedUrl: string;
  try {
    const res = await api.getPrintFileUrl(orderId, file.id);
    signedUrl = res.url;
  } catch (err) {
    if (err instanceof ApiError && (err.status === 404 || err.status === 410)) {
      throw new PrintError(
        'EXPIRED_LINK',
        'Print link expired or the file has already been deleted.'
      );
    }
    throw new PrintError(
      'LOAD_FAILED',
      err instanceof Error ? err.message : 'Could not fetch print link.'
    );
  }

  if (kind === 'unsupported') {
    throw new PrintError(
      'UNSUPPORTED_TYPE',
      `Browser printing is not supported for "${file.originalFilename}". Please download and print it from your computer.`,
      apiUrl(signedUrl)
    );
  }

  const rawBlob = await fetchPrintBlob(orderId, file.id, signedUrl);
  const typedBlob =
    kind === 'pdf' && rawBlob.type !== 'application/pdf'
      ? new Blob([rawBlob], { type: 'application/pdf' })
      : rawBlob;

  const blobUrl = URL.createObjectURL(typedBlob);
  const iframe = createHiddenIframe();

  try {
    await new Promise<void>((resolve, reject) => {
      const timeoutId = window.setTimeout(() => {
        reject(new PrintError('LOAD_FAILED', 'Timed out while preparing file for printing.'));
      }, 20_000);

      iframe.onerror = () => {
        window.clearTimeout(timeoutId);
        reject(new PrintError('LOAD_FAILED', 'Failed to load file into print frame.'));
      };

      if (kind === 'pdf') {
        iframe.onload = () => {
          window.clearTimeout(timeoutId);
          // Give the PDF plugin a short tick to render before opening print dialog
          window.setTimeout(() => resolve(), 250);
        };
        iframe.src = blobUrl;
      } else {
        iframe.onload = () => {
          const doc = iframe.contentDocument;
          const img = doc?.querySelector('img');
          if (!img) {
            window.clearTimeout(timeoutId);
            reject(new PrintError('LOAD_FAILED', 'Failed to render image for printing.'));
            return;
          }
          const finish = () => {
            window.clearTimeout(timeoutId);
            resolve();
          };
          if (img.complete && img.naturalWidth > 0) {
            finish();
          } else {
            img.onload = finish;
            img.onerror = () => {
              window.clearTimeout(timeoutId);
              reject(new PrintError('LOAD_FAILED', 'Failed to load image for printing.'));
            };
          }
        };

        iframe.srcdoc = `<!DOCTYPE html>
<html>
  <head>
    <meta charset="utf-8" />
    <style>
      @page {
        size: A4;
        margin: 10mm;
      }
      @media print {
        html, body {
          margin: 0;
          padding: 0;
          width: 100%;
          height: 100%;
        }
        img {
          display: block;
          max-width: 100%;
          max-height: 100vh;
          width: auto;
          height: auto;
          margin: 0 auto;
          object-fit: contain;
          page-break-inside: avoid;
        }
      }
      html, body {
        margin: 0;
        padding: 0;
        display: flex;
        align-items: center;
        justify-content: center;
        min-height: 100vh;
      }
      img {
        max-width: 100%;
        max-height: 100vh;
        object-fit: contain;
      }
    </style>
  </head>
  <body>
    <img src="${blobUrl}" alt="Print preview" />
  </body>
</html>`;
      }

      document.body.appendChild(iframe);
    });

    scheduleCleanup(iframe, blobUrl);
    triggerIframePrint(iframe);
  } catch (err) {
    if (iframe.parentNode) {
      iframe.parentNode.removeChild(iframe);
    }
    URL.revokeObjectURL(blobUrl);
    throw err;
  }
}
