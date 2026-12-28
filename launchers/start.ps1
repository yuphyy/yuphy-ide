# Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
# yuphy IDE for Windows: the first start builds the program, the next ones just open it.
#
#   start.bat [folder]      open the program (and a project)
#   start.bat --rebuild     build it again
#   start.bat --exe         make yuphy.exe, one file that just opens (the same as make-exe.bat)
#   start.bat --build-only  build and do not open
#   start.bat --run         run from the sources without packaging
#
# Only ASCII here: Windows PowerShell 5 reads files without a mark in the local encoding.
$ErrorActionPreference = 'Stop'
$ProgressPreference = 'SilentlyContinue'

$rebuild = $false
$single = $false
$buildOnly = $false
$run = $false
$folder = $null
foreach ($a in $args) {
    if ($a -eq '--rebuild') { $rebuild = $true }
    elseif ($a -eq '--exe') { $single = $true }
    elseif ($a -eq '--build-only') { $buildOnly = $true }
    elseif ($a -eq '--run') { $run = $true }
    elseif (Test-Path -LiteralPath $a -PathType Container) { $folder = (Resolve-Path -LiteralPath $a).Path }
    else { Write-Host "Unknown option or folder: $a"; exit 1 }
}

$projectRoot = Split-Path -Parent $PSScriptRoot
Set-Location -LiteralPath $projectRoot
$exe = Join-Path $projectRoot 'build\compose\binaries\main\app\yuphy\yuphy.exe'
$mark = Join-Path $projectRoot 'build\.built'

# A JDK from 21 to 25 with a compiler and jpackage.
function Test-Jdk([string]$dir) {
    if (-not $dir) { return $false }
    if (-not (Test-Path -LiteralPath (Join-Path $dir 'bin\javac.exe'))) { return $false }
    if (-not (Test-Path -LiteralPath (Join-Path $dir 'bin\jpackage.exe'))) { return $false }
    $release = Join-Path $dir 'release'
    if (-not (Test-Path -LiteralPath $release)) { return $false }
    $line = Get-Content -LiteralPath $release | Where-Object { $_ -match '^JAVA_VERSION="(\d+)' } | Select-Object -First 1
    if (-not $line) { return $false }
    $major = [int]([regex]::Match($line, '\d+').Value)
    return ($major -ge 21) -and ($major -le 25)
}

function Find-Jdk {
    $places = @()
    $own = Join-Path $projectRoot '.jdk'
    if (Test-Path -LiteralPath $own) { $places += Get-ChildItem -LiteralPath $own -Directory | ForEach-Object { $_.FullName } }
    if ($env:JAVA_HOME) { $places += $env:JAVA_HOME }
    $javac = Get-Command javac.exe -ErrorAction SilentlyContinue | Select-Object -First 1
    if ($javac) { $places += Split-Path (Split-Path $javac.Source) }
    $folders = @("$env:ProgramFiles\Eclipse Adoptium", "$env:ProgramFiles\Java", "$env:ProgramFiles\Microsoft", "$env:ProgramFiles\Zulu",
        "$env:ProgramFiles\Amazon Corretto", "$env:ProgramFiles\BellSoft", "$env:USERPROFILE\.jdks")
    foreach ($f in $folders) {
        if (Test-Path -LiteralPath $f) { $places += Get-ChildItem -LiteralPath $f -Directory | ForEach-Object { $_.FullName } }
    }
    foreach ($p in $places) { if (Test-Jdk $p) { return $p } }
    return $null
}

function Get-Jdk {
    $arch = 'x64'
    if ($env:PROCESSOR_ARCHITECTURE -eq 'ARM64') { $arch = 'aarch64' }
    Write-Host 'Java 21 was not found. Downloading it into this folder (about 200 MB)...'
    [Net.ServicePointManager]::SecurityProtocol = [Net.ServicePointManager]::SecurityProtocol -bor [Net.SecurityProtocolType]::Tls12
    $own = Join-Path $projectRoot '.jdk'
    New-Item -ItemType Directory -Force -Path $own | Out-Null
    $zip = Join-Path $own 'jdk.zip'
    Invoke-WebRequest -UseBasicParsing -Uri "https://api.adoptium.net/v3/binary/latest/21/ga/windows/$arch/jdk/hotspot/normal/eclipse" -OutFile $zip
    Write-Host 'Unpacking...'
    Expand-Archive -LiteralPath $zip -DestinationPath $own -Force
    Remove-Item -LiteralPath $zip
}

function Set-Jdk {
    $jdk = Find-Jdk
    if (-not $jdk) {
        Get-Jdk
        $jdk = Find-Jdk
        if (-not $jdk) { throw 'The downloaded Java does not start. Install a JDK 21 by hand and start again.' }
    }
    $env:JAVA_HOME = $jdk
    Write-Host "Java: $jdk"
}

function Invoke-Gradle([string[]]$tasks) {
    # programs write notes to the error stream, which is not a failure
    $ErrorActionPreference = 'Continue'
    $all = @('--no-daemon', '--console=plain') + $tasks
    & (Join-Path $projectRoot 'gradlew.bat') @all | Out-Host
    if ($LASTEXITCODE -ne 0) {
        Write-Host ''
        Write-Host 'The build has failed: the reason is above, after "What went wrong".'
        Write-Host 'If it is about the network, the build needs repo.maven.apache.org, dl.google.com, plugins.gradle.org'
        Write-Host 'and services.gradle.org. Behind a proxy, see "Proxy" in README.md.'
        exit 1
    }
}

# Puts the whole program into one exe: windows\Launcher.cs unpacks it on the first start.
function New-SingleExe {
    $csc = Join-Path $env:windir 'Microsoft.NET\Framework64\v4.0.30319\csc.exe'
    if (-not (Test-Path -LiteralPath $csc)) { $csc = Join-Path $env:windir 'Microsoft.NET\Framework\v4.0.30319\csc.exe' }
    if (-not (Test-Path -LiteralPath $csc)) { throw 'The C# compiler of Windows (.NET Framework 4) was not found.' }
    Write-Host 'Packing everything into one file...'
    $work = Join-Path $projectRoot 'build\single'
    if (Test-Path -LiteralPath $work) { Remove-Item -LiteralPath $work -Recurse -Force }
    New-Item -ItemType Directory -Path $work | Out-Null
    $zip = Join-Path $work 'app.zip'
    Add-Type -AssemblyName System.IO.Compression
    Add-Type -AssemblyName System.IO.Compression.FileSystem
    [IO.Compression.ZipFile]::CreateFromDirectory((Split-Path $exe), $zip, [IO.Compression.CompressionLevel]::Optimal, $true)
    $id = (Get-FileHash -LiteralPath $zip -Algorithm SHA256).Hash.Substring(0, 12).ToLower()
    [IO.File]::WriteAllText((Join-Path $work 'id.txt'), $id)
    $ready = Join-Path $projectRoot 'yuphy.exe'
    # short names without spaces, and the compiler works in the folder with them
    Copy-Item -LiteralPath (Join-Path $PSScriptRoot 'windows\Launcher.cs') -Destination $work
    Copy-Item -LiteralPath (Join-Path $projectRoot 'icons\icon.ico') -Destination $work
    Push-Location -LiteralPath $work
    try {
        $options = @('/nologo', '/target:winexe', '/platform:anycpu', '/optimize+', '/out:yuphy.exe', '/win32icon:icon.ico',
            '/resource:app.zip,app', '/resource:id.txt,id',
            '/r:System.dll', '/r:System.Core.dll', '/r:System.Drawing.dll', '/r:System.Windows.Forms.dll', '/r:System.IO.Compression.dll', 'Launcher.cs')
        & $csc @options | Out-Host
        if ($LASTEXITCODE -ne 0) { throw 'The exe was not made: see the messages of the compiler above.' }
    } finally { Pop-Location }
    Move-Item -LiteralPath (Join-Path $work 'yuphy.exe') -Destination $ready -Force
    Remove-Item -LiteralPath $work -Recurse -Force
    Write-Host ''
    Write-Host ('Ready: ' + $ready + ' (' + [math]::Round((Get-Item -LiteralPath $ready).Length / 1048576) + ' MB)')
    if (-not $env:CI) { Start-Process -FilePath 'explorer.exe' -ArgumentList ('/select,"' + $ready + '"') }
}

try {
    if ($projectRoot -match '[^\x20-\x7E]') {
        Write-Host 'Note: the path of this folder has letters that are not Latin. If the build fails, move it, for example, to C:\yuphy.'
    }
    if ($run) {
        Set-Jdk
        if ($folder) { Invoke-Gradle @('run', "--args='$folder'") } else { Invoke-Gradle @('run') }
        exit 0
    }
    # what the program was built from: after an update it is built again by itself
    $sources = (Get-ChildItem -Path 'src', 'icons', 'build.gradle.kts', 'package.json' -Recurse -File | Sort-Object FullName | Get-FileHash -Algorithm SHA1 | ForEach-Object { $_.Hash }) -join ''
    if (-not (Test-Path -LiteralPath $exe) -or -not (Test-Path -LiteralPath $mark)) { $rebuild = $true }
    elseif ((Get-Content -LiteralPath $mark -Raw).Trim() -ne $sources) { $rebuild = $true }
    if ($rebuild) {
        if (Get-Process -Name 'yuphy' -ErrorAction SilentlyContinue) { throw 'yuphy IDE is open. Close it first: its files cannot be replaced while it works.' }
        Set-Jdk
        Write-Host 'Building yuphy IDE. The first time takes several minutes: Gradle downloads what it needs.'
        Invoke-Gradle @('createDistributable')
        Set-Content -LiteralPath $mark -Value $sources
    }
    if ($single) {
        New-SingleExe
        exit 0
    }
    if ($buildOnly) { exit 0 }
    Write-Host 'Opening yuphy IDE...'
    if ($folder) { Start-Process -FilePath $exe -ArgumentList ('"' + $folder + '"') } else { Start-Process -FilePath $exe }
} catch {
    Write-Host ''
    Write-Host $_.Exception.Message
    exit 1
}
