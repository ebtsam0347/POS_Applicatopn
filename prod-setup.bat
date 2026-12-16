@echo off
rem First-time setup of the live system (Docker Desktop must be running). Safe to run again.
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0scripts\prod-setup.ps1"
pause
