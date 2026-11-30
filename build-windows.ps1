$ErrorActionPreference = 'Stop'
Set-Location $PSScriptRoot
if (-not $env:JAVA_HOME) {
    $jbr = Join-Path $env:ProgramFiles 'Android\Android Studio\jbr'
    if (Test-Path "$jbr\bin\java.exe") { $env:JAVA_HOME = $jbr }
}
if (-not $env:ANDROID_HOME) {
    $sdk = Join-Path $env:LOCALAPPDATA 'Android\Sdk'
    if (Test-Path $sdk) { $env:ANDROID_HOME = $sdk }
}
if (-not $env:ANDROID_HOME -or -not (Test-Path "$env:ANDROID_HOME\platforms\android-35\android.jar")) {
    throw 'Install Android SDK Platform 35 and Build Tools 35.0.0 in Android Studio SDK Manager first.'
}
$version = '8.9'
$cache = Join-Path $env:LOCALAPPDATA 'HubMobileBuild'
$dist = Join-Path $cache "gradle-$version"
if (-not (Test-Path "$dist\bin\gradle.bat")) {
    New-Item -ItemType Directory -Force $cache | Out-Null
    $zip = Join-Path $cache "gradle-$version-bin.zip"
    $url = "https://services.gradle.org/distributions/gradle-$version-bin.zip"
    Invoke-WebRequest $url -OutFile $zip
    $expected = ((Invoke-WebRequest "$url.sha256" -UseBasicParsing).Content).Trim().Split(' ')[0]
    if ((Get-FileHash $zip -Algorithm SHA256).Hash -ne $expected) { throw 'Gradle checksum mismatch' }
    Expand-Archive -Path $zip -DestinationPath $cache -Force
}
& "$dist\bin\gradle.bat" --no-daemon :app:assembleDebug
if ($LASTEXITCODE -ne 0) { throw 'Gradle build failed. See console output.' }
Write-Host "APK: $PSScriptRoot\app\build\outputs\apk\debug\app-debug.apk"
