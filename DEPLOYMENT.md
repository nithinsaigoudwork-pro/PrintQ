# Deploying PrintQ (Vercel + Render + Supabase)

PrintQ runs with:
- **Frontend**: React + Vite on **Vercel** (`frontend/`)
- **Backend**: Java 21 + Spring Boot 3 Docker container on **Render** (`backend/Dockerfile`)
- **Database & File Storage**: **Supabase** PostgreSQL + Supabase S3-compatible Storage

---

## 1. Supabase Setup (PostgreSQL + Private S3 Storage)

1. Create a new project in [Supabase](https://supabase.com/).
2. **PostgreSQL Connection**:
   - Go to **Project Settings -> Database -> Connection string** (choose **Session pooler** or **Direct connection**).
   - Construct the JDBC URL:
     ```text
     jdbc:postgresql://<host>:5432/postgres?sslmode=require
     ```
   - Flyway migrations (`V1__init_schema.sql`, `V2__sales_tracking.sql`) run automatically when the backend boots.
3. **Private Storage Bucket & S3 Credentials**:
   - Go to **Storage -> New bucket**: name it `printq-uploads` and keep **Public bucket = OFF** (files contain sensitive ID documents and must only be accessed via short-lived signed URLs).
   - Go to **Storage -> Settings -> S3 Access Keys** and create an Access Key ID + Secret Access Key.
   - Note your S3 Endpoint URL: `https://<project-ref>.supabase.co/storage/v1/s3` and Region (e.g. `ap-south-1`).
4. **Bucket CORS (Required for Direct Browser Uploads)**:
   - Configure Storage CORS on your Supabase bucket so browsers on your Vercel domain can `PUT` directly to presigned URLs:
     - Allowed Origin: `https://your-printq-app.vercel.app`
     - Allowed Methods: `PUT`, `GET`, `HEAD`
     - Allowed Headers: `Content-Type`, `x-amz-*`

---

## 2. Render Setup (Backend Docker Container)

1. Push this repository to GitHub (verify `.env` is NOT committed; only `.env.example` files are tracked).
2. In [Render](https://render.com/), click **New + -> Web Service** and connect your GitHub repo:
   - **Root Directory**: `backend`
   - **Language / Runtime**: `Docker` (uses `backend/Dockerfile`)
   - **Health Check Path**: `/health`
3. Add the environment variables from `backend/.env.example`:
   - `SPRING_PROFILES_ACTIVE=prod`
   - `REQUIRE_HTTPS=true`
   - `SPRING_DATASOURCE_URL` = your Supabase JDBC URL (`?sslmode=require`)
   - `SPRING_DATASOURCE_USERNAME` = your Supabase Postgres user
   - `SPRING_DATASOURCE_PASSWORD` = your Supabase Postgres password
   - `JWT_SECRET` = random 64-character secret
   - `APP_ENCRYPTION_KEY` = output of `openssl rand -base64 32`
   - `CORS_ALLOWED_ORIGINS` = `https://print-q-snowy.vercel.app` *(comma-separated; include `https://*.vercel.app` if testing Vercel preview URLs — never use `*`)*
   - `PUBLIC_BASE_URL` = `https://print-q-snowy.vercel.app`
   - `STORAGE_MODE=s3`
   - `S3_ENDPOINT`, `S3_REGION`, `S3_BUCKET`, `S3_ACCESS_KEY`, `S3_SECRET_KEY`
4. Deploy and verify `https://<your-render-service>.onrender.com/health` returns `{"status":"UP"}`.

> **Why registration/login can fail with `403` on Render + Vercel**:
> Even when Vercel rewrites `/api/*` to Render, browsers attach `Origin: https://<your-vercel-domain>` to `POST` requests. If `CORS_ALLOWED_ORIGINS` (or `PUBLIC_BASE_URL`) on Render does not include that exact Vercel origin, Spring Boot rejects the request with `403`. Setting `CORS_ALLOWED_ORIGINS` and `PUBLIC_BASE_URL` on Render fixes it immediately.

---

## 3. Vercel Setup (Frontend)

1. In [Vercel](https://vercel.com/), click **Add New... -> Project** and import your GitHub repo:
   - **Root Directory**: `frontend`
   - **Framework Preset**: `Vite`
2. Add Environment Variables (from `frontend/.env.example`):
   - `VITE_API_BASE_URL` = `https://<your-render-service>.onrender.com` *(no trailing slash; ensures SSE live streams connect directly to Render without Vercel proxy timeouts)*
   - `VITE_PUBLIC_BASE_URL` = `https://your-printq-app.vercel.app`
3. Update `frontend/vercel.json` destination if your Render URL changes, then deploy.

---

## 4. Razorpay Test Mode Webhooks

1. Sign in to your shop's **Dashboard -> Pricing, QR & Razorpay** tab and enter your `rzp_test_...` Key ID, Key Secret, and Webhook Secret.
2. In the Razorpay Dashboard (**Test Mode -> Settings -> Webhooks**), add:
   - **Webhook URL**: `https://<your-render-service>.onrender.com/api/webhooks/razorpay`
   - **Secret**: matching the Webhook Secret you saved in PrintQ
   - **Events**: `order.paid`, `payment.captured`, `payment.failed`, `refund.created`, `refund.processed`, `refund.failed`

---

## 5. Phone Verification Checklist

Test the deployed site end-to-end on a real mobile phone (not Wi-Fi/localhost):

1. **HTTPS & Landing Page**: Open `https://your-printq-app.vercel.app` on mobile Chrome/Safari. Confirm the lock icon (HTTPS), zero broken images, and crisp layout without horizontal scrolling.
2. **Shop Registration & Sign-In**: Open `/auth`, register a new shop, verify redirect to `/dashboard`, sign out, and sign back in.
3. **QR Code & Short Link**: In `/dashboard -> Pricing, QR & Razorpay`, download or scan the QR code with your phone camera and confirm it opens `https://your-printq-app.vercel.app/s/<slug>`.
4. **Direct Upload & Print Options**: On the phone, upload a PDF and an image (JPG/PNG), verify the upload progress bar completes, and test changing copies, B/W vs Color, and Aadhaar 2-up / Passport grid.
5. **Order & Live SSE**: Submit a `Pay at Counter` order, verify you receive a `PQ-xxxx` token on `/order/<guestToken>`, then advance `Printing -> Ready -> Collected` from another device and confirm the phone updates live without refreshing.
6. **Razorpay Test Checkout**: Configure `rzp_test_...` keys, place an order with **Pay Online**, complete a Test Mode UPI/card payment, and verify status moves to `RECEIVED` / `PAID`. Also test cancelling a paid order and checking refund status.
7. **Privacy Cleanup**: Confirm **Open Print File** returns `410 Gone` / "Deleted for privacy" after the order is marked `Collected`.
8. **Sales Page**: Open `/dashboard/sales` on mobile, check **Today / This Week / This Month** cards, toggle **Week / Month**, tap bars on the daily chart, and test **Export CSV**.
