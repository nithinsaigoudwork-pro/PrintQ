import { lazy, Suspense } from 'react';
import { BrowserRouter, Route, Routes } from 'react-router-dom';
import { Loader2 } from 'lucide-react';

const HomePage = lazy(() => import('./pages/HomePage'));
const AuthPage = lazy(() => import('./pages/AuthPage'));
const DashboardPage = lazy(() => import('./pages/DashboardPage'));
const ShopCustomerPage = lazy(() => import('./pages/ShopCustomerPage'));
const OrderTrackingPage = lazy(() => import('./pages/OrderTrackingPage'));

function RouteLoader() {
  return (
    <div className="min-h-screen bg-slate-50 flex items-center justify-center">
      <Loader2 className="w-7 h-7 animate-spin text-brand-600" />
    </div>
  );
}

export default function App() {
  return (
    <BrowserRouter>
      <Suspense fallback={<RouteLoader />}>
        <Routes>
          <Route path="/" element={<HomePage />} />
          <Route path="/auth" element={<AuthPage />} />
          <Route path="/dashboard" element={<DashboardPage />} />
          <Route path="/dashboard/sales" element={<DashboardPage initialTab="sales" />} />
          <Route path="/s/:slug" element={<ShopCustomerPage />} />
          <Route path="/order/:guestToken" element={<OrderTrackingPage />} />
        </Routes>
      </Suspense>
    </BrowserRouter>
  );
}
