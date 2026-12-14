@echo off
setlocal
for /f "usebackq tokens=*" %%i in (`"%ProgramFiles(x86)%\Microsoft Visual Studio\Installer\vswhere.exe" -latest -products * -requires Microsoft.VisualStudio.Component.VC.Tools.x86.x64 -property installationPath`) do set "VS=%%i"
if not defined VS exit /b 2
call "%VS%\VC\Auxiliary\Build\vcvars64.bat" >nul
if errorlevel 1 exit /b 3
if not exist "%~1" mkdir "%~1"
cl /nologo /std:c++20 /O2 /EHsc /bigobj /MT /utf-8 /Fo"%~2\cloud.obj" /Fe"%~1\DiskGramCloud.exe" "%~dp0cloud.cpp" CldApi.lib Winhttp.lib User32.lib windowsapp.lib advapi32.lib shell32.lib ole32.lib uuid.lib
exit /b %errorlevel%
