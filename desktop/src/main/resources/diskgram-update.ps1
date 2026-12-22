param(
    [ValidateSet('Detect','Apply','Restart')][string]$Mode,
    [string]$Launcher, [string]$Package, [string]$Digest, [int]$AppPid,
    [string]$ProfileName, [string]$Signal
)
$ErrorActionPreference = 'Stop'
$exe = Get-Item -LiteralPath $Launcher
if ($exe.Name -ne 'DiskGram.exe') { throw 'Unexpected launcher' }
$root = $exe.Directory.FullName
if ($Mode -eq 'Detect') {
    $keys = @('HKCU:\Software\Microsoft\Windows\CurrentVersion\Uninstall\*',
              'HKLM:\Software\Microsoft\Windows\CurrentVersion\Uninstall\*')
    foreach ($product in Get-ItemProperty $keys -ErrorAction SilentlyContinue) {
        if ($product.DisplayName -ne 'DiskGram') { continue }
        $location = ([string]$product.InstallLocation).TrimEnd('\')
        $icon = ([string]$product.DisplayIcon -replace ',\d+$','').Trim('"')
        if ($location -eq $root -or $icon -eq $exe.FullName) { 'msi'; return }
    }
    'portable'
    return
}
$restart = $Mode -eq 'Restart'
if ($restart) {
    if ($AppPid -le 0 -or ($ProfileName -ne '.' -and $ProfileName -notmatch '^[a-z0-9_-]{1,24}$')) { throw 'Invalid restart request' }
    if ((Get-FileHash -LiteralPath $Package -Algorithm SHA256).Hash -ne $Digest) { throw 'Invalid update digest' }
    [IO.File]::WriteAllText($Signal, 'ready')
}
if ($AppPid -gt 0) { Get-Process -Id $AppPid -ErrorAction SilentlyContinue | Wait-Process }
$script:launchedPortable = $false
function Install-DiskGramUpdate {
    if ((Get-FileHash -LiteralPath $Package -Algorithm SHA256).Hash -ne $Digest) { throw 'Invalid update digest' }
    if ([IO.Path]::GetExtension($Package) -eq '.msi') {
        $msiexec = Join-Path $env:SystemRoot 'System32\msiexec.exe'
        $process = Start-Process -FilePath $msiexec -ArgumentList @('/i', ('"' + $Package + '"'), '/quiet', '/norestart') -WindowStyle Hidden -Wait -PassThru
        if ($process.ExitCode -notin @(0,3010)) { throw "MSI exited with $($process.ExitCode)" }
        return
    }
    if ([IO.Path]::GetExtension($Package) -ne '.zip') { throw 'Unexpected package type' }
    $stage = Join-Path $root ('.diskgram-update-' + [Guid]::NewGuid().ToString('N'))
    $previous = Join-Path $stage 'previous'
    $expanded = Join-Path $stage 'expanded'
    New-Item -ItemType Directory -Path $previous,$expanded | Out-Null
    $saved = @()
    $installed = @()
    $managed = @('app','runtime','DiskGram.exe')
    try {
        Expand-Archive -LiteralPath $Package -DestinationPath $expanded
        $payload = $expanded
        if (Test-Path -LiteralPath (Join-Path $expanded 'DiskGram/DiskGram.exe')) { $payload = Join-Path $expanded 'DiskGram' }
        foreach ($name in $managed) {
            if (!(Test-Path -LiteralPath (Join-Path $payload $name))) { throw "Missing component $name" }
            $current = Get-Item -LiteralPath (Join-Path $root $name)
            if ([IO.Path]::GetDirectoryName($current.FullName) -ne $root -or ($current.Attributes -band [IO.FileAttributes]::ReparsePoint)) { throw 'Invalid installed component' }
        }
        foreach ($name in $managed) {
            Move-Item -LiteralPath (Join-Path $root $name) -Destination (Join-Path $previous $name)
            $saved += $name
            Move-Item -LiteralPath (Join-Path $payload $name) -Destination (Join-Path $root $name)
            $installed += $name
        }
        if ($restart) {
            $launch = @{ FilePath = $Launcher; WorkingDirectory = $root; PassThru = $true }
            if ($ProfileName -ne '.') { $launch.ArgumentList = "--dg-profile=$ProfileName" }
            $child = Start-Process @launch
            $script:launchedPortable = $true
            # Roll back only a confirmed early crash, never a slow or normally closed window.
            if ($child.WaitForExit(12000) -and $child.ExitCode -ne 0) {
                $script:launchedPortable = $false
                throw "Portable startup failed with exit code $($child.ExitCode)"
            }
        }
    } catch {
        $failure = $_
        foreach ($name in $installed) { Move-Item -LiteralPath (Join-Path $root $name) -Destination (Join-Path $stage $name) }
        foreach ($name in $saved) { Move-Item -LiteralPath (Join-Path $previous $name) -Destination (Join-Path $root $name) }
        throw $failure
    }
    # The former installation remains recoverable from the user's recycle bin.
    $folder = Get-Item -LiteralPath $stage
    if ($folder.Parent.FullName -eq $root -and $folder.Name -match '^\.diskgram-update-[0-9a-f]{32}$') {
        (New-Object -ComObject Shell.Application).Namespace(10).MoveHere($folder.FullName, 20)
    }
}

try {
    Install-DiskGramUpdate
} catch {
    if ($restart) { [IO.File]::WriteAllText((Join-Path $PSScriptRoot 'failed-restart'), 'failed') }
    throw
} finally {
    if ($restart -and !$script:launchedPortable -and (Test-Path -LiteralPath $Launcher -PathType Leaf)) {
        $launch = @{ FilePath = $Launcher; WorkingDirectory = $root }
        if ($ProfileName -ne '.') { $launch.ArgumentList = "--dg-profile=$ProfileName" }
        Start-Process @launch
    }
}
