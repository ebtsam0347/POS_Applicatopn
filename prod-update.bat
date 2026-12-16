@echo off
rem Backup, then rebuild and restart the live system with the current code.
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0scripts\prod-update.ps1"
pause
