param(
    [Parameter(Mandatory)][string]$Baseline,
    [Parameter(Mandatory)][string]$Module,
    [Parameter(Mandatory)][string]$BuildTools,
    [Parameter(Mandatory)][string]$Output,
    [int]$Code=460,
    [string]$VersionName='4.6.0'
)
$ErrorActionPreference = 'Stop'
$PSNativeCommandUseErrorActionPreference = $true
if (Test-Path -LiteralPath $Output) { throw 'Output already exists' }
$dir=Join-Path ([IO.Path]::GetDirectoryName([IO.Path]::GetFullPath($Output))) ([guid]::NewGuid().ToString('N'))
New-Item -ItemType Directory -Path $dir | Out-Null
$signer=Join-Path $BuildTools 'lib\apksigner.jar'
New-Item -ItemType Directory "$dir\java","$dir\dex" | Out-Null
$android=Join-Path $BuildTools "..\..\platforms\android-36\android.jar"
javac -encoding UTF-8 --release 11 -classpath "$android" -d "$dir\java" "$PSScriptRoot\SchoolReceiver.java" "$PSScriptRoot\LaundryReceiver.java" "$PSScriptRoot\LaundryNoticeListener.java"
if ($LASTEXITCODE -ne 0) { throw 'SchoolReceiver javac failed' }
jar cf "$dir\receivers.jar" -C "$dir\java" .
if ($LASTEXITCODE -ne 0) { throw 'receivers jar failed' }
& "$BuildTools\d8.bat" --lib "$android" --min-api 28 --output "$dir\dex" "$dir\receivers.jar"
if ($LASTEXITCODE -ne 0) { throw 'receivers d8 failed' }
$bridge = (Get-ChildItem -LiteralPath "$PSScriptRoot/bridge" -Recurse -Filter '*.java').FullName
New-Item -ItemType Directory "$dir/adapter","$dir/host" | Out-Null
javac -encoding UTF-8 --release 11 -classpath "$android" -d "$dir/adapter" $bridge
if ($LASTEXITCODE -ne 0) { throw 'bridge javac failed' }
jar cf "$dir/host.jar" -C "$dir/adapter" .
if ($LASTEXITCODE -ne 0) { throw 'bridge jar failed' }
& "$BuildTools/d8.bat" --lib "$android" --min-api 26 --output "$dir/host" "$dir/host.jar"
if ($LASTEXITCODE -ne 0) { throw 'bridge d8 failed' }
python -B "$PSScriptRoot\build41.py" $Baseline $Module "$dir\raw.apk" $Code "$dir\dex\classes.dex" "$dir/host/classes.dex"
if ($LASTEXITCODE -ne 0) { throw 'build41.py failed' }
& "$BuildTools\zipalign.exe" -P 16 4 "$dir\raw.apk" "$dir\aligned.apk"
if ($LASTEXITCODE -ne 0) { throw 'zipalign failed' }
java -jar $signer sign --ks "$HOME\.android\debug.keystore" --ks-key-alias androiddebugkey --ks-pass pass:android --v4-signing-enabled false --out "$dir\signed.apk" "$dir\aligned.apk"
if ($LASTEXITCODE -ne 0) { throw 'apksigner sign failed' }
$old=java -jar $signer verify --print-certs $Baseline
$new=java -jar $signer verify --print-certs "$dir\signed.apk"
$sha='^Signer #1 certificate SHA-256 digest:'
if (!($new -match $sha) -or (($old -match $sha) -join '') -cne (($new -match $sha) -join '')) { throw 'Signature mismatch' }
& "$BuildTools\zipalign.exe" -c -P 16 4 "$dir\signed.apk"
$meta=& "$BuildTools\aapt.exe" dump badging "$dir\signed.apk"
if (!$meta[0].StartsWith("package: name='com.google.android.apps.maps' versionCode='$Code' versionName='$VersionName'")) { throw 'Wrong metadata' }
[IO.File]::Copy("$dir\signed.apk",$Output,$false)
$meta[0]
$new -match $sha
Get-FileHash -LiteralPath $Output
