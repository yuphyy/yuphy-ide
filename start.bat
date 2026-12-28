@echo off
rem Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
rem yuphy IDE for Windows: the first start builds the program, the next ones just open it.
rem Options are the same as in launchers\start.ps1: --rebuild, --exe, --run, or a folder to open.
powershell.exe -NoProfile -ExecutionPolicy Bypass -File "%~dp0launchers\start.ps1" %*
if errorlevel 1 pause
