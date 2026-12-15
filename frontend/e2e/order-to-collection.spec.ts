import { expect, test } from '@playwright/test';

function buildMinimalPdfBuffer(): Buffer {
  const pdf = `%PDF-1.4
1 0 obj << /Type /Catalog /Pages 2 0 R >> endobj
2 0 obj << /Type /Pages /Kids [3 0 R] /Count 1 >> endobj
3 0 obj << /Type /Page /Parent 2 0 R /MediaBox [0 0 595 842] >> endobj
xref
0 4
0000000000 65535 f 
0000000009 00000 n 
0000000058 00000 n 
0000000115 00000 n 
trailer << /Size 4 /Root 1 0 R >>
startxref
190
%%EOF`;
  return Buffer.from(pdf, 'utf-8');
}

test('full order-to-collection flow with live SSE tracking and file deletion', async ({ browser }) => {
  const unique = Date.now().toString().slice(-6);
  const slug = `e2e-shop-${unique}`;
  const email = `e2e-${unique}@printq.test`;

  // 1. Shop Owner registers and opens Dashboard
  const shopCtx = await browser.newContext();
  const shopPage = await shopCtx.newPage();
  await shopPage.goto('/auth');
  await shopPage.getByRole('button', { name: 'Register Shop' }).click();
  await shopPage.getByLabel('Shop Name').fill(`E2E Print Shop ${unique}`);
  await shopPage.getByLabel('Short Link Code').fill(slug);
  await shopPage.getByLabel('Owner Email').fill(email);
  await shopPage.getByLabel('Password').fill('Password123!');
  await shopPage.getByRole('button', { name: 'Create Shop' }).click();

  await expect(shopPage).toHaveURL(/\/dashboard/);
  await expect(shopPage.getByText(`E2E Print Shop ${unique}`)).toBeVisible();

  // 2. Customer opens shop link, uploads a PDF, sees quote, and submits Pay at Counter
  const custCtx = await browser.newContext();
  const custPage = await custCtx.newPage();
  await custPage.goto(`/s/${slug}`);
  await expect(custPage.getByText(`E2E Print Shop ${unique}`)).toBeVisible();
  await expect(custPage.getByText('Open Now')).toBeVisible();

  const fileInput = custPage.locator('input[type="file"]').first();
  await fileInput.setInputFiles({
    name: 'e2e-doc.pdf',
    mimeType: 'application/pdf',
    buffer: buildMinimalPdfBuffer(),
  });

  await expect(custPage.getByText('e2e-doc.pdf')).toBeVisible();
  await expect(custPage.getByText('1 page')).toBeVisible();
  await expect(custPage.getByRole('paragraph').filter({ hasText: '₹2' })).toBeVisible();

  await custPage.getByLabel('Your Name (optional, helps at counter)').fill('Kiran');
  await custPage.getByRole('button', { name: 'Submit & Pay at Counter' }).click();

  // 3. Customer is redirected to live tracking page
  await expect(custPage).toHaveURL(/\/order\/[a-f0-9]+/);
  await expect(custPage.getByText('PQ-0001')).toBeVisible();
  await expect(custPage.getByText('Received')).toBeVisible();

  // 4. Shop Owner sees order in Live Queue and advances status -> Printing -> Ready -> Collected
  await expect(shopPage.getByText('PQ-0001')).toBeVisible();
  await expect(shopPage.getByText('Kiran')).toBeVisible();

  await shopPage.getByRole('button', { name: /Start Printing/ }).click();
  await expect(shopPage.getByText('PRINTING', { exact: true })).toBeVisible();
  await expect(custPage.locator('[data-step-active="true"]', { hasText: 'Printing' })).toBeVisible();

  await shopPage.getByRole('button', { name: /Mark Ready/ }).click();
  await expect(shopPage.getByText('READY', { exact: true })).toBeVisible();

  await shopPage.getByRole('button', { name: /Mark Collected/ }).click();
  await expect(custPage.locator('[data-step-active="true"]', { hasText: 'Collected' })).toBeVisible();
  await expect(custPage.getByText('Files deleted for privacy')).toBeVisible();

  // 5. Verify Sales tab shows collected order & revenue even after files are deleted
  await shopPage.getByRole('button', { name: 'Sales', exact: true }).click();
  await expect(shopPage).toHaveURL(/\/dashboard\/sales/);
  await expect(shopPage.getByText('ORDERS IN THIS PERIOD (1)')).toBeVisible();
  await expect(shopPage.getByText('PQ-0001')).toBeVisible();
  await shopPage.screenshot({
    path: 'C:/Users/saiki/.gemini/antigravity/brain/7353a1cb-1bee-4374-b3c4-ca474b2d368f/scratch/sales-dashboard.png',
    fullPage: true,
  });

  await shopCtx.close();
  await custCtx.close();
});
