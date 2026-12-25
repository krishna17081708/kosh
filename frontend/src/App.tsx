import { Navigate, Route, Routes } from 'react-router'
import { RequireRole, RequireSignedOut } from './auth/guards'
import { DashboardPage } from './dashboard/DashboardPage'
import { AppShell } from './layout/AppShell'
import { AddMoneyPage } from './money/AddMoneyPage'
import { SendMoneyPage } from './money/SendMoneyPage'
import { AdminPlaceholder } from './pages/AdminPlaceholder'
import { LoginPage } from './pages/LoginPage'
import { Placeholder } from './pages/Placeholder'
import { RegisterPage } from './pages/RegisterPage'

/** Every route in one place: who may see it is decided by the guard wrapped around it. */
export default function App() {
  return (
    <Routes>
      <Route path="/login" element={<RequireSignedOut><LoginPage /></RequireSignedOut>} />
      <Route path="/register" element={<RequireSignedOut><RegisterPage /></RequireSignedOut>} />

      <Route element={<RequireRole role="USER"><AppShell /></RequireRole>}>
        <Route index element={<DashboardPage />} />
        <Route path="send" element={<SendMoneyPage />} />
        <Route path="add-money" element={<AddMoneyPage />} />
        <Route path="history" element={<Placeholder title="History" arrives="step 7" />} />
      </Route>

      <Route path="/admin/*" element={<RequireRole role="ADMIN"><AdminPlaceholder /></RequireRole>} />
      <Route path="*" element={<Navigate to="/" replace />} />
    </Routes>
  )
}
