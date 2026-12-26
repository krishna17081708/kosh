# Builds both apps on this machine, then the Docker images. Run from anywhere:
#   powershell -ExecutionPolicy Bypass -File scripts/build.ps1
# Tests are not run here (they need Docker and take minutes); run them with `cd backend; ./mvnw test` and
# `cd frontend; npm test`, and CI runs them on every push.
$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot

Write-Host '1/3 Backend jar (mvnw package)'
Push-Location "$root\backend"
try { & .\mvnw.cmd -q -B package -DskipTests; if ($LASTEXITCODE -ne 0) { throw 'backend build failed' } } finally { Pop-Location }

Write-Host '2/3 Frontend files (npm run build)'
Push-Location "$root\frontend"
try {
    if (-not (Test-Path node_modules)) { npm ci; if ($LASTEXITCODE -ne 0) { throw 'npm ci failed' } }
    npm run build; if ($LASTEXITCODE -ne 0) { throw 'frontend build failed' }
} finally { Pop-Location }

Write-Host '3/3 Docker images (docker compose build)'
Push-Location $root
try { docker compose build; if ($LASTEXITCODE -ne 0) { throw 'image build failed' } } finally { Pop-Location }

Write-Host 'Done. Start everything with: docker compose up -d   then open http://localhost:8088'
