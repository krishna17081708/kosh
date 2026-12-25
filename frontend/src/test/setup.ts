// Runs before every test file: adds DOM matchers (toBeInTheDocument, toHaveFocus…) and unmounts rendered trees
// after each test, so one test's page never leaks into the next.
import '@testing-library/jest-dom/vitest'
import { cleanup } from '@testing-library/react'
import { afterEach } from 'vitest'

afterEach(() => cleanup())
