import { Navigate, Route, Routes } from 'react-router';
import { Layout } from './Layout';
import { RequireAuth } from './RequireAuth';
import { HubBikesPage } from './pages/HubBikesPage';
import { HubsPage } from './pages/HubsPage';
import { LoginPage } from './pages/LoginPage';

export function App() {
  return (
    <Routes>
      <Route path="/login" element={<LoginPage />} />
      <Route element={<RequireAuth />}>
        <Route element={<Layout />}>
          <Route path="/hubs" element={<HubsPage />} />
          <Route path="/hubs/:hubId" element={<HubBikesPage />} />
        </Route>
      </Route>
      <Route path="*" element={<Navigate to="/hubs" replace />} />
    </Routes>
  );
}
