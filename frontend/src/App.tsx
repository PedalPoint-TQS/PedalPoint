import { Navigate, Route, Routes } from 'react-router';
import { Layout } from './Layout';
import { RequireAuth } from './RequireAuth';
import { ActivityPage } from './pages/ActivityPage';
import { BackofficePage } from './pages/BackofficePage';
import { HubBikesPage } from './pages/HubBikesPage';
import { HubsPage } from './pages/HubsPage';
import { LoginPage } from './pages/LoginPage';
import { OperatorPage } from './pages/OperatorPage';
import { RegisterPage } from './pages/RegisterPage';
import { TechnicianPage } from './pages/TechnicianPage';

export function App() {
  return (
    <Routes>
      <Route path="/login" element={<LoginPage />} />
      <Route path="/register" element={<RegisterPage />} />
      <Route element={<RequireAuth />}>
        <Route element={<Layout />}>
          <Route path="/hubs" element={<HubsPage />} />
          <Route path="/hubs/:hubId" element={<HubBikesPage />} />
          <Route path="/activity" element={<ActivityPage />} />
          <Route path="/operator" element={<OperatorPage />} />
          <Route path="/technician" element={<TechnicianPage />} />
          <Route path="/backoffice" element={<BackofficePage />} />
        </Route>
      </Route>
      <Route path="*" element={<Navigate to="/hubs" replace />} />
    </Routes>
  );
}
