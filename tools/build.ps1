# Builds Aeronautics and FWA compat without Gradle.
# Compiles with javac against the local NeoForge/Sable/FWA jars and packs the
# result with .NET ZipArchive.

param(
    [string]$Jdk = "",
    [string]$NeoForgeJar = "",
    [string]$MixinJar = "",
    [string]$FmlJar = "",
    [string]$GradleCache = "$env:USERPROFILE\.gradle\caches\modules-2\files-2.1",
    [string]$OutputJar = ""
)

$ErrorActionPreference = "Stop"
$root = Split-Path -Parent $PSScriptRoot
$classes = Join-Path $root "build\classes"
$libsDir = Join-Path $root "build\libs"
$jarPath = if ([string]::IsNullOrWhiteSpace($OutputJar)) {
    Join-Path $libsDir "aeronautics-fwa-compat-1.0.0.jar"
} else {
    $OutputJar
}

if ([string]::IsNullOrWhiteSpace($Jdk)) {
    $candidates = @(
        "$env:ProgramFiles\Eclipse Adoptium\jdk-21.0.12.101-hotspot",
        "$env:ProgramFiles\Eclipse Adoptium\jdk-21.0.12.1+1",
        "$env:JAVA_HOME"
    )
    $Jdk = $candidates | Where-Object { $_ -and (Test-Path "$_\bin\javac.exe") } | Select-Object -First 1
}

if ([string]::IsNullOrWhiteSpace($NeoForgeJar) -or -not (Test-Path $NeoForgeJar)) {
    $artifacts = Join-Path (Split-Path -Parent $root) "create-clutch\build\moddev\artifacts"
    $merged = Get-ChildItem -Path $artifacts -Filter "neoforge-*-merged.jar" -ErrorAction SilentlyContinue |
        Sort-Object Name -Descending | Select-Object -First 1
    if ($merged) { $NeoForgeJar = $merged.FullName }
}

function Find-Jar([string]$base, [string]$pattern) {
    $hit = Get-ChildItem -Path (Join-Path $GradleCache $base) -Recurse -Filter $pattern -ErrorAction SilentlyContinue |
        Sort-Object FullName -Descending | Select-Object -First 1
    return $hit.FullName
}

if ([string]::IsNullOrWhiteSpace($MixinJar) -or -not (Test-Path $MixinJar)) {
    $MixinJar = Find-Jar "net.fabricmc\sponge-mixin" "*.jar"
}
if ([string]::IsNullOrWhiteSpace($FmlJar) -or -not (Test-Path $FmlJar)) {
    $FmlJar = Find-Jar "net.neoforged.fancymodloader\loader" "loader-*.jar"
}

$extraJars = @(
    (Find-Jar "net.neoforged\bus" "bus-*.jar"),
    (Find-Jar "net.neoforged\mergetool" "mergetool-*-api.jar"),
    (Find-Jar "org.joml\joml" "joml-*.jar"),
    (Find-Jar "it.unimi.dsi\fastutil" "fastutil-*.jar"),
    (Find-Jar "org.slf4j\slf4j-api" "slf4j-api-*.jar"),
    (Find-Jar "org.jetbrains\annotations" "annotations-*.jar"),
    (Find-Jar "com.mojang\logging" "logging-*.jar"),
    (Find-Jar "com.google.code.gson\gson" "gson-*.jar"),
    (Find-Jar "com.google.guava\guava" "guava-*.jar")
) | Where-Object { $_ -and (Test-Path $_) }

# Sable ships its companion math API as a nested jarjar. Extract it next to the
# main jar so javac can resolve Pose3dc and friends.
$companion = Join-Path $root "libs\sable-companion.jar"
$sableJar = Join-Path $root "libs\sable.jar"
if (-not (Test-Path $companion) -and (Test-Path $sableJar)) {
    Add-Type -AssemblyName System.IO.Compression.FileSystem
    $zip = [System.IO.Compression.ZipFile]::OpenRead($sableJar)
    try {
        $entry = $zip.Entries |
            Where-Object { $_.FullName -like "META-INF/jarjar/sable-companion-*.jar" } |
            Select-Object -First 1
        if ($entry) {
            [System.IO.Compression.ZipFileExtensions]::ExtractToFile($entry, $companion, $true)
            Write-Host "Extracted $($entry.FullName) -> libs/sable-companion.jar"
        } else {
            throw "libs/sable-companion.jar is missing and no nested companion jar was found in libs/sable.jar"
        }
    } finally {
        $zip.Dispose()
    }
}

$localJars = Get-ChildItem -Path (Join-Path $root "libs") -Filter *.jar -ErrorAction SilentlyContinue |
    ForEach-Object { $_.FullName }

if (-not (Test-Path "$Jdk\bin\javac.exe")) { throw "javac not found: $Jdk" }
if (-not (Test-Path $NeoForgeJar)) { throw "NeoForge merged jar not found: $NeoForgeJar" }
if (-not (Test-Path $MixinJar)) { throw "Sponge Mixin jar not found: $MixinJar" }
if (-not (Test-Path $FmlJar)) { throw "FancyModLoader jar not found: $FmlJar" }

$classpath = (@($NeoForgeJar, $MixinJar, $FmlJar) + $extraJars + $localJars) -join ";"

if (Test-Path $classes) { Remove-Item -Recurse -Force $classes }
New-Item -ItemType Directory -Force -Path $classes, $libsDir | Out-Null

$sources = @(Get-ChildItem -Path (Join-Path $root "src\main\java") -Recurse -Filter *.java | ForEach-Object { $_.FullName })
if ($sources.Count -eq 0) { throw "No .java sources found" }

& "$Jdk\bin\javac.exe" -encoding UTF-8 -source 21 -target 21 -proc:none `
    -classpath $classpath -d $classes @sources
if ($LASTEXITCODE -ne 0) { throw "javac failed with exit code $LASTEXITCODE" }

Copy-Item -Path (Join-Path $root "src\main\resources\*") -Destination $classes -Recurse -Force

if (Test-Path $jarPath) { Remove-Item -Force $jarPath }

Add-Type -AssemblyName System.IO.Compression
Add-Type -AssemblyName System.IO.Compression.FileSystem

$stream = [System.IO.File]::Open($jarPath, [System.IO.FileMode]::Create)
$zip = New-Object System.IO.Compression.ZipArchive($stream, [System.IO.Compression.ZipArchiveMode]::Create)
try {
    Get-ChildItem -Path $classes -Recurse -File | ForEach-Object {
        $rel = $_.FullName.Substring($classes.Length + 1).Replace("\", "/")
        $entry = $zip.CreateEntry($rel, [System.IO.Compression.CompressionLevel]::Optimal)
        $entryStream = $entry.Open()
        try {
            $bytes = [System.IO.File]::ReadAllBytes($_.FullName)
            $entryStream.Write($bytes, 0, $bytes.Length)
        } finally {
            $entryStream.Dispose()
        }
    }
} finally {
    $zip.Dispose()
    $stream.Dispose()
}

$size = (Get-Item $jarPath).Length
Write-Host "Built: $jarPath ($([math]::Round($size / 1KB, 1)) KB)"
