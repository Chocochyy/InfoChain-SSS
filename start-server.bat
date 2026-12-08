@echo off
title InfoChain Next.js Dev Server
cd /d "%~dp0"
echo Memulai InfoChain Next.js Development Server...
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0server.ps1"
pause
