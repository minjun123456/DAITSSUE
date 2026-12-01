$ErrorActionPreference = 'Stop'
Set-Location -LiteralPath $PSScriptRoot
$project = 'project-daitsu'
$target = 'functions:daitssue-news-live:refresh_news_every_minute,functions:daitssue-news-live:send_news_notifications,functions:daitssue-news-live:notify_comment_reply,firestore:rules'
function Check-Exit($label) {
    if ($LASTEXITCODE -ne 0) { throw "$label failed (exit $LASTEXITCODE). See the output above." }
}
try {
    if (!(Test-Path 'firebase.json') -or !(Test-Path 'functions/main.py')) { throw 'Project files are missing.' }
    $config = Get-Content firebase.json -Raw | ConvertFrom-Json
    if (!($config.functions | Where-Object { $_.codebase -eq 'daitssue-news-live' -and $_.source -eq 'functions' -and $_.runtime -eq 'python311' })) { throw 'Unexpected Firebase codebase or runtime.' }
    $firebase = Get-Command firebase.cmd -ErrorAction SilentlyContinue
    if (!$firebase) { $firebase = Get-Command firebase -ErrorAction SilentlyContinue }
    if (!$firebase) { throw 'Firebase CLI is not installed. Run npm install -g firebase-tools.' }
    $venvPython = Join-Path $PSScriptRoot 'functions\venv\Scripts\python.exe'
    if (!(Test-Path $venvPython)) {
        Write-Host 'Creating Python 3.11 virtual environment...'
        if (Get-Command py -ErrorAction SilentlyContinue) {
            & py -3.11 -m venv functions\venv
            Check-Exit 'Python 3.11 venv creation (install Python 3.11 if missing)'
        } else {
            & python -c "import sys; assert sys.version_info[:2] == (3,11), 'Python 3.11 required'"
            Check-Exit 'Python version check'
            & python -m venv functions\venv
            Check-Exit 'venv creation'
        }
    }
    & $venvPython -c "import sys; assert sys.version_info[:2] == (3,11), 'Python 3.11 required'"
    Check-Exit 'venv Python version check'
    & $venvPython -m pip install -r functions\requirements.txt
    Check-Exit 'Dependency installation'
    & $venvPython -m pip install grpcio==1.76.0 grpcio-status==1.76.0 tzdata
    Check-Exit 'Windows compatibility dependencies'
    Push-Location functions
    try {
        & $venvPython -c "import main; assert all(callable(getattr(main,n)) for n in ('refresh_news_every_minute','send_news_notifications','notify_comment_reply')); print('Function imports OK')"
        Check-Exit 'Function import'
    } finally { Pop-Location }
    $env:FUNCTIONS_DISCOVERY_TIMEOUT = "60"
    $env:PATH = (Join-Path $PSScriptRoot 'functions\venv\Scripts') + ';' + $env:PATH
    Write-Host "Deploying only $target to $project ..."
    & $firebase.Source deploy --only $target --project $project
    Check-Exit 'Firebase deployment'
    Write-Host 'Deployment completed. Check Firestore news_rankings/current after scheduled execution.' -ForegroundColor Green
    Write-Host 'The script deploys the three named functions and Firestore rules; it does not change secrets.'
} catch {
    Write-Host $_.Exception.Message -ForegroundColor Red
    exit 1
}
