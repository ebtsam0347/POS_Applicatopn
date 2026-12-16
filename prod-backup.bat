@echo off
rem Takes a database backup now (into the backups folder).
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0scripts\backup.ps1"
pause
