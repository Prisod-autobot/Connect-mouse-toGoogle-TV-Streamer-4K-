$ErrorActionPreference = 'Stop'

$projectRoot = Split-Path -Parent $MyInvocation.MyCommand.Path
$workspaceRoot = Split-Path -Parent $projectRoot
$sdkRoot = Join-Path $workspaceRoot 'android-sdk'
$buildTools = Join-Path $sdkRoot 'build-tools\36.0.0'
$androidJar = Join-Path $sdkRoot 'platforms\android-34\android.jar'
$buildDir = Join-Path $projectRoot 'build'
$classesDir = Join-Path $buildDir 'classes'
$generatedDir = Join-Path $buildDir 'generated'
$dexDir = Join-Path $buildDir 'dex'
$outputDir = Join-Path $projectRoot 'output'

if (Test-Path -LiteralPath $buildDir) {
    Remove-Item -LiteralPath $buildDir -Recurse -Force
}
New-Item -ItemType Directory -Path $classesDir, $generatedDir, $dexDir, $outputDir -Force | Out-Null

$aapt2 = Join-Path $buildTools 'aapt2.exe'
$aapt = Join-Path $buildTools 'aapt.exe'
$d8 = Join-Path $buildTools 'd8.bat'
$zipalign = Join-Path $buildTools 'zipalign.exe'
$apksigner = Join-Path $buildTools 'apksigner.bat'
$keytoolCandidates = @()
if ($env:JAVA_HOME) {
    $keytoolCandidates += Join-Path $env:JAVA_HOME 'bin\keytool.exe'
}
$keytoolCommand = Get-Command keytool -ErrorAction SilentlyContinue
if ($keytoolCommand) {
    $keytoolCandidates += $keytoolCommand.Source
}
$keytoolCandidates += 'C:\Program Files\Java\jdk-17\bin\keytool.exe'
$keytool = $keytoolCandidates | Where-Object { Test-Path -LiteralPath $_ } | Select-Object -First 1
if (-not $keytool) {
    throw 'keytool.exe not found. Install JDK 17 and set JAVA_HOME.'
}
$compiledResources = Join-Path $buildDir 'resources.zip'
$unsignedApk = Join-Path $buildDir 'mouse-focus-bridge-unsigned.apk'
$alignedApk = Join-Path $buildDir 'mouse-focus-bridge-aligned.apk'
$signedApk = Join-Path $outputDir 'mouse-focus-bridge-debug.apk'
$keystore = Join-Path $projectRoot 'debug.keystore'

& $aapt2 compile --dir (Join-Path $projectRoot 'res') -o $compiledResources
if ($LASTEXITCODE -ne 0) { throw 'aapt2 compile failed' }

& $aapt2 link `
    -o $unsignedApk `
    -I $androidJar `
    --manifest (Join-Path $projectRoot 'AndroidManifest.xml') `
    --java $generatedDir `
    --min-sdk-version 26 `
    --target-sdk-version 34 `
    --version-code 4 `
    --version-name '0.4-test' `
    --auto-add-overlay `
    $compiledResources
if ($LASTEXITCODE -ne 0) { throw 'aapt2 link failed' }

$javaSources = @(
    Get-ChildItem -LiteralPath (Join-Path $projectRoot 'src') -Recurse -Filter '*.java' | ForEach-Object FullName
    Get-ChildItem -LiteralPath $generatedDir -Recurse -Filter '*.java' | ForEach-Object FullName
)
& javac -encoding UTF-8 -source 8 -target 8 -classpath $androidJar -d $classesDir $javaSources
if ($LASTEXITCODE -ne 0) { throw 'javac failed' }

$classFiles = Get-ChildItem -LiteralPath $classesDir -Recurse -Filter '*.class' | ForEach-Object FullName
& $d8 --lib $androidJar --min-api 26 --output $dexDir $classFiles
if ($LASTEXITCODE -ne 0) { throw 'd8 failed' }

Push-Location $dexDir
try {
    & $aapt add $unsignedApk 'classes.dex'
    if ($LASTEXITCODE -ne 0) { throw 'aapt add classes.dex failed' }
} finally {
    Pop-Location
}

& $zipalign -f -p 4 $unsignedApk $alignedApk
if ($LASTEXITCODE -ne 0) { throw 'zipalign failed' }

if (-not (Test-Path -LiteralPath $keystore)) {
    & $keytool -genkeypair -v `
        -keystore $keystore `
        -storepass changeit `
        -alias mousefocusdebug `
        -keypass changeit `
        -keyalg RSA `
        -keysize 2048 `
        -validity 3650 `
        -dname 'CN=Mouse Focus Bridge Debug, OU=Local Test, O=Local, C=TH'
    if ($LASTEXITCODE -ne 0) { throw 'keytool failed' }
}

& $apksigner sign `
    --ks $keystore `
    --ks-key-alias mousefocusdebug `
    --ks-pass pass:changeit `
    --key-pass pass:changeit `
    --out $signedApk `
    $alignedApk
if ($LASTEXITCODE -ne 0) { throw 'apksigner failed' }

& $apksigner verify --verbose --print-certs $signedApk
if ($LASTEXITCODE -ne 0) { throw 'APK signature verification failed' }

Get-Item -LiteralPath $signedApk | Select-Object FullName, Length, LastWriteTime
