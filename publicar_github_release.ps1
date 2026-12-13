param(
    [string]$RepoName = "hack-solver-cyberpunk-2077",
    [string]$Tag = "v1.0.0"
)

$ErrorActionPreference = "Stop"
Set-Location $PSScriptRoot

$gh = (Get-Command gh -ErrorAction SilentlyContinue).Source
if (-not $gh) {
    $defaultGh = "C:\Program Files\GitHub CLI\gh.exe"
    if (Test-Path $defaultGh) {
        $gh = $defaultGh
    } else {
        Write-Host "ERRO: GitHub CLI (gh.exe) não encontrado. Instale com: winget install GitHub.cli" -ForegroundColor Red
        exit 1
    }
}

$apkPath = Join-Path $PSScriptRoot "release-package\HackSolver2077-release.apk"
$notesPath = Join-Path $PSScriptRoot "release-package\RELEASE_NOTES.md"
if (-not (Test-Path $apkPath)) {
    Write-Host "ERRO: APK não encontrado em $apkPath" -ForegroundColor Red
    exit 1
}

Write-Host "1/5 Verificando login no GitHub..." -ForegroundColor Cyan
$prevPref = $ErrorActionPreference
$ErrorActionPreference = "Continue"
& $gh auth status 2>&1 | Out-Null
$loggedIn = ($LASTEXITCODE -eq 0)
$ErrorActionPreference = $prevPref

if (-not $loggedIn) {
    Write-Host "Abrindo login no navegador (GitHub CLI)..." -ForegroundColor Yellow
    & $gh auth login -h github.com -p https -w
    if ($LASTEXITCODE -ne 0) {
        Write-Host "Login cancelado ou falhou." -ForegroundColor Red
        exit 1
    }
}

& $gh auth setup-git

Write-Host "2/5 Verificando repositório remoto..." -ForegroundColor Cyan
$originUrl = ""
$prevPref = $ErrorActionPreference
$ErrorActionPreference = "Continue"
$originUrl = (git remote get-url origin 2>$null)
$hasOrigin = ($LASTEXITCODE -eq 0 -and -not [string]::IsNullOrWhiteSpace($originUrl))
$ErrorActionPreference = $prevPref

if (-not $hasOrigin) {
    Write-Host "Criando repositório público '$RepoName' e enviando código..." -ForegroundColor Cyan
    & $gh repo create $RepoName --public --source=. --remote=origin --push
    if ($LASTEXITCODE -ne 0) { exit 1 }
} else {
    Write-Host "Enviando branch main para $originUrl..." -ForegroundColor Cyan
    git push -u origin main
    if ($LASTEXITCODE -ne 0) { exit 1 }
}

Write-Host "3/5 Enviando tag $Tag..." -ForegroundColor Cyan
git push origin $Tag --force

Write-Host "4/5 Publicando GitHub Release $Tag com o APK..." -ForegroundColor Cyan
$prevPref = $ErrorActionPreference
$ErrorActionPreference = "Continue"
& $gh release view $Tag 2>&1 | Out-Null
$releaseExists = ($LASTEXITCODE -eq 0)
$ErrorActionPreference = $prevPref

if (-not $releaseExists) {
    & $gh release create $Tag $apkPath `
        --title "Hack Solver 2077 $Tag" `
        --notes-file $notesPath `
        --latest
} else {
    & $gh release upload $Tag $apkPath --clobber
}

if ($LASTEXITCODE -ne 0) {
    Write-Host "Falha ao criar GitHub Release." -ForegroundColor Red
    exit 1
}

Write-Host "5/5 Publicado com sucesso! Link do Release:" -ForegroundColor Green
& $gh release view $Tag --json url -q ".url"
