import { afterEach, describe, expect, it, vi } from 'vitest';
import { detectPrintableKind, PrintError, printOrderFile } from './printFile';
import { api, ApiError } from './api';
import type { OrderFileItem } from '../types/api';

function makeFile(overrides: Partial<OrderFileItem> = {}): OrderFileItem {
  return {
    id: 'file-1',
    originalFilename: 'notes.pdf',
    mimeType: 'application/pdf',
    sizeBytes: 1024,
    totalPages: 4,
    mode: 'STANDARD',
    copies: 1,
    colorMode: 'BW',
    sided: 'SINGLE',
    paperSize: 'A4',
    orientation: 'PORTRAIT',
    pageRange: 'all',
    billablePages: 4,
    lineTotalPaise: 800,
    fileAvailable: true,
    ...overrides,
  };
}

describe('detectPrintableKind', () => {
  it('detects PDFs and composed modes as pdf', () => {
    expect(detectPrintableKind(makeFile())).toBe('pdf');
    expect(
      detectPrintableKind(
        makeFile({ originalFilename: 'id.jpg', mimeType: 'image/jpeg', mode: 'AADHAAR_ID_2UP' })
      )
    ).toBe('pdf');
    expect(
      detectPrintableKind(
        makeFile({ originalFilename: 'face.png', mimeType: 'image/png', mode: 'PASSPORT_GRID' })
      )
    ).toBe('pdf');
  });

  it('detects JPG and PNG as image', () => {
    expect(
      detectPrintableKind(makeFile({ originalFilename: 'photo.jpg', mimeType: 'image/jpeg' }))
    ).toBe('image');
    expect(
      detectPrintableKind(makeFile({ originalFilename: 'scan.png', mimeType: 'image/png' }))
    ).toBe('image');
  });

  it('marks DOCX and other types as unsupported', () => {
    expect(
      detectPrintableKind(
        makeFile({
          originalFilename: 'resume.docx',
          mimeType: 'application/vnd.openxmlformats-officedocument.wordprocessingml.document',
        })
      )
    ).toBe('unsupported');
  });
});

describe('printOrderFile error handling', () => {
  afterEach(() => {
    vi.restoreAllMocks();
  });

  it('throws UNSUPPORTED_TYPE with downloadUrl for DOCX files', async () => {
    vi.spyOn(api, 'getPrintFileUrl').mockResolvedValue({
      url: 'https://storage.example/signed/resume.docx',
    });

    await expect(
      printOrderFile(
        'order-1',
        makeFile({
          originalFilename: 'resume.docx',
          mimeType: 'application/vnd.openxmlformats-officedocument.wordprocessingml.document',
        })
      )
    ).rejects.toMatchObject({
      name: 'PrintError',
      code: 'UNSUPPORTED_TYPE',
      downloadUrl: 'https://storage.example/signed/resume.docx',
    });
  });

  it('throws EXPIRED_LINK when backend reports 410 deleted/expired', async () => {
    vi.spyOn(api, 'getPrintFileUrl').mockRejectedValue(
      new ApiError({ status: 410, code: 'FILE_DELETED', message: 'Deleted' })
    );

    await expect(printOrderFile('order-1', makeFile())).rejects.toBeInstanceOf(PrintError);
    await expect(printOrderFile('order-1', makeFile())).rejects.toMatchObject({
      code: 'EXPIRED_LINK',
    });
  });

  it('throws EXPIRED_LINK when signed URL returns 403', async () => {
    vi.spyOn(api, 'getPrintFileUrl').mockResolvedValue({
      url: 'https://storage.example/signed/expired.pdf',
    });
    vi.spyOn(globalThis, 'fetch').mockResolvedValue(new Response(null, { status: 403 }));

    await expect(printOrderFile('order-1', makeFile())).rejects.toMatchObject({
      code: 'EXPIRED_LINK',
    });
  });
});
