@echo off
rem ============================================================
rem  Start the AI consult Agent service (FastAPI / uvicorn, port 8010)
rem  Usage: double-click this file, or run  start.bat  in a terminal.
rem
rem  NOTE: this file is intentionally ASCII-only.
rem  cmd.exe parses .bat files using the OEM code page (936/GBK on a
rem  Chinese Windows), so UTF-8 Chinese text inside a .bat gets mangled
rem  and can even break command parsing. Keep it ASCII.
rem ============================================================
setlocal
cd /d "%~dp0"
chcp 65001 >nul

set "PY=%~dp0.venv\Scripts\python.exe"

if not exist "%PY%" (
    echo [ERROR] virtual env not found: %PY%
    echo         run these in the consult-agent folder first:
    echo             python -m venv .venv
    echo             .venv\Scripts\python.exe -m pip install -r requirements.txt
    pause
    exit /b 1
)

if not exist "%~dp0.env" (
    echo [ERROR] .env not found.
    echo         copy .env.example .env  and fill in DEEPSEEK_API_KEY
    pause
    exit /b 1
)

rem self-check deps; auto install when missing
"%PY%" -c "import uvicorn, fastapi, langchain, langgraph" >nul 2>&1
if errorlevel 1 (
    echo [1/2] dependencies missing, installing requirements.txt ...
    "%PY%" -m pip install -q -r requirements.txt
    if errorlevel 1 (
        echo [ERROR] pip install failed, check your network and retry
        pause
        exit /b 1
    )
)

echo [2/2] starting: http://127.0.0.1:8010   ^(Ctrl+C to stop^)
echo       health : http://127.0.0.1:8010/api/v1/health
echo.
"%PY%" -m app.main

echo.
echo service exited ^(code %errorlevel%^).
echo If you see error 10048 above, port 8010 is already in use by another instance.
pause
