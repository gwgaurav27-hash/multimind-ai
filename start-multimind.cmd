@echo off
setlocal
set "DASHBOARD_URL=http://localhost:8080/dashboard.html"

powershell.exe -NoProfile -ExecutionPolicy Bypass -Command ^
 "try { $response = Invoke-WebRequest -UseBasicParsing -Uri '%DASHBOARD_URL%' -TimeoutSec 3; if ($response.StatusCode -eq 200) { Start-Process '%DASHBOARD_URL%'; exit 0 } } catch {}; exit 1"
if not errorlevel 1 exit /b 0

start "MultiMind AI backend" cmd.exe /k ""%~dp0mvnw.cmd" spring-boot:run"

powershell.exe -NoProfile -ExecutionPolicy Bypass -Command ^
 "$url = '%DASHBOARD_URL%'; $deadline = (Get-Date).AddSeconds(180); do { try { $response = Invoke-WebRequest -UseBasicParsing -Uri $url -TimeoutSec 3; if ($response.StatusCode -eq 200) { Start-Process $url; exit 0 } } catch {}; Start-Sleep -Seconds 2 } while ((Get-Date) -lt $deadline); Write-Error 'MultiMind did not start. Check the backend window for details.'; exit 1"
if errorlevel 1 exit /b 1
