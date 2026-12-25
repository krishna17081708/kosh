// TypeScript mirrors of the backend's JSON (records in backend/src/main/java/com/kosh/**).
// Amounts arrive as JSON numbers: use them for DISPLAY ONLY (lib/money.ts), never for arithmetic, and send amounts
// back as strings exactly as the user typed them, so no binary floating point ever touches a request.

export type Role = 'USER' | 'ADMIN'
export type AccountStatus = 'ACTIVE' | 'FROZEN'
export type TransactionStatus = 'COMPLETED' | 'PENDING_REVIEW' | 'BLOCKED' | 'REJECTED'
export type TransactionType = 'TOPUP' | 'TRANSFER' | 'HOLD_RELEASE' | 'HOLD_REFUND'
export type Category = 'FOOD' | 'TRAVEL' | 'BILLS' | 'SHOPPING' | 'RENT' | 'OTHER'

/** Every error body: {code, message, timestamp} (GlobalExceptionHandler, JsonSecurityErrors). */
export interface ApiErrorBody {
  code: string
  message: string
  timestamp: string
  reference?: string // only on TRANSFER_BLOCKED
}

export interface TokenResponse {
  accessToken: string
  tokenType: 'Bearer'
  expiresIn: number // seconds
}

export interface UserResponse {
  id: number
  fullName: string
  email: string
  role: Role
}

export interface MeResponse extends UserResponse {
  wallet: { accountId: number; balance: number; status: AccountStatus } | null // null for admins (D15)
}

export interface TopUpResponse {
  reference: string
  amount: number
  balance: number
  status: TransactionStatus
}

export interface TransferResponse {
  reference: string
  status: TransactionStatus
  amount: number
  recipientEmail: string
  note: string | null
  createdAt: string
}

export interface TransactionView {
  reference: string
  type: TransactionType
  direction: 'IN' | 'OUT'
  status: TransactionStatus
  amount: number
  counterpartyEmail: string | null
  note: string | null
  category: Category | null
  createdAt: string
  resolvedAt: string | null
}

export interface PageResponse<T> {
  items: T[]
  page: number
  size: number
  totalItems: number
  totalPages: number
}

export interface DashboardSummary {
  balance: number
  onHold: number
  days: number
  daily: { date: string; moneyIn: number; moneyOut: number }[]
  spendingByCategory: { category: Category; amount: number }[]
}
