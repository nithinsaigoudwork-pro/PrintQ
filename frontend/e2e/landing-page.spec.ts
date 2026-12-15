import { expect, test } from '@playwright/test';

const SCRATCH_DIR = 'C:/Users/saiki/.gemini/antigravity/brain/7353a1cb-1bee-4374-b3c4-ca474b2d368f/scratch';

test('landing page renders cleanly on desktop and mobile with working interactions', async ({ browser }) => {
  // Desktop 1440x900
  const desktopCtx = await browser.newContext({ viewport: { width: 1440, height: 900 } });
  const page = await desktopCtx.newPage();
  await page.goto('/');

  await expect(page.getByRole('heading', { name: 'PRINT WITHOUT THE QUEUE' })).toBeVisible();
  await page.evaluate(() => document.fonts.ready);
  const h1Font = await page.evaluate(() => getComputedStyle(document.querySelector('h1')!).fontFamily);
  expect(h1Font.toLowerCase()).toContain('anton');
  await expect(page.getByRole('heading', { name: 'HOW IT WORKS' })).toBeVisible();
  await expect(page.getByRole('heading', { name: 'SKIP THE LINE TODAY' })).toBeVisible();

  // Ensure the 3 real images from /public/images/* loaded cleanly (naturalWidth > 0)
  for (const alt of [
    'Customer sending print files directly through PrintQ without WhatsApp',
    'Aadhaar ID front-and-back and passport photo grid print layouts',
    'Shopkeeper managing print jobs from the PrintQ queue',
  ]) {
    const img = page.getByAltText(alt);
    await img.scrollIntoViewIfNeeded();
    await expect(img).toBeVisible();
    const loaded = await img.evaluate((el) => (el as HTMLImageElement).complete && (el as HTMLImageElement).naturalWidth > 0);
    expect(loaded).toBe(true);
  }

  // Check zero horizontal overflow on desktop
  const desktopOverflow = await page.evaluate(
    () => document.documentElement.scrollWidth > document.documentElement.clientWidth
  );
  expect(desktopOverflow).toBe(false);

  await page.screenshot({ path: `${SCRATCH_DIR}/landing-desktop-top.png` });
  await page.screenshot({ path: `${SCRATCH_DIR}/landing-desktop-full.png`, fullPage: true });

  // Test FAQ accordion interaction
  await page.getByRole('button', { name: 'When are my files deleted?' }).click();
  await expect(page.getByText(/deleted automatically as soon as your order is marked Collected/)).toBeVisible();

  // Test Print Now modal interaction
  await page.getByRole('button', { name: 'Print Now' }).click();
  await expect(page.getByRole('heading', { name: 'OPEN A PRINT SHOP' })).toBeVisible();
  await page.getByRole('button', { name: 'Close dialog' }).click();
  await expect(page.getByRole('heading', { name: 'OPEN A PRINT SHOP' })).toBeHidden();

  await desktopCtx.close();

  // Mobile 390x844
  const mobileCtx = await browser.newContext({ viewport: { width: 390, height: 844 } });
  const mPage = await mobileCtx.newPage();
  await mPage.goto('/');

  await expect(mPage.getByRole('heading', { name: 'PRINT WITHOUT THE QUEUE' })).toBeVisible();
  await mPage.evaluate(() => document.fonts.ready);

  const mobileOverflow = await mPage.evaluate(
    () => document.documentElement.scrollWidth > document.documentElement.clientWidth
  );
  expect(mobileOverflow).toBe(false);

  await mPage.screenshot({ path: `${SCRATCH_DIR}/landing-mobile-top.png` });
  await mPage.screenshot({ path: `${SCRATCH_DIR}/landing-mobile-full.png`, fullPage: true });

  // Test mobile menu drawer
  await mPage.getByRole('button', { name: 'Open menu' }).click();
  await expect(mPage.getByRole('button', { name: 'Print Now' })).toBeVisible();
  await mPage.getByRole('button', { name: 'Close menu' }).click();

  await mobileCtx.close();
});
