# Runs Gradle on this PC without installing anything extra.
# ForgeGradle needs a Java 25 runtime for its setup tools. If Prism Launcher already has one, point Gradle at it
# (read only), otherwise Gradle downloads its own copy into its cache.
$ErrorActionPreference = 'Stop'
$root = Split-Path $PSScriptRoot -Parent
if (-not $env:JAVA_HOME) {
    $jdk = Get-ChildItem 'C:\Program Files\Eclipse Adoptium' -Directory -Filter 'jdk-21*' -ErrorAction SilentlyContinue | Select-Object -Last 1
    if ($jdk) { $env:JAVA_HOME = $jdk.FullName }
}
$extra = @()
$prismJava = Join-Path $env:APPDATA 'PrismLauncher\java\java-runtime-epsilon'
if (Test-Path "$prismJava\bin\java.exe") { $extra += "-Porg.gradle.java.installations.paths=$prismJava" }
Push-Location $root
try { & "$root\gradlew.bat" @extra --console=plain @args; $code = $LASTEXITCODE } finally { Pop-Location }
exit $code
