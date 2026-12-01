@echo off
cd /d "%~dp0"
powershell.exe -NoProfile -ExecutionPolicy Bypass -File "%~dp0deploy_news.ps1"
if errorlevel 1 (
    echo Deployment did not finish. Copy the error above.
) else (
    echo Deployment finished. Check news_rankings/current in Firestore.
)
pause
