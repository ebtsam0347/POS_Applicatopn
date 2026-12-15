@echo off
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0scripts\dev-test.ps1"
echo.
echo Tests finished. See logs\test-status.txt
pause
