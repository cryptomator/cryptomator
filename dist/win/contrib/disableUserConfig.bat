@echo off
:: Batch wrapper for PowerShell script to disable user configuration in Cryptomator
:: This is executed as a Custom Action during MSI installation
:: This file must be located in the INSTALLDIR

:: Change to INSTALLDIR (/d also switches the drive)
cd /d %~dp0
:: Execute the PowerShell script, calling the interpreter and the script by full path:
:: cmd.exe resolves a bare command name from the current directory before the PATH
"%SystemRoot%\System32\WindowsPowerShell\v1.0\powershell.exe" -NoLogo -NoProfile -NonInteractive -ExecutionPolicy RemoteSigned -File "%~dp0disableUserConfig.ps1"

:: Return the exit code from PowerShell
exit /b %ERRORLEVEL%