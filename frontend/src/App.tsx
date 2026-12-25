import { Navigate, Route, Routes } from 'react-router'
import { RequireRole, RequireSignedOut } from './auth/guards'
import { DashboardPage } from './dashboard/DashboardPage'
import { HistoryPage } from './history/HistoryPage'
import { AppShell, type ShellLink } from './layout/AppShell'
import { AddMoneyPage } from './money/AddMoneyPage'
import { SendMoneyPage } from './money/SendMoneyPage'
import { OverviewPage } from './admin/OverviewPage'
import { ReviewQueuePage } from './admin/ReviewQueuePage'
import { UsersPage } from './admin/UsersPage'
import { AllTransactionsPage } from './admin/AllTransactionsPage'
import { LoginPage } from './pages/LoginPage'
import { RegisterPage } from './pages/RegisterPage'

const adminLinks: ShellLink[] = [
  { to: '/admin', label: 'Overview', end: true },
  { to: '/admin/review', label: 'Review queue', end: false },
  { to: '/admin/users', label: 'Users', end: false },
  { to: '/admin/transactions', label: 'Transactions', end: false },
]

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
        <Route path="history" element={<HistoryPage />} />
      </Route>

      <Route path="/admin" element={<RequireRole role="ADMIN"><AppShell links={adminLinks} area="Admin" /></RequireRole>}>
        <Route index element={<OverviewPage />} />
        <Route path="review" element={<ReviewQueuePage />} />
        <Route path="users" element={<UsersPage />} />
        <Route path="transactions" element={<AllTransactionsPage />} />
      </Route>
      <Route path="*" element={<Navigate to="/" replace />} />
    </Routes>
  )
}
