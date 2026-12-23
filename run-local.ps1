# Local normal startup (in-memory queue + caffeine cache + copy of pre-upgrade DB)
# Usage: powershell -File .\run-local.ps1
# Prereq: boot jar produced by .\build-monolith.ps1 -Backend -SkipDocker
# Optional env: LOCAL_DB_URL (default lh_cloud_thingsboard_upg) / LOCAL_DB_USERNAME / LOCAL_DB_PASSWORD
$ErrorActionPreference = 'Stop'

$java = 'C:\dev\Java\jdk-17.0.19+10\bin\java.exe'
$root = $PSScriptRoot
$jar  = Join-Path $root 'application\target\thingsboard-4.3.1.9-boot.jar'
if (-not (Test-Path $jar)) {
    throw "Jar not found: $jar. Build it first with .\build-monolith.ps1 -Backend -SkipDocker"
}

# Guard: jar must be a fresh build containing local config
Add-Type -AssemblyName System.IO.Compression.FileSystem
$zip = [System.IO.Compression.ZipFile]::OpenRead($jar)
$hasLocalConfig = $zip.Entries | Where-Object { $_.FullName -eq 'BOOT-INF/classes/thingsboard-local.yml' }
$zip.Dispose()
if (-not $hasLocalConfig) {
    throw "Stale jar: BOOT-INF/classes/thingsboard-local.yml missing. Rebuild with .\build-monolith.ps1 -Backend -SkipDocker"
}

# Guard: only allow test/copy databases
$dbUrl = if ($env:LOCAL_DB_URL) { $env:LOCAL_DB_URL } else { 'jdbc:postgresql://10.0.3.133:5500/lh_cloud_thingsboard_upg' }
if ($dbUrl -notmatch '(_upg|_test)') {
    throw "Refused: target '$dbUrl' is not a test/copy database (name must contain _upg or _test)"
}

Write-Host "jar   : $jar"
Write-Host "mtime : $((Get-Item $jar).LastWriteTime)"
Write-Host "target: $dbUrl"
Write-Host ""

& $java -cp $jar `
    '-Dloader.main=org.thingsboard.server.ThingsboardServerApplication' `
    '-Dspring.profiles.active=local' `
    '-Dserver.port=8080' `
    "-Dqueue.calculated_fields.rocks_db_path=$env:TEMP\tb-local\cf_states" `
    'org.springframework.boot.loader.launch.PropertiesLauncher'
