@echo off
chcp 65001 >nul
setlocal
title Auth API Test (curl batch)
color 0A

set "HOST=http://localhost:8090"
set "TMPD=%TEMP%\api_test_%RANDOM%"
if exist "%TMPD%" rd /s /q "%TMPD%" 2>nul
mkdir "%TMPD%" 2>nul

echo.
echo ================================================================
echo    Auth API Test  (curl batch version)
echo    Target : %HOST%
echo    Step 1 : Start AuthApplication in IDEA (port 8090)
echo    Step 2 : Double-click this file
echo ================================================================
echo.

REM ---------- connectivity check ----------
curl.exe -s -m 3 -o nul "%HOST%/admin/login"
if errorlevel 1 (
    echo [ERROR] Cannot connect to %HOST%
    echo         Start AuthApplication in IDEA first, then run this again.
    echo.
    pause
    exit /b 1
)
echo [OK] Server is up. Running all tests...
echo.

echo -------- 1. Admin login (correct)            expect code=200 --------
curl.exe -s -X POST "%HOST%/admin/login" -H "Content-Type: application/json" -d "{\"username\":\"admin\",\"password\":\"123456\"}" -o "%TMPD%\login.json"
type "%TMPD%\login.json"
echo.
echo.
powershell -NoProfile -Command "$r = ConvertFrom-Json (Get-Content -Raw -Encoding UTF8 -LiteralPath '%TMPD%\login.json'); [System.IO.File]::WriteAllText('%TMPD%\token.txt', [string]$r.data.token)" >nul 2>&1
set /p TOKEN=<"%TMPD%\token.txt"
if defined TOKEN (echo   [OK] token captured, requests below will use it) else (echo   [!] token NOT captured, token-required requests will 401)
echo.

echo -------- 2. Admin login (wrong password)     expect code=4001 --------
curl.exe -s -X POST "%HOST%/admin/login" -H "Content-Type: application/json" -d "{\"username\":\"admin\",\"password\":\"wrong\"}"
echo.
echo.
echo -------- 3. Admin login (user not exist)     expect code=4001 (same msg as #2) --------
curl.exe -s -X POST "%HOST%/admin/login" -H "Content-Type: application/json" -d "{\"username\":\"notexist\",\"password\":\"123456\"}"
echo.
echo.
echo -------- 4. Admin login (account disabled)   expect code=4001 --------
curl.exe -s -X POST "%HOST%/admin/login" -H "Content-Type: application/json" -d "{\"username\":\"disabled\",\"password\":\"123456\"}"
echo.
echo.

echo -------- 5. Admin info (with token)          expect code=200 --------
curl.exe -s "%HOST%/admin/info" -H "token: %TOKEN%"
echo.
echo.
echo -------- 6. Admin info (no token)            expect code=401 --------
curl.exe -s "%HOST%/admin/info"
echo.
echo.

echo -------- 7. Get by id=4 (wangwu, with token) expect code=200 + data --------
curl.exe -s "%HOST%/admin/employee/4" -H "token: %TOKEN%"
echo.
echo.
echo -------- 8. Get by id=999 (not exist, with token) expect code=200 + data=null (NOT 500) --------
curl.exe -s "%HOST%/admin/employee/999" -H "token: %TOKEN%"
echo.
echo.
echo -------- 9. Get by id=3 (no token)           expect code=401 --------
curl.exe -s "%HOST%/admin/employee/3"
echo.
echo.

echo -------- 10. Create account wangwu_test (with token) expect code=200; re-run shows "already exists" --------
curl.exe -s -X POST "%HOST%/admin/employee" -H "Content-Type: application/json" -H "token: %TOKEN%" -d "{\"username\":\"wangwu_test\",\"password\":\"123456\",\"name\":\"tester\",\"phone\":\"13800000009\",\"role\":\"EMPLOYEE\"}"
echo.
echo.

echo -------- 11. Change password (wrong old pwd) expect code=4001 --------
curl.exe -s -X PUT "%HOST%/admin/password" -H "Content-Type: application/json" -H "token: %TOKEN%" -d "{\"oldPassword\":\"wrong\",\"newPassword\":\"654321\"}"
echo.
echo.

echo -------- 12. Send SMS code (valid phone)     expect code=200 --------
curl.exe -s -X POST "%HOST%/user/sendCode?phone=13800001111"
echo.
echo   [NOTE] SMS code is RANDOM now, check the [SMS-code] line in the IDEA console.
echo.
echo -------- 13. Send SMS code (bad phone)       expect code=4001 --------
curl.exe -s -X POST "%HOST%/user/sendCode?phone=12345"
echo.
echo.

echo -------- 14. User login (optional, needs SMS code) --------
echo   Copy the 6-digit code from the [SMS-code] line in IDEA console, then paste here.
set /p CODE=  Enter SMS code (press Enter to skip):
if defined CODE (
    curl.exe -s -X POST "%HOST%/user/login" -H "Content-Type: application/json" -d "{\"phone\":\"13800001111\",\"code\":\"%CODE%\"}"
    echo.
) else (
    echo   [SKIP] no code entered
)
echo.

echo ================================================================
echo    ALL TESTS DONE
echo ================================================================
rd /s /q "%TMPD%" 2>nul
echo.
pause
