# Windows PowerShell 5.1+, Windows x64.
# Downloads an official ZIP, not an installer. No machine-wide changes.
$ErrorActionPreference = 'Stop'
Set-StrictMode -Version Latest
$ProgressPreference = 'SilentlyContinue'
[Net.ServicePointManager]::SecurityProtocol = [Net.SecurityProtocolType]::Tls12

$appName = 'MabiTradeCalc'
$version = '2.10'
$api = 'https://api.adoptium.net/v3/assets/latest/21/hotspot?architecture=x64&image_type=jdk&os=windows&vendor=eclipse'
$payload = Join-Path $PSScriptRoot 'payload'
$source = Join-Path (Split-Path -Parent $PSScriptRoot) 'src'
$output = Join-Path $PSScriptRoot 'output'
$work = Join-Path ([IO.Path]::GetTempPath()) ('MabiPortable-' + [Guid]::NewGuid().ToString('N'))
$pendingZip = $null
$exitCode = 0

function Run-Tool([string]$File, [string[]]$Arguments) {
    & $File @Arguments
    if ($LASTEXITCODE -ne 0) {
        throw "Command failed ($LASTEXITCODE): $File"
    }
}

try {
    if (-not [Environment]::Is64BitOperatingSystem -or $env:OS -ne 'Windows_NT') {
        throw 'A 64-bit Windows PC is required.'
    }
    $cpu = Get-CimInstance -ClassName Win32_Processor | Select-Object -First 1
    if ($cpu.Architecture -ne 9) {
        throw 'This builder targets Intel/AMD Windows x64.'
    }
    if (-not (Test-Path -LiteralPath (Join-Path $source 'main\java') -PathType Container) -or
        -not (Test-Path -LiteralPath (Join-Path $source 'test\java') -PathType Container)) {
        throw 'Source files are missing. Download or clone the complete repository.'
    }
    New-Item -ItemType Directory -Path $work, $output -Force | Out-Null

    Write-Host '[1/6] Finding the official Temurin 21 Windows x64 release...'
    $assets = Invoke-RestMethod -Uri $api -TimeoutSec 60
    $asset = @($assets) | Where-Object {
        $_.binary.os -eq 'windows' -and
        $_.binary.architecture -eq 'x64' -and
        $_.binary.image_type -eq 'jdk' -and
        $_.binary.package.name -like '*.zip'
    } | Select-Object -First 1
    if ($null -eq $asset) { throw 'No matching JDK ZIP was returned by Adoptium.' }
    $pkg = $asset.binary.package
    $uri = [Uri]$pkg.link
    if ($uri.Scheme -ne 'https' -or $uri.Host -ne 'github.com' -or
        -not $uri.AbsolutePath.StartsWith('/adoptium/temurin21-binaries/releases/download/')) {
        throw 'Unexpected JDK download origin. No download performed.'
    }
    if ($pkg.checksum -notmatch '^[0-9a-fA-F]{64}$') { throw 'Invalid SHA-256 metadata.' }
    $releaseName = [string]$asset.release_name
    if ($releaseName -notmatch '^jdk-21(?:\.[0-9]+)*\+[0-9]+(?:\.[0-9]+)?$') {
        throw "Release is not a supported Java 21 GA build: $releaseName"
    }
    $releaseUrl = 'https://github.com/adoptium/temurin21-binaries/releases/tag/' + [Uri]::EscapeDataString($releaseName)

    Write-Host "[2/6] Downloading $releaseName (official JDK ZIP; may take a few minutes)..."
    $archive = Join-Path $work 'jdk.zip'
    Invoke-WebRequest -Uri $uri.AbsoluteUri -OutFile $archive -UseBasicParsing -TimeoutSec 1800
    $actualHash = (Get-FileHash -LiteralPath $archive -Algorithm SHA256).Hash
    if ($actualHash -ne $pkg.checksum) {
        throw 'JDK checksum does not match the official metadata. Build stopped.'
    }
    Write-Host 'SHA-256 verified.' -ForegroundColor Green
    $unpack = Join-Path $work 'jdk'
    Expand-Archive -LiteralPath $archive -DestinationPath $unpack
    $jdkDir = Get-ChildItem -LiteralPath $unpack -Directory |
        Where-Object { Test-Path -LiteralPath (Join-Path $_.FullName 'bin\jlink.exe') } |
        Select-Object -First 1
    if ($null -eq $jdkDir) { throw 'Could not find the downloaded Windows JDK.' }
    $jdk = $jdkDir.FullName
    $runtime = Join-Path $work 'runtime'
    $modules = 'java.desktop,java.logging,java.net.http,jdk.crypto.ec,jdk.charsets,jdk.localedata'
    Write-Host '[3/6] Building a reduced Java runtime (Swing, fonts and character sets)...'
    Run-Tool -File (Join-Path $jdk 'bin\jlink.exe') -Arguments @(
        '--module-path', (Join-Path $jdk 'jmods'),
        '--add-modules', $modules,
        '--strip-debug', '--no-header-files', '--no-man-pages',
        '--compress=2', '--output', $runtime
    )
    if (-not (Test-Path -LiteralPath (Join-Path $runtime 'bin\java.exe')) -or
        -not (Test-Path -LiteralPath (Join-Path $runtime 'legal') -PathType Container)) {
        throw 'Runtime image is incomplete.'
    }
    # Compile the actual checked-out source so the portable version cannot use a stale payload JAR.
    $classes = Join-Path $work 'classes'
    $tests = Join-Path $work 'test-classes'
    $jar = Join-Path $work 'Mabinogi-Trade-Manager.jar'
    New-Item -ItemType Directory -Path $classes,$tests | Out-Null
    $mainSources = @(Get-ChildItem -LiteralPath (Join-Path $source 'main\java') -Recurse -Filter '*.java' | ForEach-Object FullName)
    $testSources = @(Get-ChildItem -LiteralPath (Join-Path $source 'test\java') -Recurse -Filter '*.java' | ForEach-Object FullName)
    Run-Tool -File (Join-Path $jdk 'bin\javac.exe') -Arguments (@('--release','17','-encoding','UTF-8','-d',$classes) + $mainSources)
    Copy-Item -Path (Join-Path $source 'main\resources\*') -Destination $classes -Recurse
    Run-Tool -File (Join-Path $jdk 'bin\javac.exe') -Arguments (@('--release','17','-encoding','UTF-8','-cp',$classes,'-d',$tests) + $testSources)
    Run-Tool -File (Join-Path $jdk 'bin\jar.exe') -Arguments @('--create','--file',$jar,'--main-class','mabitrade.MainFrame','-C',$classes,'.')

    Write-Host '[4/6] Running all application regression checks on the Windows runtime...'
    Run-Tool -File (Join-Path $runtime 'bin\java.exe') -Arguments @(
        '-ea', '-Djava.awt.headless=true',
        "-DpreviewPath=$work\preview.png", "-DpreviewPlanPath=$work\preview-plan.png",
        "-DpreviewSummaryPath=$work\preview-summary.png", "-DpreviewGroupCompactPath=$work\preview-group-compact.png",
        '-cp', "$jar;$tests", 'mabitrade.AppTest'
    )

    Write-Host '[5/6] Creating a standard Windows GUI application image...'
    $inputDir = Join-Path $work 'app-input'
    $appRoot = Join-Path $work 'package'
    New-Item -ItemType Directory -Path $inputDir,$appRoot | Out-Null
    Copy-Item -LiteralPath $jar -Destination $inputDir
    Run-Tool -File (Join-Path $jdk 'bin\jpackage.exe') -Arguments @(
        '--type','app-image','--name',$appName,'--app-version',$version,
        '--vendor','LT 금휘화','--description','Mabinogi barter material calculator',
        '--icon',(Join-Path $payload 'MabiTradeCalc.ico'),
        '--input',$inputDir,'--main-jar','Mabinogi-Trade-Manager.jar',
        '--main-class','mabitrade.MainFrame','--runtime-image',$runtime,
        '--dest',$appRoot
    )
    $appDir = Join-Path $appRoot $appName
    $exe = Join-Path $appDir "$appName.exe"
    if (-not (Test-Path -LiteralPath $exe -PathType Leaf) -or
        -not (Test-Path -LiteralPath (Join-Path $appDir 'runtime\lib\modules') -PathType Leaf) -or
        -not (Test-Path -LiteralPath (Join-Path $appDir 'runtime\legal') -PathType Container) -or
        -not (Test-Path -LiteralPath (Join-Path $appDir 'app\Mabinogi-Trade-Manager.jar') -PathType Leaf)) {
        throw 'The application image is incomplete.'
    }
    # Fresh launcher creates a self-contained app, not an installer.
    @"
마비노기 물물교역 재료 계산기 v$version
만든이 LT 금휘화
Windows x64 / 2026년 12월 교역 데이터
1. ZIP 전체를 압축 해제하십시오.
2. MabiTradeCalc.exe를 더블클릭하십시오.
3. app 및 runtime 폴더를 함께 보관하십시오. EXE만 이동하면 실행되지 않습니다.
Java는 별도 설치할 필요가 없습니다. 데이터 갱신에는 인터넷 연결이 필요하지만 기존 데이터로 오프라인 실행할 수 있습니다.
상단 준비 주차(1~26주) × 인원수(1~99명)로 공동 준비 필요 재료를 계산하고 확보 체크합니다.
전체 재료 탭은 생활 스킬 필터, 재료명 클릭 교역소 이동, 확보 체크 양방향 연동을 지원합니다.
1~5티어는 주차 × 인원수, 6티어는 현재 유효한 이번 주 × 인원수로 계산합니다.
주간 자동 초기화는 기본 OFF이며, ON이면 1주 × 1명 모드만 초기화됩니다. 준비 체크와 확보량은 항상 직접 초기화할 때까지 유지됩니다.
기존 체크리스트는 사용자 홈의 .mabi-trade-calc/state.properties에 저장됩니다.
1·2티어 제외 옵션과 최신 정식 버전 자동 다운로드를 지원합니다. 설정에서 새 버전 적용 및 재시작을 선택할 수 있습니다.
실행 파일은 별도의 코드 서명 인증서를 적용하지 않았습니다.
동봉 Java: Eclipse Temurin $releaseName, SHA-256 $actualHash
Java 라이선스 및 고지: runtime/legal
해당 버전의 Java 바이너리, 소스 및 릴리스 정보: $releaseUrl
Eclipse Temurin은 GNU GPL v2 with Classpath Exception에 따라 제공됩니다.
"@ | Set-Content -LiteralPath (Join-Path $appDir 'README.txt') -Encoding UTF8
    [ordered]@{
        provider = 'Eclipse Adoptium'; release = $releaseName
        download = $uri.AbsoluteUri; sha256 = $actualHash
        releasePage = $releaseUrl; modules = $modules
    } | ConvertTo-Json | Set-Content -LiteralPath (Join-Path $appDir 'runtime-provenance.json') -Encoding UTF8
    foreach ($preview in @('preview.png','preview-plan.png','preview-summary.png','preview-group-compact.png')) {
        Copy-Item -LiteralPath (Join-Path $work $preview) -Destination (Join-Path $appDir $preview)
    }

    Write-Host '[6/6] Creating the shareable ZIP...'
    Add-Type -AssemblyName System.IO.Compression.FileSystem
    $stem = "MabiTradeCalc-v$version-Windows-x64-portable"
    $finalZip = Join-Path $output ($stem + '.zip')
    if (Test-Path -LiteralPath $finalZip) {
        $finalZip = Join-Path $output ($stem + '-' + (Get-Date -Format 'yyyyMMdd-HHmmss-fff') + '.zip')
    }
    if (Test-Path -LiteralPath $finalZip) { throw 'A file already exists at the output path.' }
    $pendingZip = Join-Path $output ([Guid]::NewGuid().ToString('N') + '.partial.zip')
    [IO.Compression.ZipFile]::CreateFromDirectory($appDir, $pendingZip, [IO.Compression.CompressionLevel]::Optimal, $false)
    $zip = [IO.Compression.ZipFile]::OpenRead($pendingZip)
    try {
        $names = @($zip.Entries | ForEach-Object { $_.FullName.Replace('\','/') })
        foreach ($required in @('MabiTradeCalc.exe','runtime/lib/modules','app/Mabinogi-Trade-Manager.jar')) {
            if ($names -notcontains $required) { throw "ZIP verification failed: $required" }
        }
    } finally { $zip.Dispose() }
    Move-Item -LiteralPath $pendingZip -Destination $finalZip
    $pendingZip = $null
    $size = [Math]::Round((Get-Item -LiteralPath $finalZip).Length / 1MB, 1)
    Write-Host "SUCCESS: $finalZip ($size MB)" -ForegroundColor Green
    Write-Host 'Share the generated ZIP, not this builder or the EXE alone.'
    Write-Host 'Before public distribution, extract and double-click the EXE to test the visible window.'
    try { Start-Process -FilePath 'explorer.exe' -ArgumentList ('"' + $output + '"') } catch { Write-Host 'Open the output folder manually.' }
} catch {
    Write-Host "BUILD FAILED: $($_.Exception.Message)" -ForegroundColor Red
    $exitCode = 1
} finally {
    if ($null -ne $pendingZip -and (Test-Path -LiteralPath $pendingZip)) {
        Remove-Item -LiteralPath $pendingZip -Force -ErrorAction SilentlyContinue
    }
    if (Test-Path -LiteralPath $work) {
        Remove-Item -LiteralPath $work -Force -Recurse -ErrorAction SilentlyContinue
    }
}
exit $exitCode
