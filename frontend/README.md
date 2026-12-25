# Kosh frontend

React + TypeScript (Vite). Design and plan: `docs/PLAN.md` §11.

## Run in development

1. Start the backend (port 8081): `cd backend && ./mvnw spring-boot:run`
2. Start the frontend: `cd frontend && npm install && npm run dev`, then open http://localhost:5173

The Vite dev server proxies `/api/*` to the backend (`vite.config.ts`), so the browser sees one origin and no CORS
configuration is needed. Set `KOSH_API_URL` if the backend runs somewhere else.

## Checks

- `npm run build`: type-check (`tsc -b`) and production build into `dist/`
- `npm run lint`: oxlint
