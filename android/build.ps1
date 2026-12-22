# 掌勺 APK 构建脚本（不依赖 Gradle，只用 Android SDK build-tools + JDK）
# 用法（签名口令只从环境变量读取，禁止写进脚本/仓库/文档）：
#   $env:ZS_KS_PASS  = Read-Host "Keystore 口令" -MaskInput
#   $env:ZS_KEY_PASS = Read-Host "Key 口令（与上面相同可留空）" -MaskInput
#   pwsh -File build.ps1 -Sdk "D:\Android\Sdk" -JavaHome "D:\Java\jdk-17" -OutName "掌勺-x.y.z.apk"
param(
  [string]$Sdk      = "D:\Android\Sdk",
  [string]$JavaHome = "C:\Users\27606\AppData\Local\Temp\zhuoshao-build\jdk17\jdk-17.0.21.1+2",
  [string]$OutName  = "掌勺-1.0.apk",
  [string]$Abis   = "arm64-v8a,armeabi-v7a"
)

$ErrorActionPreference = "Stop"
if ([string]::IsNullOrWhiteSpace($env:ZS_KS_PASS)) {
  throw '缺少签名口令：请先在当前 PowerShell 会话设置 $env:ZS_KS_PASS（见 README「构建安卓 App」）；不要把口令写进脚本或仓库。'
}
if ([string]::IsNullOrWhiteSpace($env:ZS_KEY_PASS)) { $env:ZS_KEY_PASS = $env:ZS_KS_PASS }
$bt       = Join-Path $Sdk "build-tools\34.0.0"
$platform = Join-Path $Sdk "platforms\android-34\android.jar"
$env:JAVA_HOME = $JavaHome
$env:PATH      = "$JavaHome\bin;$env:PATH"

$root = Split-Path -Parent $MyInvocation.MyCommand.Path
Set-Location $root
if (-not (Test-Path .\keystore\zhuoshao.jks)) {
  throw '找不到签名密钥 .\keystore\zhuoshao.jks：请向项目所有者获取原始 keystore（脚本不再自动生成新密钥，避免签名变化导致老用户无法覆盖安装）。'
}

Write-Host "[1/7] 清理"
Remove-Item -Recurse -Force .\build -ErrorAction SilentlyContinue
New-Item -ItemType Directory -Force -Path .\build\gen,.\build\classes,.\build\dex | Out-Null

Write-Host "[2/7] 编译资源"
& "$bt\aapt2.exe" compile --dir res -o build\res.zip
if($LASTEXITCODE -ne 0){ throw "aapt2 compile 失败" }

Write-Host "[3/7] 链接 APK（先不放 assets）"
& "$bt\aapt2.exe" link -o build\app-unsigned.apk -I $platform --manifest AndroidManifest.xml --java build\gen --min-sdk-version 21 --target-sdk-version 34 build\res.zip
if($LASTEXITCODE -ne 0){ throw "aapt2 link 失败" }

Write-Host "[4/7] 编译 Java"
$javaFiles = Get-ChildItem -Recurse -Filter *.java -Path .\java | ForEach-Object { $_.FullName }
& "$JavaHome\bin\javac.exe" -source 8 -target 8 -encoding UTF-8 -nowarn -bootclasspath $platform -d build\classes `
  build\gen\com\zhuoshao\app\R.java @javaFiles
if($LASTEXITCODE -ne 0){ throw "javac 失败" }

Write-Host "[5/7] 转 dex"
# 2.2.0：类文件增多后逐一路径传给 d8 会超过 Windows 命令行长度上限，先打成 classes.jar 再转 dex
& "$JavaHome\bin\jar.exe" cf build\classes.jar -C build\classes .
if($LASTEXITCODE -ne 0){ throw "jar 打包 classes 失败" }
& "$bt\d8.bat" --lib $platform --min-api 21 --output build\dex build\classes.jar
if($LASTEXITCODE -ne 0){ throw "d8 失败" }

Write-Host "[6/7] 写入 assets 与 classes.dex（路径统一用 /）"
Add-Type -AssemblyName System.IO.Compression.FileSystem
$apk = (Resolve-Path build\app-unsigned.apk).Path
$zip = [System.IO.Compression.ZipFile]::Open($apk, 'Update')
$assetsRoot = (Resolve-Path .\assets).Path
Get-ChildItem $assetsRoot -Recurse -File | ForEach-Object {
  $rel = $_.FullName.Substring($assetsRoot.Length + 1).Replace('\','/')
  $name = "assets/$rel"
  $old = $zip.GetEntry($name)
  if($old){ $old.Delete() }
  [System.IO.Compression.ZipFileExtensions]::CreateEntryFromFile($zip, $_.FullName, $name, [System.IO.Compression.CompressionLevel]::Optimal) | Out-Null
}
$dex = $zip.GetEntry('classes.dex'); if($dex){ $dex.Delete() }
[System.IO.Compression.ZipFileExtensions]::CreateEntryFromFile($zip, (Resolve-Path build\dex\classes.dex).Path, 'classes.dex', [System.IO.Compression.CompressionLevel]::Optimal) | Out-Null

# 内置离线语音的 native 库（sherpa-onnx + onnxruntime）
$libRoot = Join-Path $root "jniLibs"
foreach($abi in ($Abis -split ",")){
  $src = Join-Path $libRoot $abi
  if(-not (Test-Path $src)){ throw "缺少 $abi 的 native 库" }
  Get-ChildItem $src -Filter *.so -File | ForEach-Object {
    $name = "lib/$abi/" + $_.Name
    $old = $zip.GetEntry($name); if($old){ $old.Delete() }
    [System.IO.Compression.ZipFileExtensions]::CreateEntryFromFile($zip, $_.FullName, $name, [System.IO.Compression.CompressionLevel]::Optimal) | Out-Null
  }
}
$zip.Dispose()

Write-Host "[7/7] 对齐 + 签名"
& "$bt\zipalign.exe" -f 4 build\app-unsigned.apk build\app-aligned.apk
if($LASTEXITCODE -ne 0){ throw "zipalign 失败" }

# 使用 env: 方式传递口令给 apksigner，避免口令出现在命令行参数/进程列表里
& "$JavaHome\bin\java.exe" -jar "$bt\lib\apksigner.jar" sign --ks .\keystore\zhuoshao.jks `
  --ks-pass env:ZS_KS_PASS --key-pass env:ZS_KEY_PASS `
  --out ".\build\$OutName" .\build\app-aligned.apk
if($LASTEXITCODE -ne 0){ throw "签名失败" }

$out = Join-Path (Split-Path -Parent $root) $OutName
Copy-Item ".\build\$OutName" $out -Force
Write-Host ("完成：" + $out + "  " + [math]::Round((Get-Item $out).Length / 1MB, 2) + " MB")