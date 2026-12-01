$ErrorActionPreference = 'Stop'
Set-Location -LiteralPath $PSScriptRoot
$project = 'project-daitsu'
$target = 'functions:daitssue-community-live:refresh_community_every_five_minutes'
function Check-Exit($label) { if ($LASTEXITCODE -ne 0) { throw "$label failed ($LASTEXITCODE)" } }
try {
    $firebase = Get-Command firebase.cmd -ErrorAction SilentlyContinue
    if (!$firebase) { $firebase = Get-Command firebase -ErrorAction SilentlyContinue }
    if (!$firebase) { throw 'Firebase CLI not found. Install firebase-tools and log in.' }
    $venvPython = Join-Path $PSScriptRoot 'community_functions\venv\Scripts\python.exe'
    if (!(Test-Path $venvPython)) {
        & py -3.11 -m venv community_functions\venv
        Check-Exit 'Python 3.11 venv'
    }
    & $venvPython -m pip install -r community_functions\requirements.txt
    Check-Exit 'pip install'
    & $venvPython -m pip install grpcio==1.76.0 grpcio-status==1.76.0 tzdata
    Check-Exit 'Windows grpc compatibility'
    Push-Location community_functions
    try {
        & $venvPython -c "import main; assert callable(main.refresh_community_every_five_minutes); print('Community function import OK')"
        Check-Exit 'Function import'
    } finally { Pop-Location }
    $env:FUNCTIONS_DISCOVERY_TIMEOUT = '60'
    $env:PATH = (Join-Path $PSScriptRoot 'community_functions\venv\Scripts') + ';' + $env:PATH
    Write-Host "Deploying only $target to $project"
    & $firebase.Source deploy --only $target --project $project
    Check-Exit 'Community function deployment'
    Write-Host 'Community function deployed. Check Cloud Scheduler and Firestore.' -ForegroundColor Green
    Write-Host 'Rules are separate: firebase deploy --only firestore:rules --project project-daitsu'
} catch { Write-Host $_.Exception.Message -ForegroundColor Red; exit 1 }
