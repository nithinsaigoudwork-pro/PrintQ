import { describe, expect, it } from 'vitest';
import { renderToStaticMarkup } from 'react-dom/server';
import { PasswordInput } from './PasswordInput';

describe('PasswordInput', () => {
  it('renders hidden password input by default with accessible type="button" toggle', () => {
    const html = renderToStaticMarkup(
      <PasswordInput
        id="password"
        name="password"
        autoComplete="current-password"
        required
        placeholder="••••••••"
      />
    );

    expect(html).toContain('type="password"');
    expect(html).toContain('autoComplete="current-password"');
    expect(html).toContain('id="password"');
    expect(html).toContain('pr-11');
    expect(html).toContain('type="button"');
    expect(html).toContain('aria-label="Show password"');
    expect(html).toContain('aria-pressed="false"');
  });

  it('forwards registration autoComplete="new-password" and supports multiple fields', () => {
    const html = renderToStaticMarkup(
      <form>
        <PasswordInput id="reg-pass" autoComplete="new-password" />
        <PasswordInput id="confirm-pass" autoComplete="new-password" />
      </form>
    );

    expect(html.match(/type="password"/g)?.length).toBe(2);
    expect(html.match(/aria-label="Show password"/g)?.length).toBe(2);
    expect(html.match(/autoComplete="new-password"/g)?.length).toBe(2);
  });
});
