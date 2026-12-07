<#
.SYNOPSIS
  Runs the API with the "prod" profile against Supabase, reading settings from .env.prod.

.DESCRIPTION
  1. Copy .env.example to .env.prod (git ignores .env.prod) and fill in the Supabase values.
  2. Run:  .\scripts\run-prod.ps1        (builds the jar first if it is missing)

  DB_URL may be the JDBC URL, or the "URI" connection string Supabase shows
  (postgresql://user:password@host:5432/postgres); the script converts it to JDBC and takes the
  user and password from it when DB_USERNAME / DB_PASSWORD are not set.
  If JWT_SECRET is not set, a random one is generated for this run only (tokens stop working
  when the API restarts). Values are never printed.
#>
param(
    [string]$EnvFile = (Join-Path $PSScriptRoot '..\.env.prod')
)
$ErrorActionPreference = 'Stop'
$root = Resolve-Path (Join-Path $PSScriptRoot '..')

if (-not (Test-Path $EnvFile)) {
    throw "Missing $EnvFile. Copy .env.example to .env.prod and fill in the Supabase values."
}

# Read KEY=VALUE lines; ignore blank lines and comments.
$settings = @{}
foreach ($line in Get-Content $EnvFile) {
    $trimmed = $line.Trim()
    if ($trimmed -eq '' -or $trimmed.StartsWith('#')) { continue }
    $eq = $trimmed.IndexOf('=')
    if ($eq -lt 1) { continue }
    $key = $trimmed.Substring(0, $eq).Trim()
    $value = $trimmed.Substring($eq + 1).Trim().Trim('"').Trim("'")
    if ($value -ne '') { $settings[$key] = $value }
}

# Accept the URI form that Supabase shows and turn it into a JDBC URL.
if ($settings['DB_URL'] -match '^postgres(ql)?://') {
    $uri = [System.Uri]$settings['DB_URL']
    if ($uri.UserInfo) {
        $parts = $uri.UserInfo.Split(':', 2)
        if (-not $settings['DB_USERNAME']) { $settings['DB_USERNAME'] = [System.Uri]::UnescapeDataString($parts[0]) }
        if ($parts.Count -gt 1 -and -not $settings['DB_PASSWORD']) {
            $settings['DB_PASSWORD'] = [System.Uri]::UnescapeDataString($parts[1])
        }
    }
    $port = if ($uri.Port -gt 0) { $uri.Port } else { 5432 }
    $settings['DB_URL'] = "jdbc:postgresql://$($uri.Host):$port$($uri.AbsolutePath)?sslmode=require"
}

$settings['SPRING_PROFILES_ACTIVE'] = 'prod'
if (-not $settings['JWT_SECRET']) {
    $bytes = New-Object byte[] 32
    [System.Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($bytes)
    $settings['JWT_SECRET'] = [Convert]::ToBase64String($bytes)
    Write-Host 'JWT_SECRET not set: using a random key for this run only.'
}

$missing = @('DB_URL', 'DB_USERNAME', 'DB_PASSWORD', 'FRONTEND_ORIGIN') |
    Where-Object { -not $settings[$_] -or $settings[$_].Contains('<') }
if ($missing) {
    throw "Fill in these values in ${EnvFile}: $($missing -join ', ')"
}
if ($settings['DB_URL'] -notmatch 'sslmode=') {
    Write-Warning 'DB_URL has no sslmode; Supabase needs ?sslmode=require.'
}

foreach ($key in $settings.Keys) {
    [Environment]::SetEnvironmentVariable($key, $settings[$key], 'Process')
}

$jar = Join-Path $root 'target\task-manager-api-0.0.1-SNAPSHOT.jar'
if (-not (Test-Path $jar)) {
    Write-Host 'Building the jar (tests skipped)...'
    Push-Location $root
    try { & .\mvnw.cmd -B -ntp -q -DskipTests package; if ($LASTEXITCODE) { throw 'Build failed' } }
    finally { Pop-Location }
}

$port = if ($settings['PORT']) { $settings['PORT'] } else { '8080' }
$dbHost = ([regex]'//([^/:?]+)').Match($settings['DB_URL']).Groups[1].Value
Write-Host "Starting the API on port $port with profile prod (database host: $dbHost)"
& java -jar $jar
