import { ApiError } from '../api/errors'

export type Field = 'recipientEmail' | 'amount' | 'note'

/**
 * Backend error codes → plain words, and which field they belong to (so the message appears next to the input the
 * user must change). Unknown codes fall back to the server's own message.
 */
export function describeMoneyError(error: unknown): { field?: Field; message: string } {
  if (!(error instanceof ApiError)) return { message: 'Something went wrong. Please try again.' }
  switch (error.code) {
    case 'INSUFFICIENT_BALANCE':
      return { field: 'amount', message: 'Your balance is too low for this amount.' }
    case 'TRANSFER_LIMIT_EXCEEDED':
      return { field: 'amount', message: 'The most you can send in one transfer is ₹50,000.00.' }
    case 'TOPUP_LIMIT_EXCEEDED':
      // One code covers both top-up limits; the server's own text prints raw BigDecimals ("₹50000.0"), so say both.
      return { field: 'amount', message: 'This is over the limit for adding money: ₹50,000.00 at a time and ₹1,00,000.00 a day.' }
    case 'DAILY_LIMIT_EXCEEDED':
      return { field: 'amount', message: "This would go over today's limit of ₹1,00,000.00. Try a smaller amount or wait until tomorrow." }
    case 'SELF_TRANSFER':
      return { field: 'recipientEmail', message: "You can't send money to yourself." }
    case 'USER_NOT_FOUND':
      return { field: 'recipientEmail', message: 'No Kosh user has this email address. Check it and try again.' }
    case 'RECIPIENT_UNAVAILABLE':
      return { field: 'recipientEmail', message: "This recipient can't receive money right now." }
    case 'ACCOUNT_FROZEN':
      return { message: "Your wallet is frozen, so money can't be sent or added. Your balance is safe." }
    case 'TOO_MANY_ATTEMPTS':
    case 'VALIDATION_FAILED':
      return { message: error.message }
    default:
      return { message: error.message || 'Something went wrong. Please try again.' }
  }
}
