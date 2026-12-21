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
if (!(Test-Path rom/api.jar)) {
    Invoke-WebRequest -Uri https://api.xposed.info/de/robv/android/xposed/api/82/api-82.jar -OutFile rom/api.jar
}
if ((Get-FileHash rom/api.jar -Algorithm SHA256).Hash -ne "F48C635F1C7469FDEC0E00AD2EA0B7A6B2F5B55065784A35B7CA3A84615E8E25") {
    throw "Unexpected SHA256 for Xposed API 82."
}
function Invoke-BuildStep { $tool,$params=$args; & $tool @params; if($LASTEXITCODE){throw "$tool failed"} }
New-Item -Force -Type Directory build/classes | Out-Null
Invoke-BuildStep javac -encoding UTF-8 --release 8 -cp "$android;rom/api.jar" -d build/classes src/Glass.java src/MainActivity.java
Invoke-BuildStep jar cf build/code.jar -C build/classes xyz/her3/flymeliquid
Invoke-BuildStep "$bt/d8.bat" --min-api 34 --lib $android --lib rom/api.jar --output build build/code.jar
Invoke-BuildStep "$bt/aapt2.exe" compile --dir res -o build/res.zip
Invoke-BuildStep "$bt/aapt2.exe" link -I $android --manifest AndroidManifest.xml -A assets -o build/raw.apk build/res.zip
Invoke-BuildStep jar uf build/raw.apk -C build classes.dex
Invoke-BuildStep "$bt/zipalign.exe" -f 4 build/raw.apk build/aligned.apk
if(!(Test-Path debug.jks)){ Invoke-BuildStep keytool -genkeypair -keystore debug.jks -storepass android -keypass android -alias debug -keyalg RSA -validity 3650 -dname CN=Debug }
Invoke-BuildStep "$bt/apksigner.bat" sign --ks debug.jks --ks-pass pass:android --out FlymeGlass.apk build/aligned.apk
Invoke-BuildStep "$bt/apksigner.bat" verify --verbose FlymeGlass.apk
} finally { Pop-Location }
