import { Route, Routes } from 'react-router';
import { AppShell } from './layout/AppShell';
import { AppliedPage } from './pages/AppliedPage';
import { NotFoundPage } from './pages/NotFoundPage';
import { OpeningsPage } from './pages/OpeningsPage';
import { SourcesPage } from './pages/SourcesPage';

export function AppRoutes() {
  return (
    <Routes>
      <Route element={<AppShell />}>
        <Route index element={<OpeningsPage />} />
        <Route path="applied" element={<AppliedPage />} />
        <Route path="sources" element={<SourcesPage />} />
        <Route path="*" element={<NotFoundPage />} />
      </Route>
    </Routes>
  );
}
