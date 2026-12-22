# Exercise the packaged updater with disposable launchers. No installed application is touched.
$ErrorActionPreference = 'Stop'
$testRoot = Join-Path ([IO.Path]::GetTempPath()) ('DiskGram update test ' + [Guid]::NewGuid().ToString('N'))
$root = Join-Path $testRoot 'current'
$payload = Join-Path $testRoot 'payload/DiskGram'
$package = Join-Path $testRoot 'DiskGram-9.0-portable.zip'
$launcher = Join-Path $root 'DiskGram.exe'
$signal = Join-Path $testRoot 'ready'
$scriptFile = Join-Path $testRoot 'update.ps1'
$receipt = Join-Path $root 'launched.txt'
foreach ($dir in @($root, $payload)) {
    New-Item -ItemType Directory -Path "$dir/app","$dir/runtime" -Force | Out-Null
    Set-Content "$dir/app/version.txt" $dir
    Set-Content "$dir/runtime/version.txt" $dir
}
Copy-Item -LiteralPath "$PSScriptRoot/../src/main/resources/diskgram-update.ps1" -Destination $scriptFile
Add-Type -OutputAssembly "$payload/DiskGram.exe" -OutputType WindowsApplication -TypeDefinition @"
using System;
using System.IO;
class Stub {
    static void Main(string[] args) {
        File.WriteAllText(Path.Combine(AppDomain.CurrentDomain.BaseDirectory,"launched.txt"), "OK " + String.Join(" ",args));
    }
}
"@
Copy-Item -LiteralPath "$payload/DiskGram.exe" -Destination $launcher
Compress-Archive -LiteralPath $payload -DestinationPath $package
$digest = (Get-FileHash -LiteralPath $package).Hash
if ((& $scriptFile Detect $launcher) -ne 'portable') { throw 'Wrong mode' }
try {
    & $scriptFile Restart $launcher $package ('0' * 64) 2147483647 '.' $signal
    throw 'Corrupted package accepted'
} catch {
    if ($_.Exception.Message -ne 'Invalid update digest') { throw }
}
if (Test-Path -LiteralPath $signal) { throw 'Premature shutdown signal' }
& $scriptFile Apply $launcher $package $digest 0
if ((Get-Content "$root/app/version.txt") -ne $payload) { throw 'Payload missing' }
if (Test-Path -LiteralPath $receipt) { throw 'Ordinary exit must not reopen the app' }
& $scriptFile Restart $launcher $package $digest 2147483647 'work' $signal
for ($i=0; $i -lt 50 -and !(Test-Path -LiteralPath $receipt); $i++) { Start-Sleep -Milliseconds 100 }
if ((Get-Content $receipt) -ne 'OK --dg-profile=work') { throw 'Profile not restored' }
if (!(Test-Path -LiteralPath $signal)) { throw 'Helper did not signal readiness' }
Write-Output 'PASS portable, invalid digest, deferred exit, restart, profile'
# Simulate a startup failure with an isolated launcher and verify restoration.
$bad = Join-Path $testRoot 'bad/DiskGram'
New-Item -ItemType Directory -Path "$bad/app","$bad/runtime" -Force | Out-Null
Set-Content "$bad/app/version.txt" 'broken'
Set-Content "$bad/runtime/version.txt" 'broken'
Add-Type -OutputAssembly "$bad/DiskGram.exe" -OutputType WindowsApplication -TypeDefinition 'class BrokenStub { static int Main() { return 13; } }'
$badPackage = Join-Path $testRoot 'DiskGram-9.1-portable.zip'
Compress-Archive -LiteralPath $bad -DestinationPath $badPackage
try {
    & $scriptFile Restart $launcher $badPackage (Get-FileHash -LiteralPath $badPackage).Hash 2147483647 '.' $signal
    throw 'Early crash not detected'
} catch {
    if ($_.Exception.Message -ne 'Portable startup failed with exit code 13') { throw }
}
if ((Get-Content "$root/app/version.txt") -ne $payload) { throw 'Portable rollback failed' }
Write-Output 'PASS portable rollback after startup failure'
# Check the Windows Installer arguments and failure handling without installing a real MSI.
$msi = Join-Path $testRoot 'DiskGram-9.0.msi'
Set-Content -LiteralPath $msi -Value 'fixture'
$msiHash = (Get-FileHash -LiteralPath $msi).Hash
$record = @{ launched = 0 }
$record.installerExit = 0
function Start-Process {
    param($FilePath, $ArgumentList, $WindowStyle, [switch]$Wait, [switch]$PassThru, $WorkingDirectory)
    if ($FilePath -eq $launcher) {
        if ($ArgumentList) { throw 'Unexpected profile' }
        $record.launched++
        return
    }
    if ($FilePath -ne "$env:SystemRoot\System32\msiexec.exe" -or !$Wait -or !$PassThru -or
        $ArgumentList -notcontains '/quiet' -or $ArgumentList -notcontains '/norestart' -or
        $ArgumentList -notcontains ('"' + $msi + '"')) { throw 'Invalid installer command' }
    [PSCustomObject]@{ ExitCode = $record.installerExit }
}
& $scriptFile Restart $launcher $msi $msiHash 2147483647 '.' $signal
if ($record.launched -ne 1) { throw 'Expected MSI restart' }
$record.installerExit = 1603
try {
    & $scriptFile Restart $launcher $msi $msiHash 2147483647 '.' $signal
    throw 'Failed MSI reported success'
} catch {
    if ($_.Exception.Message -ne 'MSI exited with 1603') { throw }
}
if ($record.launched -ne 2 -or !(Test-Path "$testRoot/failed-restart")) { throw 'Missing recovery' }
Write-Output 'PASS simulated MSI success, failure and recovery'
