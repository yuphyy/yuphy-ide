@echo off
rem yuphy IDE for Windows: the first start builds the program, the next ones just open it.
rem Options are the same as in start.ps1: --rebuild, --exe, --run, or a folder to open.
powershell.exe -NoProfile -ExecutionPolicy Bypass -File "%~dp0start.ps1" %*
if errorlevel 1 pause
