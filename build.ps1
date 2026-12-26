param([switch]$Release)
$ErrorActionPreference="Stop"
Push-Location $PSScriptRoot
try {
if (!$env:JAVA_HOME) {
    $localJdk = Get-Item rom/jdk*/bin/javac.exe -ErrorAction SilentlyContinue | Select-Object -First 1
    if (!$localJdk) { throw "Set JAVA_HOME to a JDK 21 installation." }
    $env:JAVA_HOME = $localJdk.Directory.Parent.FullName
}
$env:Path="$env:JAVA_HOME\bin;$env:Path"
$sdk = $env:ANDROID_HOME
if (!$sdk) { $sdk = "$env:LOCALAPPDATA\Android\Sdk" }
$bt="$sdk\build-tools\36.0.0"
$android="$sdk\platforms\android-37.0\android.jar"
if (!(Test-Path $android) -or !(Test-Path "$bt/aapt2.exe")) { throw "Check ANDROID_HOME, Android API 37.0 and Build Tools 36.0.0." }
New-Item -Force -Type Directory rom | Out-Null
function Invoke-BuildStep { $tool,$params=$args; & $tool @params; if($LASTEXITCODE){throw "$tool failed"} }
$apiVersion = "102.0.0"
$aar = "rom/api-$apiVersion.aar"
$artifact = "io/github/libxposed/api/$apiVersion/api-$apiVersion.aar"
$sha256 = "423484A6E1807E7A423C4B88FCD8176D104318259D91791877FED88FE91479D0"
if (!(Test-Path $aar)) {
    try {
        Invoke-WebRequest "https://repo.maven.apache.org/maven2/$artifact" -OutFile $aar
    } catch {
        Invoke-WebRequest "https://maven-central.storage-download.googleapis.com/maven2/$artifact" -OutFile $aar
    }
}
if ((Get-FileHash $aar -Algorithm SHA256).Hash -ne $sha256) {
    throw "Unexpected SHA256 for libxposed API $apiVersion."
}
# Use a fresh output directory so old anonymous API 82 callbacks cannot enter the APK.
$out = Join-Path $PSScriptRoot "build/classes-$([guid]::NewGuid())"
New-Item -Type Directory $out | Out-Null
try {
    $archive = (Resolve-Path $aar).Path
    Push-Location $out
    try { Invoke-BuildStep jar xf $archive classes.jar } finally { Pop-Location }
    $api = "$out/classes.jar"
    $symbols = if ($Release) { "-g:none" } else { "-g" }
    Invoke-BuildStep javac $symbols -encoding UTF-8 --release 17 -cp "$android;$api" -d $out src/Glass.java src/Volume.java src/TiltLight.java src/FlymeAccess.java src/MainActivity.java
    Invoke-BuildStep jar cf build/code.jar -C $out xyz/her3/flymeliquid
    $mode = if ($Release) { "--release" } else { "--debug" }
    Invoke-BuildStep "$bt/d8.bat" $mode --min-api 34 --lib $android --lib $api --output build build/code.jar
} finally {
    $resolved = (Resolve-Path -LiteralPath $out).Path
    if ((Split-Path -Parent $resolved) -eq (Resolve-Path build).Path -and (Split-Path -Leaf $resolved) -match '^classes-[0-9a-f-]{36}$') {
        Remove-Item -LiteralPath $resolved -Recurse -Force
    }
}
Invoke-BuildStep "$bt/aapt2.exe" compile --dir res -o build/res.zip
Invoke-BuildStep "$bt/aapt2.exe" link -I $android --manifest AndroidManifest.xml -o build/raw.apk build/res.zip
Invoke-BuildStep jar uf build/raw.apk -C build classes.dex META-INF/xposed
Invoke-BuildStep "$bt/zipalign.exe" -f 4 build/raw.apk build/aligned.apk
if ($Release) {
    $version = ([xml](Get-Content -Raw AndroidManifest.xml)).manifest.versionName
    $apk = "FlymeLiquidGlass-$version-release.apk"
    if (!$env:FLG_KEYSTORE -or !$env:FLG_STORE_PASS) {
        throw "Set FLG_KEYSTORE and FLG_STORE_PASS for release signing."
    }
    Invoke-BuildStep "$bt/apksigner.bat" sign --ks $env:FLG_KEYSTORE --ks-pass env:FLG_STORE_PASS --out $apk build/aligned.apk
} else {
    $apk = "FlymeGlass.apk"
    if(!(Test-Path debug.jks)){ Invoke-BuildStep keytool -genkeypair -keystore debug.jks -storepass android -keypass android -alias debug -keyalg RSA -validity 3650 -dname CN=Debug }
    Invoke-BuildStep "$bt/apksigner.bat" sign --ks debug.jks --ks-pass pass:android --out $apk build/aligned.apk
}
Invoke-BuildStep "$bt/apksigner.bat" verify --verbose $apk
} finally { Pop-Location }
