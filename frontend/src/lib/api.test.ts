import { describe, expect, it } from 'vitest';
import { formatRupees } from './api';

describe('formatRupees', () => {
  it('formats whole rupees without trailing .00', () => {
    expect(formatRupees(200)).toBe('₹2');
    expect(formatRupees(1000)).toBe('₹10');
  });

  it('formats paise accurately', () => {
    expect(formatRupees(250)).toBe('₹2.50');
    expect(formatRupees(5)).toBe('₹0.05');
  });
});
