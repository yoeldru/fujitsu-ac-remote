@echo off
rem נכתב: 2026-12-29 23:00 - התקנת שרת הבית (מבקש הרשאת מנהל ומריץ את הסקריפט)
net session >nul 2>&1
if %errorlevel% neq 0 (
  powershell -NoProfile -Command "Start-Process -FilePath '%~f0' -Verb RunAs"
  exit /b
)
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0install-server.ps1"
